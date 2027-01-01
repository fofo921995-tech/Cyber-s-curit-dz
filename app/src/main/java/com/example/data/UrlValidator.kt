package com.example.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale

sealed interface UrlValidationResult {
    data class Valid(val httpsUrl: HttpUrl, val httpUrl: HttpUrl, val host: String) : UrlValidationResult
    data class Invalid(val errorMessageFr: String) : UrlValidationResult
}

object UrlValidator {

    private val blockedHostSuffixes = listOf(
        ".local",
        ".localhost",
        ".internal",
        ".arpa",
        ".home.arpa",
        ".lan"
    )

    private val blockedExactHosts = setOf(
        "localhost",
        "metadata.google.internal",
        "metadata.azure.com"
    )

    fun validate(rawInput: String): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Veuillez saisir l'adresse d'un site web.")
        }
        if (trimmed.length > 2048) {
            return UrlValidationResult.Invalid("L'URL saisie est trop longue.")
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            return UrlValidationResult.Invalid("L'URL ne doit pas contenir d'espaces ni de caractères de contrôle.")
        }

        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") {
                return UrlValidationResult.Invalid("Seuls les protocoles HTTP et HTTPS sont autorisés.")
            }
        }

        val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val parsed = candidate.toHttpUrlOrNull()
            ?: return UrlValidationResult.Invalid("Format d'URL invalide. Exemple : exemple.com")

        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return UrlValidationResult.Invalid("Les identifiants intégrés dans l'URL ne sont pas autorisés.")
        }

        val host = parsed.host.lowercase(Locale.ROOT).trimEnd('.')
        if (host.isEmpty() || !isPublicHostName(host)) {
            return UrlValidationResult.Invalid("Les adresses locales ou privées sont bloquées par sécurité.")
        }

        if (isIpLiteral(host)) {
            return try {
                val addr = InetAddress.getByName(host)
                if (isBlockedAddress(addr)) {
                    UrlValidationResult.Invalid("Les adresses IP locales, privées ou réservées sont interdites.")
                } else {
                    buildValidResult(parsed, host)
                }
            } catch (_: UnknownHostException) {
                UrlValidationResult.Invalid("Adresse IP invalide.")
            }
        }

        return buildValidResult(parsed, host)
    }

    private fun buildValidResult(parsed: HttpUrl, host: String): UrlValidationResult.Valid {
        val httpsUrl = parsed.newBuilder()
            .scheme("https")
            .port(if (parsed.port == 80 || parsed.port == 443) 443 else parsed.port)
            .fragment(null)
            .build()
        val httpUrl = parsed.newBuilder()
            .scheme("http")
            .port(if (parsed.port == 80 || parsed.port == 443) 80 else parsed.port)
            .fragment(null)
            .build()
        return UrlValidationResult.Valid(httpsUrl = httpsUrl, httpUrl = httpUrl, host = host)
    }

    fun isPublicHostName(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
        if (normalized.isEmpty()) return false
        if (normalized in blockedExactHosts) return false
        if (blockedHostSuffixes.any { normalized.endsWith(it) }) return false
        if (!normalized.contains('.') && !isIpLiteral(normalized)) return false
        return true
    }

    fun isIpLiteral(host: String): Boolean {
        val clean = host.removePrefix("[").removeSuffix("]")
        val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        return ipv4.matches(clean) || clean.contains(':')
    }

    fun isBlockedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }

        return when (address) {
            is Inet4Address -> {
                val b = address.address
                val o0 = b[0].toInt() and 0xFF
                val o1 = b[1].toInt() and 0xFF
                when {
                    o0 == 0 -> true // 0.0.0.0/8
                    o0 == 10 -> true // 10.0.0.0/8
                    o0 == 100 && o1 in 64..127 -> true // 100.64.0.0/10 CGNAT
                    o0 == 127 -> true // 127.0.0.0/8 loopback
                    o0 == 169 && o1 == 254 -> true // 169.254.0.0/16 link-local / cloud metadata
                    o0 == 172 && o1 in 16..31 -> true // 172.16.0.0/12
                    o0 == 192 && o1 == 168 -> true // 192.168.0.0/16
                    o0 == 192 && o1 == 0 && (b[2].toInt() and 0xFF) == 0 -> true
                    o0 == 198 && (o1 == 18 || o1 == 19) -> true // benchmarking
                    o0 >= 224 -> true // multicast & reserved
                    else -> false
                }
            }
            is Inet6Address -> {
                val b = address.address
                val first = b[0].toInt() and 0xFF
                val second = b[1].toInt() and 0xFF
                // Unique local fc00::/7 or link-local fe80::/10
                (first and 0xFE) == 0xFC || (first == 0xFE && (second and 0xC0) == 0x80)
            }
            else -> true
        }
    }
}
