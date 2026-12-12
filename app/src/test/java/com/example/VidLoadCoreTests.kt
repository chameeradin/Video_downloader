package com.example

import com.example.data.local.DownloadEntity
import com.example.data.network.PlatformPolicyDetector
import com.example.data.network.UrlSecurityValidator
import com.example.data.network.UrlValidationResult
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadStatus
import com.example.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VidLoadCoreTests {

    @Test
    fun `url security validator blocks private and non-https urls`() {
        assertTrue(UrlSecurityValidator.validateInputSyntax("http://example.com/a.mp4") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateInputSyntax("https://localhost/video.mp4") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateInputSyntax("https://127.0.0.1/video.mp4") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateInputSyntax("https://192.168.1.50/video.mp4") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateInputSyntax("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateInputSyntax("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4") is UrlValidationResult.Valid)
    }

    @Test
    fun `platform policy detector flags restricted and drm sources`() {
        val yt = PlatformPolicyDetector.checkRestrictedDomain("www.youtube.com", "https://www.youtube.com/watch?v=123")
        assertNotNull(yt)
        assertEquals("YouTube", yt?.platformName)

        val open = PlatformPolicyDetector.checkRestrictedDomain("archive.org", "https://archive.org/details/movies")
        assertNull(open)

        val social = PlatformPolicyDetector.checkRestrictedDomain("x.com", "https://x.com/user/status/123")
        assertNull(social)

        assertTrue(PlatformPolicyDetector.containsDrmSignals("#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://key\""))
        assertTrue(PlatformPolicyDetector.containsDrmSignals("<ContentProtection schemeIdUri=\"urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed\"/>"))
    }

    @Test
    fun `format utils extracts urls and formats sizes accurately`() {
        val shared = "Watch this cool open video: https://example.org/clip.mp4?quality=720p."
        assertEquals("https://example.org/clip.mp4?quality=720p", FormatUtils.extractFirstUrl(shared))
        assertEquals("1.5 MB", FormatUtils.formatBytes(1_572_864L))
        assertEquals("01:05", FormatUtils.formatEta(65L))
        assertEquals("60 fps", FormatUtils.formatFrameRate(60f))
        assertEquals("my_video_file.mp4", FormatUtils.sanitizeFileName("my/video:file?.mp4", "mp4"))
    }

    @Test
    fun `resolveInsideDirectory prevents path traversal`() {
        val base = File(System.getProperty("java.io.tmpdir"), "vidload_test_dir")
        val resolved = UrlSecurityValidator.resolveInsideDirectory(base, "../../evil.mp4")
        assertEquals(base.canonicalPath, resolved.parentFile?.canonicalPath)
        assertEquals("evil.mp4", resolved.name)
    }

    @Test
    fun `download entity calculates progress and enums safely`() {
        val entity = DownloadEntity(
            id = "dl-1",
            title = "Sample Video",
            sourceUrl = "https://example.org/sample.mp4",
            pageUrl = "https://example.org/sample.mp4",
            resolvedMediaUrl = "https://example.org/sample.mp4",
            fileName = "sample.mp4",
            mimeType = "video/mp4",
            formatExtension = "mp4",
            resolutionLabel = "1080p",
            totalBytes = 1000L,
            downloadedBytes = 250L,
            status = DownloadStatus.DOWNLOADING.name,
            audioMode = AudioMode.STANDARD.name
        )
        assertEquals(0.25f, entity.progressFraction, 0.001f)
        assertEquals(DownloadStatus.DOWNLOADING, entity.downloadStatus)
        assertEquals(AudioMode.STANDARD, entity.audioModeEnum)
    }
}
