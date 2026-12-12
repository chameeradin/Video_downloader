package com.example.data.network

import com.example.domain.model.MediaInspectionResult

object PlatformPolicyDetector {

    private data class RestrictedPlatformRule(
        val domains: List<String>,
        val name: String,
        val reason: String,
        val recommendation: String
    )

    private val restrictedPlatforms = listOf(
        RestrictedPlatformRule(
            domains = listOf("youtube.com", "youtu.be", "m.youtube.com", "music.youtube.com"),
            name = "YouTube",
            reason = "YouTube streams are governed by YouTube's Terms of Service and official API policies. Direct stream extraction without an authorized API or offline mechanism is not permitted.",
            recommendation = "Use the official YouTube app's permitted offline download feature, or link directly to publicly licensed open video files (e.g., Internet Archive, Wikimedia Commons, or your own hosted MP4/HLS URLs)."
        ),
        RestrictedPlatformRule(
            domains = listOf("netflix.com", "disneyplus.com", "hulu.com", "primevideo.com", "max.com"),
            name = "Subscription Streaming (DRM)",
            reason = "Subscription streaming platforms enforce Widevine DRM encryption, paywalls, and session authentication.",
            recommendation = "Vid Load never bypasses DRM, paywalls, or account access controls. Use the provider's official app for authorized offline viewing."
        ),
        RestrictedPlatformRule(
            domains = listOf("spotify.com", "open.spotify.com", "music.apple.com"),
            name = "DRM Audio Streaming",
            reason = "Audio streams from this service are DRM-protected and restricted to official client apps.",
            recommendation = "Use publicly accessible audio files (.mp3, .m4a, .aac) or Creative Commons archives instead."
        ),
        RestrictedPlatformRule(
            domains = listOf("instagram.com", "tiktok.com", "facebook.com", "fb.watch", "x.com", "twitter.com"),
            name = "Social Platform",
            reason = "This social platform restricts automated media scraping, requires authenticated sessions, or protects streams via signed access controls.",
            recommendation = "Only download media when the creator or platform provides an official export/download link or a publicly accessible direct video URL."
        )
    )

    fun checkRestrictedDomain(host: String, fullUrl: String): MediaInspectionResult.UnsupportedPlatform? {
        val cleanHost = host.lowercase().removePrefix("www.")
        val match = restrictedPlatforms.firstOrNull { rule ->
            rule.domains.any { domain -> cleanHost == domain || cleanHost.endsWith(".$domain") }
        } ?: return null

        return MediaInspectionResult.UnsupportedPlatform(
            url = fullUrl,
            platformName = match.name,
            reason = match.reason,
            recommendation = match.recommendation
        )
    }

    fun containsDrmSignals(manifestOrHtml: String): Boolean {
        val lower = manifestOrHtml.lowercase()
        return lower.contains("#ext-x-key") && (lower.contains("sample-aes") || lower.contains("widevine") || lower.contains("skd://")) ||
            lower.contains("<contentprotection") ||
            lower.contains("urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed") || // Widevine UUID
            lower.contains("com.widevine.alpha") ||
            lower.contains("com.microsoft.playready") ||
            lower.contains("license_url") && lower.contains("drm")
    }
}
