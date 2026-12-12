package com.example.util

import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object FormatUtils {

    private val urlRegex = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()
        val match = urlRegex.find(trimmed)?.value ?: return null
        return match.trimEnd('.', ',', ';', ')', ']')
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown size"
        if (bytes < 1024L) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceAtMost(4)
        val unit = "KMGT"[exp - 1]
        val value = bytes / 1024.0.pow(exp.toDouble())
        return String.format(Locale.US, "%.1f %sB", value, unit)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--:--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatBitrate(bps: Long?): String? {
        if (bps == null || bps <= 0L) return null
        return if (bps >= 1_000_000L) {
            String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        } else {
            String.format(Locale.US, "%d kbps", bps / 1000L)
        }
    }

    fun formatFrameRate(fps: Float?): String? {
        if (fps == null || fps <= 0f) return null
        return if (fps % 1f == 0f) {
            "${fps.toInt()} fps"
        } else {
            String.format(Locale.US, "%.2f fps", fps)
        }
    }

    fun sanitizeFileName(rawName: String, fallbackExt: String = "mp4"): String {
        val cleaned = rawName
            .substringBefore('?')
            .substringBefore('#')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
            .take(80)
        val base = cleaned.ifBlank { "vidload_${System.currentTimeMillis()}" }
        return if (base.contains('.') && base.substringAfterLast('.').length in 2..5) {
            base
        } else if (fallbackExt.isNotBlank()) {
            "$base.$fallbackExt"
        } else {
            base
        }
    }
}
