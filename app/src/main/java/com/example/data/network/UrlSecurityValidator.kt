package com.example.data.network

import java.io.File
import java.net.InetAddress
import java.net.URI
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String) : UrlValidationResult
    data class Invalid(val reason: String) : UrlValidationResult
}

object UrlSecurityValidator {

    private val blockedExactHosts = setOf(
        "localhost",
        "localhost.localdomain",
        "0.0.0.0",
        "127.0.0.1",
        "::1"
    )

    fun validateInputSyntax(rawUrl: String): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Enter a media or webpage URL to analyze.")
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return UrlValidationResult.Invalid("Invalid URL format. Use a full https:// link.")

        if (!parsed.isHttps) {
            return UrlValidationResult.Invalid(
                "Only secure HTTPS URLs are permitted for inspection and downloading."
            )
        }

        val host = parsed.host.lowercase()
        if (host in blockedExactHosts || host.endsWith(".local") || host.endsWith(".internal")) {
            return UrlValidationResult.Invalid("Local or private network addresses are blocked.")
        }

        if (isPrivateOrReservedIpLiteral(host)) {
            return UrlValidationResult.Invalid("Private or link-local IP addresses are blocked.")
        }

        return UrlValidationResult.Valid(parsed.toString(), host)
    }

    fun validateResolvedAddresses(host: String): Boolean {
        return runCatching {
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.none { addr ->
                addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        }.getOrDefault(false)
    }

    fun isSafeWebViewNavigation(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase() ?: return false
        return host !in blockedExactHosts && !isPrivateOrReservedIpLiteral(host)
    }

    fun resolveInsideDirectory(baseDir: File, fileName: String): File {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
        val safeName = File(fileName).name
        val target = File(baseDir, safeName)
        val baseCanonical = baseDir.canonicalPath
        val targetCanonical = target.canonicalPath
        require(targetCanonical.startsWith(baseCanonical + File.separator)) {
            "Resolved file path escaped base directory"
        }
        return target
    }

    private fun isPrivateOrReservedIpLiteral(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 0 ||
                a == 10 ||
                a == 127 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 100 && b in 64..127)
        }
        return host.contains(':') && (host.startsWith("fe80", true) || host.startsWith("fc", true) || host.startsWith("fd", true))
    }
}
