package com.example.data.network

import android.media.MediaMetadataRetriever
import com.example.domain.model.MediaInspectionResult
import com.example.domain.model.MediaTrackOption
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

class MediaInspector(
    private val okHttpClient: OkHttpClient = defaultClient()
) {

    suspend fun inspectUrl(rawUrl: String): MediaInspectionResult = withContext(Dispatchers.IO) {
        val syntax = UrlSecurityValidator.validateInputSyntax(rawUrl)
        if (syntax is UrlValidationResult.Invalid) {
            return@withContext MediaInspectionResult.Error(rawUrl, syntax.reason)
        }
        val valid = syntax as UrlValidationResult.Valid

        PlatformPolicyDetector.checkRestrictedDomain(valid.host, valid.normalizedUrl)?.let {
            return@withContext it
        }

        if (!UrlSecurityValidator.validateResolvedAddresses(valid.host)) {
            return@withContext MediaInspectionResult.Error(
                valid.normalizedUrl,
                "Host unreachable or no network connection. Verify your internet connection and public URL."
            )
        }

        runCatching {
            val headRequest = Request.Builder()
                .url(valid.normalizedUrl)
                .head()
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", "*/*")
                .build()

            val probe = okHttpClient.newCall(headRequest).execute().use { resp ->
                if (resp.code == 405 || resp.code == 403 || !resp.isSuccessful) {
                    null
                } else {
                    ProbeHeaders(
                        finalUrl = resp.request.url.toString(),
                        contentType = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty(),
                        contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                        acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true,
                        contentDisposition = resp.header("Content-Disposition")
                    )
                }
            } ?: probeWithRangeGet(valid.normalizedUrl)

            val finalHost = URI(probe.finalUrl).host?.lowercase().orEmpty()
            PlatformPolicyDetector.checkRestrictedDomain(finalHost, probe.finalUrl)?.let {
                return@withContext it
            }

            val lowerUrl = probe.finalUrl.lowercase()
            val contentType = probe.contentType

            when {
                isHlsManifest(contentType, lowerUrl) -> {
                    inspectHlsPlaylist(probe.finalUrl)
                }
                isDashManifest(contentType, lowerUrl) -> {
                    inspectDashManifest(probe.finalUrl)
                }
                isDirectMediaMimeOrExt(contentType, lowerUrl) -> {
                    inspectDirectMedia(probe)
                }
                contentType.contains("text/html") || contentType.contains("application/xhtml") || contentType.isBlank() -> {
                    inspectHtmlPage(probe.finalUrl)
                }
                else -> {
                    MediaInspectionResult.Error(
                        probe.finalUrl,
                        "Unsupported content type ($contentType). Provide a direct video/audio file, HLS/DASH stream, or public media page."
                    )
                }
            }
        }.getOrElse { err ->
            MediaInspectionResult.Error(
                valid.normalizedUrl,
                err.message ?: "Network error while analyzing media URL."
            )
        }
    }

    private fun probeWithRangeGet(url: String): ProbeHeaders {
        val getReq = Request.Builder()
            .url(url)
            .get()
            .header("Range", "bytes=0-0")
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        return okHttpClient.newCall(getReq).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                throw IllegalStateException("Server responded with HTTP ${resp.code}")
            }
            val contentRangeTotal = resp.header("Content-Range")
                ?.substringAfter('/')
                ?.toLongOrNull()
            ProbeHeaders(
                finalUrl = resp.request.url.toString(),
                contentType = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty(),
                contentLength = contentRangeTotal ?: resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                acceptRanges = resp.code == 206 || resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true,
                contentDisposition = resp.header("Content-Disposition")
            )
        }
    }

    private suspend fun inspectDirectMedia(probe: ProbeHeaders): MediaInspectionResult {
        val fileName = extractFilename(probe.contentDisposition, probe.finalUrl, probe.contentType)
        val ext = fileName.substringAfterLast('.', "").lowercase().ifBlank {
            mimeToExtension(probe.contentType)
        }
        val isAudio = probe.contentType.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "ogg", "wav", "flac")

        val metadata = if (!isAudio) {
            withTimeoutOrNull(3500L) { probeRemoteVideoMetadata(probe.finalUrl) }
        } else null

        val resolutionLabel = when {
            isAudio -> "Audio"
            metadata?.height != null && metadata.height > 0 -> "${metadata.height}p"
            else -> ext.uppercase().ifBlank { "Video" }
        }

        val track = MediaTrackOption(
            id = UUID.randomUUID().toString(),
            title = fileName,
            sourceUrl = probe.finalUrl,
            mimeType = probe.contentType.ifBlank { extensionToMime(ext) },
            extension = ext.ifBlank { "mp4" },
            resolutionLabel = resolutionLabel,
            width = metadata?.width,
            height = metadata?.height,
            frameRate = metadata?.frameRate,
            contentLengthBytes = probe.contentLength.takeIf { it > 0L },
            supportsByteRange = probe.acceptRanges,
            isAdaptiveStream = false,
            isAudioOnly = isAudio
        )

        return MediaInspectionResult.Supported(
            pageUrl = probe.finalUrl,
            title = fileName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Direct Media" },
            thumbnailUrl = null,
            tracks = listOf(track),
            notice = if (probe.acceptRanges) {
                "Direct progressive stream detected (supports pause & byte-range resume)."
            } else {
                "Direct media file detected."
            }
        )
    }

    private fun inspectHlsPlaylist(playlistUrl: String): MediaInspectionResult {
        val body = fetchTextCapped(playlistUrl, 1_500_000)
        if (PlatformPolicyDetector.containsDrmSignals(body)) {
            return MediaInspectionResult.UnsupportedPlatform(
                url = playlistUrl,
                platformName = "DRM-Protected HLS Stream",
                reason = "This HLS stream declares encryption keys or DRM protection.",
                recommendation = "Vid Load only downloads unencrypted, publicly permitted HLS streams."
            )
        }

        val tracks = mutableListOf<MediaTrackOption>()
        val lines = body.lines().map { it.trim() }
        val baseTitle = extractFilename(null, playlistUrl, "application/vnd.apple.mpegurl")
            .substringBeforeLast('.')
            .ifBlank { "HLS Stream" }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val attrs = line.substringAfter(':')
                val bandwidth = Regex("""BANDWIDTH=(\d+)""").find(attrs)?.groupValues?.get(1)?.toLongOrNull()
                val resMatch = Regex("""RESOLUTION=(\d+)x(\d+)""").find(attrs)
                val width = resMatch?.groupValues?.get(1)?.toIntOrNull()
                val height = resMatch?.groupValues?.get(2)?.toIntOrNull()
                val fps = Regex("""FRAME-RATE=([\d.]+)""").find(attrs)?.groupValues?.get(1)?.toFloatOrNull()
                val codecs = Regex("""CODECS="([^"]+)"""").find(attrs)?.groupValues?.get(1)
                val nextUrlLine = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                if (nextUrlLine != null) {
                    val resolved = resolveUrl(playlistUrl, nextUrlLine)
                    val resLabel = height?.let { "${it}p" } ?: "Auto"
                    tracks += MediaTrackOption(
                        id = UUID.randomUUID().toString(),
                        title = "$baseTitle ($resLabel)",
                        sourceUrl = resolved,
                        mimeType = "video/mp4",
                        extension = "mp4",
                        resolutionLabel = resLabel,
                        width = width,
                        height = height,
                        frameRate = fps,
                        bitrateBps = bandwidth,
                        isAdaptiveStream = true,
                        isAudioOnly = false,
                        codecInfo = codecs
                    )
                }
            } else if (line.startsWith("#EXT-X-MEDIA:", ignoreCase = true) && line.contains("TYPE=AUDIO", ignoreCase = true)) {
                val uriMatch = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                val nameMatch = Regex("""NAME="([^"]+)"""").find(line)?.groupValues?.get(1)
                if (uriMatch != null) {
                    tracks += MediaTrackOption(
                        id = UUID.randomUUID().toString(),
                        title = "$baseTitle (${nameMatch ?: "Audio Track"})",
                        sourceUrl = resolveUrl(playlistUrl, uriMatch),
                        mimeType = "audio/mp4",
                        extension = "m4a",
                        resolutionLabel = "Audio",
                        isAdaptiveStream = true,
                        isAudioOnly = true
                    )
                }
            }
            i++
        }

        if (tracks.isEmpty() && body.contains("#EXTINF", ignoreCase = true)) {
            tracks += MediaTrackOption(
                id = UUID.randomUUID().toString(),
                title = baseTitle,
                sourceUrl = playlistUrl,
                mimeType = "video/mp4",
                extension = "mp4",
                resolutionLabel = "HLS Auto",
                isAdaptiveStream = true,
                isAudioOnly = false
            )
        }

        if (tracks.isEmpty()) {
            return MediaInspectionResult.Error(playlistUrl, "No playable variants found in HLS playlist.")
        }

        val sorted = tracks.sortedWith(
            compareBy<MediaTrackOption> { it.isAudioOnly }
                .thenByDescending { it.height ?: 0 }
                .thenByDescending { it.bitrateBps ?: 0L }
        )

        return MediaInspectionResult.Supported(
            pageUrl = playlistUrl,
            title = baseTitle,
            thumbnailUrl = null,
            tracks = sorted,
            notice = "HLS adaptive stream detected. Media3 Transformer will package your selected quality into a standard file."
        )
    }

    private fun inspectDashManifest(mpdUrl: String): MediaInspectionResult {
        val xml = fetchTextCapped(mpdUrl, 1_500_000)
        if (PlatformPolicyDetector.containsDrmSignals(xml)) {
            return MediaInspectionResult.UnsupportedPlatform(
                url = mpdUrl,
                platformName = "DRM-Protected DASH Stream",
                reason = "This MPEG-DASH manifest contains ContentProtection / DRM signaling.",
                recommendation = "Vid Load does not decrypt or bypass DRM-protected streams."
            )
        }

        val tracks = mutableListOf<MediaTrackOption>()
        val baseTitle = extractFilename(null, mpdUrl, "application/dash+xml")
            .substringBeforeLast('.')
            .ifBlank { "DASH Stream" }

        runCatching {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var currentAdaptationMime: String? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.lowercase()) {
                        "adaptationset" -> {
                            currentAdaptationMime = parser.getAttributeValue(null, "mimeType")
                        }
                        "representation" -> {
                            val mime = parser.getAttributeValue(null, "mimeType") ?: currentAdaptationMime ?: "video/mp4"
                            val width = parser.getAttributeValue(null, "width")?.toIntOrNull()
                            val height = parser.getAttributeValue(null, "height")?.toIntOrNull()
                            val fpsRaw = parser.getAttributeValue(null, "frameRate")
                            val fps = parseDashFrameRate(fpsRaw)
                            val bandwidth = parser.getAttributeValue(null, "bandwidth")?.toLongOrNull()
                            val codecs = parser.getAttributeValue(null, "codecs")
                            val isAudio = mime.startsWith("audio/")
                            val label = if (isAudio) "Audio" else (height?.let { "${it}p" } ?: "DASH")
                            tracks += MediaTrackOption(
                                id = UUID.randomUUID().toString(),
                                title = "$baseTitle ($label)",
                                sourceUrl = mpdUrl,
                                mimeType = if (isAudio) "audio/mp4" else "video/mp4",
                                extension = if (isAudio) "m4a" else "mp4",
                                resolutionLabel = label,
                                width = width,
                                height = height,
                                frameRate = fps,
                                bitrateBps = bandwidth,
                                isAdaptiveStream = true,
                                isAudioOnly = isAudio,
                                codecInfo = codecs
                            )
                        }
                    }
                }
                event = parser.next()
            }
        }

        val deduped = tracks
            .distinctBy { "${it.resolutionLabel}_${it.frameRate}_${it.isAudioOnly}" }
            .sortedWith(
                compareBy<MediaTrackOption> { it.isAudioOnly }
                    .thenByDescending { it.height ?: 0 }
                    .thenByDescending { it.bitrateBps ?: 0L }
            )

        if (deduped.isEmpty()) {
            return MediaInspectionResult.Error(mpdUrl, "No downloadable tracks parsed from MPEG-DASH manifest.")
        }

        return MediaInspectionResult.Supported(
            pageUrl = mpdUrl,
            title = baseTitle,
            thumbnailUrl = null,
            tracks = deduped,
            notice = "MPEG-DASH manifest detected. Selected stream will be exported locally via Media3."
        )
    }

    private suspend fun inspectHtmlPage(pageUrl: String): MediaInspectionResult {
        val html = fetchTextCapped(pageUrl, 2_500_000)
        if (PlatformPolicyDetector.containsDrmSignals(html)) {
            return MediaInspectionResult.UnsupportedPlatform(
                url = pageUrl,
                platformName = "DRM-Protected Webpage",
                reason = "This page uses encrypted or DRM-restricted media playback.",
                recommendation = "Vid Load only supports publicly accessible, unencrypted video links."
            )
        }

        val pageTitle = decodeHtmlEntities(extractHtmlTitle(html) ?: URI(pageUrl).host ?: "Web Media")
        val thumb = extractMetaContent(html, "og:image")?.let { resolveUrl(pageUrl, decodeHtmlEntities(it)) }

        val candidateUrls = linkedSetOf<String>()
        listOf(
            "og:video:secure_url",
            "og:video:url",
            "og:video",
            "twitter:player:stream",
            "twitter:player:stream:url"
        ).forEach { prop ->
            extractMetaContent(html, prop)?.let {
                candidateUrls += resolveUrl(pageUrl, decodeHtmlEntities(it))
            }
        }

        Regex("""<(?:video|source|audio|shreddit-player)[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { match ->
                candidateUrls += resolveUrl(pageUrl, decodeHtmlEntities(match.groupValues[1]))
            }

        // Common public JSON fields (JSON-LD contentUrl & public unauthenticated embeds)
        Regex("""\"(?:contentUrl|playable_url_quality_hd|playable_url|video_url|playbackUrl|fallback_url|hls_url|sd_src|hd_src)\"\s*:\s*\"(https?:[^\"\\]*(?:\\.[^\"\\]*)*)\"""")
            .findAll(html)
            .forEach { match ->
                val unescaped = unescapeJsonUrl(match.groupValues[1])
                candidateUrls += resolveUrl(pageUrl, unescaped)
            }

        Regex("""https?://[^\s"'<>\\]+\.(?:mp4|webm|mov|mkv|3gp|m3u8|mpd|mp3|m4a|aac)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { match ->
                candidateUrls += decodeHtmlEntities(unescapeJsonUrl(match.value))
            }

        // Public Reddit JSON fallback when viewing a public reddit.com post URL
        val host = runCatching { URI(pageUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        if (candidateUrls.isEmpty() && (host.endsWith("reddit.com") || host == "redd.it")) {
            extractRedditPublicMedia(pageUrl).forEach { candidateUrls += it }
        }

        val validCandidates = candidateUrls
            .map { it.trim() }
            .filter { UrlSecurityValidator.validateInputSyntax(it) is UrlValidationResult.Valid }
            .distinct()
            .take(10)

        if (validCandidates.isEmpty()) {
            val loginHint = if (PlatformPolicyDetector.isLoginWallUrl(pageUrl)) {
                "This page redirected to a login wall. Open it in the in-app Browser to sign in or view public content, and Vid Load will detect playable streams automatically."
            } else {
                "No direct public video stream was exposed in the static page markup (many social feeds load video dynamically via JavaScript). Tap \"Open In-App Browser\" below to play the post and detect its media stream."
            }
            return MediaInspectionResult.Error(pageUrl, loginHint)
        }

        val tracks = mutableListOf<MediaTrackOption>()
        for (candidate in validCandidates) {
            val lower = candidate.lowercase()
            if (lower.contains(".m3u8")) {
                tracks += MediaTrackOption(
                    id = UUID.randomUUID().toString(),
                    title = "$pageTitle (HLS Stream)",
                    sourceUrl = candidate,
                    mimeType = "video/mp4",
                    extension = "mp4",
                    resolutionLabel = "HLS",
                    isAdaptiveStream = true
                )
            } else if (lower.contains(".mpd")) {
                tracks += MediaTrackOption(
                    id = UUID.randomUUID().toString(),
                    title = "$pageTitle (DASH Stream)",
                    sourceUrl = candidate,
                    mimeType = "video/mp4",
                    extension = "mp4",
                    resolutionLabel = "DASH",
                    isAdaptiveStream = true
                )
            } else {
                val probe = runCatching { probeWithRangeGet(candidate) }.getOrNull()
                val ext = extractFilename(probe?.contentDisposition, candidate, probe?.contentType.orEmpty())
                    .substringAfterLast('.', "mp4")
                    .lowercase()
                val isAudio = ext in setOf("mp3", "m4a", "aac") || probe?.contentType?.startsWith("audio/") == true
                tracks += MediaTrackOption(
                    id = UUID.randomUUID().toString(),
                    title = extractFilename(probe?.contentDisposition, candidate, probe?.contentType.orEmpty()),
                    sourceUrl = probe?.finalUrl ?: candidate,
                    mimeType = probe?.contentType?.ifBlank { extensionToMime(ext) } ?: extensionToMime(ext),
                    extension = ext,
                    resolutionLabel = if (isAudio) "Audio" else ext.uppercase(),
                    contentLengthBytes = probe?.contentLength?.takeIf { it > 0L },
                    supportsByteRange = probe?.acceptRanges == true,
                    isAudioOnly = isAudio
                )
            }
        }

        return MediaInspectionResult.Supported(
            pageUrl = pageUrl,
            title = pageTitle,
            thumbnailUrl = thumb,
            tracks = tracks,
            notice = "Detected ${tracks.size} media source(s) on this webpage."
        )
    }

    private fun extractRedditPublicMedia(pageUrl: String): List<String> {
        return runCatching {
            val clean = pageUrl.substringBefore('?').trimEnd('/')
            val jsonUrl = if (clean.endsWith(".json")) clean else "$clean.json"
            val jsonText = fetchTextCapped(jsonUrl, 500_000)
            val found = mutableListOf<String>()
            Regex("""\"(?:fallback_url|hls_url|scrubber_media_url)\"\s*:\s*\"(https?:[^\"\\]+)\"""")
                .findAll(jsonText)
                .forEach { m ->
                    found += decodeHtmlEntities(unescapeJsonUrl(m.groupValues[1]))
                }
            found
        }.getOrDefault(emptyList())
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun unescapeJsonUrl(raw: String): String {
        return raw
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003f", "?")
            .replace("\\u0025", "%")
    }

    private fun fetchTextCapped(url: String, maxBytes: Int): String {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return okHttpClient.newCall(req).execute().use { resp: Response ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} fetching manifest")
            val source = resp.body?.source() ?: return ""
            source.request(maxBytes.toLong())
            val bytesToRead = minOf(source.buffer.size, maxBytes.toLong())
            source.buffer.clone().readByteString(bytesToRead).utf8()
        }
    }

    private fun probeRemoteVideoMetadata(url: String): RemoteVideoMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(url, emptyMap())
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
            RemoteVideoMetadata(width, height, fps)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractHtmlTitle(html: String): String? {
        extractMetaContent(html, "og:title")?.let { if (it.isNotBlank()) return it }
        return Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractMetaContent(html: String, propertyName: String): String? {
        val escaped = Regex.escape(propertyName)
        val regex1 = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$escaped["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val regex2 = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']$escaped["']""",
            RegexOption.IGNORE_CASE
        )
        return regex1.find(html)?.groupValues?.get(1) ?: regex2.find(html)?.groupValues?.get(1)
    }

    private fun resolveUrl(baseUrl: String, relative: String): String {
        return runCatching { URI(baseUrl).resolve(relative).toString() }.getOrDefault(relative)
    }

    private fun parseDashFrameRate(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return if (raw.contains('/')) {
            val parts = raw.split('/')
            val num = parts.getOrNull(0)?.toFloatOrNull() ?: return null
            val den = parts.getOrNull(1)?.toFloatOrNull() ?: return null
            if (den > 0f) num / den else null
        } else {
            raw.toFloatOrNull()
        }
    }

    private fun extractFilename(contentDisposition: String?, url: String, mimeType: String): String {
        val fromHeader = contentDisposition?.let {
            Regex("""filename\*?=(?:UTF-8'')?["']?([^"';\r\n]+)["']?""", RegexOption.IGNORE_CASE)
                .find(it)?.groupValues?.get(1)
        }
        val fromPath = runCatching {
            URI(url).path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val raw = fromHeader ?: fromPath ?: "vidload_media"
        return FormatUtils.sanitizeFileName(raw, mimeToExtension(mimeType))
    }

    private fun isHlsManifest(mime: String, lowerUrl: String): Boolean =
        mime.contains("mpegurl") || lowerUrl.substringBefore('?').endsWith(".m3u8")

    private fun isDashManifest(mime: String, lowerUrl: String): Boolean =
        mime.contains("dash+xml") || lowerUrl.substringBefore('?').endsWith(".mpd")

    private fun isDirectMediaMimeOrExt(mime: String, lowerUrl: String): Boolean {
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return true
        val path = lowerUrl.substringBefore('?')
        return listOf(".mp4", ".mov", ".mkv", ".webm", ".3gp", ".mp3", ".m4a", ".aac", ".ogg")
            .any { path.endsWith(it) }
    }

    private fun mimeToExtension(mime: String): String = when {
        mime.contains("mp4") && mime.startsWith("audio") -> "m4a"
        mime.contains("mp4") -> "mp4"
        mime.contains("quicktime") -> "mov"
        mime.contains("matroska") -> "mkv"
        mime.contains("webm") -> "webm"
        mime.contains("3gpp") -> "3gp"
        mime.contains("mpeg") && mime.startsWith("audio") -> "mp3"
        mime.contains("aac") -> "aac"
        else -> "mp4"
    }

    private fun extensionToMime(ext: String): String = when (ext.lowercase()) {
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        else -> "video/mp4"
    }

    private data class ProbeHeaders(
        val finalUrl: String,
        val contentType: String,
        val contentLength: Long,
        val acceptRanges: Boolean,
        val contentDisposition: String?
    )

    private data class RemoteVideoMetadata(
        val width: Int?,
        val height: Int?,
        val frameRate: Float?
    )

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
