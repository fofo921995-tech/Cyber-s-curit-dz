package com.example.data

import com.example.model.AuditCategory
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSectorProfile
import com.example.model.AuditSeverity
import com.example.model.AuditStep
import com.example.model.ResponseHeaderEntry
import com.example.model.TlsDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

data class PassiveHtmlSignals(
    val contentType: String? = null,
    val generatorMeta: String? = null,
    val inlineScriptCount: Int = 0,
    val externalScriptNoSriCount: Int = 0,
    val httpMixedLinkCount: Int = 0,
    val formsWithoutCsrfHint: Int = 0,
    val iframeCount: Int = 0
)

class SecurityAuditEngine {

    private val publicOnlyDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (!UrlValidator.isPublicHostName(hostname)) {
                throw UnknownHostException("Hôte local ou privé bloqué : $hostname")
            }
            val addresses = Dns.SYSTEM.lookup(hostname)
            val safe = addresses.filterNot { UrlValidator.isBlockedAddress(it) }
            if (safe.isEmpty()) {
                throw UnknownHostException("Résolution DNS bloquée vers une adresse interne.")
            }
            return safe
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(publicOnlyDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun runAudit(
        rawUrl: String,
        sectorProfile: AuditSectorProfile = AuditSectorProfile.AUTO,
        aiSurfaceAnalyzer: (suspend (AuditReport, PassiveHtmlSignals, AuditSectorProfile) -> List<AuditFinding>)? = null,
        onStep: (AuditStep, Int) -> Unit
    ): Result<AuditReport> = withContext(Dispatchers.IO) {
        try {
            onStep(AuditStep.VALIDATING, 0)
            val validation = UrlValidator.validate(rawUrl)
            if (validation is UrlValidationResult.Invalid) {
                return@withContext Result.failure(IllegalArgumentException(validation.errorMessageFr))
            }
            val target = validation as UrlValidationResult.Valid

            onStep(AuditStep.CHECKING_REDIRECT, 1)
            val redirectsToHttps = checkHttpToHttpsRedirect(target.httpUrl)

            onStep(AuditStep.TLS_HANDSHAKE, 2)
            val startTime = System.currentTimeMillis()
            val primaryOutcome = fetchWithSafeRedirects(target.httpsUrl, allowHttpFallback = true)
            val elapsedMs = System.currentTimeMillis() - startTime

            val finalResponse = primaryOutcome.response
            val finalUrl = finalResponse.request.url
            val isHttps = finalUrl.isHttps
            val statusCode = finalResponse.code
            val headers = finalResponse.headers

            val rawHeaderEntries = (0 until headers.size).map { idx ->
                val name = headers.name(idx)
                val value = if (name.equals("set-cookie", ignoreCase = true)) {
                    redactCookieValue(headers.value(idx))
                } else {
                    headers.value(idx)
                }
                ResponseHeaderEntry(name = name, value = value)
            }

            val setCookies = headers.values("Set-Cookie")
            val tlsDetails = extractTlsDetails(finalResponse, isHttps)
            val securityTxtFound = if (isHttps) {
                onStep(AuditStep.COOKIES_SECURITY_TXT, 4)
                checkSecurityTxt(finalUrl)
            } else {
                onStep(AuditStep.COOKIES_SECURITY_TXT, 4)
                false
            }

            onStep(AuditStep.HEADERS_ANALYSIS, 3)
            val findings = mutableListOf<AuditFinding>()

            // 1. HTTPS / TLS Transport
            findings.add(evaluateHttpsTransport(isHttps, tlsDetails, primaryOutcome.tlsError))
            if (isHttps) {
                findings.add(evaluateTlsProtocol(tlsDetails))
                findings.add(evaluateCertificateExpiry(tlsDetails))
            }
            findings.add(evaluateHttpRedirect(redirectsToHttps, isHttps))

            // 2. Core OWASP HTTP Security Headers & Defensive Domain Hygiene
            findings.add(evaluateHsts(headers["Strict-Transport-Security"], isHttps))
            findings.add(evaluateCsp(headers["Content-Security-Policy"]))
            findings.add(evaluateXContentTypeOptions(headers["X-Content-Type-Options"]))
            findings.add(
                evaluateFrameProtection(
                    xfo = headers["X-Frame-Options"],
                    csp = headers["Content-Security-Policy"]
                )
            )
            findings.add(evaluateMixedContent(headers["Content-Security-Policy"], isHttps))
            findings.add(
                evaluateXssDefenseSummary(
                    csp = headers["Content-Security-Policy"],
                    xContentType = headers["X-Content-Type-Options"],
                    setCookies = setCookies
                )
            )
            findings.add(
                evaluateCsrfDefenseSummary(
                    setCookies = setCookies,
                    acao = headers["Access-Control-Allow-Origin"],
                    acac = headers["Access-Control-Allow-Credentials"]
                )
            )
            findings.add(evaluateAuthCacheHygiene(headers, isHttps, setCookies))
            findings.add(evaluateDataLeakPrevention(headers, isHttps))
            findings.add(evaluateReferrerPolicy(headers["Referrer-Policy"]))
            findings.add(evaluatePermissionsPolicy(headers["Permissions-Policy"]))
            findings.add(evaluateCoop(headers["Cross-Origin-Opener-Policy"]))
            findings.add(evaluateCorp(headers["Cross-Origin-Resource-Policy"]))

            // 3. CORS & Cookies
            findings.add(
                evaluateCors(
                    acao = headers["Access-Control-Allow-Origin"],
                    acac = headers["Access-Control-Allow-Credentials"]
                )
            )
            findings.add(evaluateCookies(setCookies, isHttps))

            // 4. Server/RCE surface hygiene, OWASP 2025 passive posture, disclosure & security.txt
            findings.add(evaluateServerDisclosure(headers))
            findings.add(evaluateServerExecutionHygiene(headers))
            findings.add(evaluateSupplyChainHygiene(headers))
            findings.add(evaluateDesignRateLimitHygiene(headers))
            findings.add(evaluateIntegrityPosture(headers["Content-Security-Policy"]))
            findings.add(evaluateLoggingTelemetry(headers, headers["Content-Security-Policy"]))
            findings.add(evaluateExceptionalConditions(statusCode, headers))
            findings.add(evaluateSecurityTxt(securityTxtFound))

            val effectiveSector = resolveEffectiveSector(finalUrl.host, sectorProfile)
            when (effectiveSector) {
                AuditSectorProfile.BANKING -> {
                    findings.addAll(
                        evaluateBankingCompliance(
                            isHttps = isHttps,
                            tls = tlsDetails,
                            headers = headers
                        )
                    )
                }
                AuditSectorProfile.GOVERNMENT -> {
                    findings.addAll(
                        evaluateGovernmentCompliance(
                            isHttps = isHttps,
                            redirectsToHttps = redirectsToHttps,
                            hasSecurityTxt = securityTxtFound,
                            headers = headers
                        )
                    )
                }
                else -> Unit
            }

            onStep(AuditStep.SCORING, 6)
            val preliminaryScore = calculateScore(findings, isHttps, tlsDetails)
            val preliminaryReport = AuditReport(
                targetUrl = target.httpsUrl.toString(),
                finalUrl = finalUrl.toString(),
                host = finalUrl.host,
                timestampMs = System.currentTimeMillis(),
                responseTimeMs = elapsedMs,
                httpStatusCode = statusCode,
                score = preliminaryScore,
                grade = scoreToGrade(preliminaryScore),
                redirectsHttpToHttps = redirectsToHttps,
                hasSecurityTxt = securityTxtFound,
                tls = tlsDetails,
                findings = findings,
                rawHeaders = rawHeaderEntries
            )

            if (aiSurfaceAnalyzer != null) {
                onStep(AuditStep.AI_ANALYSIS, 5)
                val aiFindings = try {
                    aiSurfaceAnalyzer.invoke(preliminaryReport, primaryOutcome.htmlSignals, effectiveSector)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                if (aiFindings.isNotEmpty()) {
                    val existingIds = findings.mapTo(mutableSetOf()) { it.id }
                    aiFindings.take(6).forEach { aiFinding ->
                        if (aiFinding.id !in existingIds) {
                            findings.add(aiFinding)
                            existingIds.add(aiFinding.id)
                        }
                    }
                }
            }

            onStep(AuditStep.SCORING, 6)
            val score = calculateScore(findings, isHttps, tlsDetails)
            val grade = scoreToGrade(score)

            val sortedFindings = findings.sortedWith(
                compareBy<AuditFinding> { it.severity.sortOrder }.thenBy { it.title }
            )

            Result.success(
                preliminaryReport.copy(
                    score = score,
                    grade = grade,
                    findings = sortedFindings
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            Result.failure(IOException("Impossible de résoudre ce domaine. Vérifiez l'URL ou votre connexion."))
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        } catch (e: SSLHandshakeException) {
            Result.failure(IOException("Échec de la négociation TLS : le certificat du serveur semble invalide ou non reconnu."))
        } catch (e: IOException) {
            Result.failure(IOException("Connexion impossible au site (${e.localizedMessage ?: "délai dépassé"})."))
        } catch (e: Exception) {
            Result.failure(IOException("Erreur inattendue lors de l'analyse passive."))
        }
    }

    private data class RedirectFetchResult(
        val response: Response,
        val htmlSignals: PassiveHtmlSignals
    )

    private data class FetchOutcome(
        val response: Response,
        val htmlSignals: PassiveHtmlSignals,
        val tlsError: String? = null
    )

    private fun fetchWithSafeRedirects(startUrl: HttpUrl, allowHttpFallback: Boolean): FetchOutcome {
        return try {
            val fetched = followRedirectsSafely(startUrl)
            FetchOutcome(response = fetched.response, htmlSignals = fetched.htmlSignals, tlsError = null)
        } catch (e: SSLHandshakeException) {
            if (allowHttpFallback && startUrl.isHttps) {
                val httpUrl = startUrl.newBuilder().scheme("http").port(80).build()
                val fetched = followRedirectsSafely(httpUrl)
                FetchOutcome(response = fetched.response, htmlSignals = fetched.htmlSignals, tlsError = e.message ?: "Certificat TLS rejeté")
            } else {
                throw e
            }
        } catch (e: SSLPeerUnverifiedException) {
            if (allowHttpFallback && startUrl.isHttps) {
                val httpUrl = startUrl.newBuilder().scheme("http").port(80).build()
                val fetched = followRedirectsSafely(httpUrl)
                FetchOutcome(response = fetched.response, htmlSignals = fetched.htmlSignals, tlsError = "Nom d'hôte TLS non vérifié")
            } else {
                throw e
            }
        } catch (e: IOException) {
            if (allowHttpFallback && startUrl.isHttps && e.message?.contains("résoudre", true) != true &&
                e.message?.contains("interne", true) != true && e.message?.contains("bloqué", true) != true
            ) {
                val httpUrl = startUrl.newBuilder().scheme("http").port(80).build()
                val fetched = followRedirectsSafely(httpUrl)
                FetchOutcome(response = fetched.response, htmlSignals = fetched.htmlSignals, tlsError = "HTTPS indisponible sur le port 443")
            } else {
                throw e
            }
        }
    }

    private fun followRedirectsSafely(initialUrl: HttpUrl): RedirectFetchResult {
        var currentUrl = initialUrl
        repeat(8) {
            if (!UrlValidator.isPublicHostName(currentUrl.host)) {
                throw IllegalArgumentException("Redirection bloquée vers une adresse locale ou privée.")
            }
            val req = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-Agent", "213WebGuard-PassiveAuditor/1.0 (+defensive-header-check)")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
                .header("Accept-Language", "fr,en;q=0.9,ar;q=0.8")
                .build()

            val response = client.newCall(req).execute()
            val code = response.code
            val location = response.header("Location")
            if (code in setOf(301, 302, 303, 307, 308) && !location.isNullOrBlank()) {
                response.close()
                val nextUrl = currentUrl.resolve(location)
                    ?: throw IOException("En-tête Location invalide.")
                if (nextUrl.scheme != "https" && nextUrl.scheme != "http") {
                    throw IllegalArgumentException("Redirection bloquée vers un protocole non autorisé.")
                }
                if (nextUrl.username.isNotEmpty() || nextUrl.password.isNotEmpty()) {
                    throw IllegalArgumentException("Redirection bloquée contenant des identifiants.")
                }
                if (!UrlValidator.isPublicHostName(nextUrl.host)) {
                    throw IllegalArgumentException("Redirection bloquée vers un hôte privé.")
                }
                currentUrl = nextUrl
            } else {
                val signals = extractPassiveHtmlSignals(response)
                response.body?.close()
                return RedirectFetchResult(response = response, htmlSignals = signals)
            }
        }
        throw IOException("Trop de redirections HTTP successives (limite de 8 atteinte).")
    }

    private fun extractPassiveHtmlSignals(response: Response): PassiveHtmlSignals {
        val contentType = response.header("Content-Type")?.take(80)
        if (contentType == null || (!contentType.contains("html", ignoreCase = true) &&
                !contentType.contains("xhtml", ignoreCase = true))
        ) {
            return PassiveHtmlSignals(contentType = contentType)
        }
        return try {
            val body = response.body ?: return PassiveHtmlSignals(contentType = contentType)
            val source = body.source()
            source.request(16_384)
            val snippet = source.buffer.clone().readUtf8(minOf(source.buffer.size, 16_384L))
            val generator = Regex(
                """<meta[^>]+name=["']generator["'][^>]+content=["']([^"']{1,80})["']""",
                RegexOption.IGNORE_CASE
            ).find(snippet)?.groupValues?.getOrNull(1)?.trim()
                ?: Regex(
                    """<meta[^>]+content=["']([^"']{1,80})["'][^>]+name=["']generator["']""",
                    RegexOption.IGNORE_CASE
                ).find(snippet)?.groupValues?.getOrNull(1)?.trim()

            val inlineScripts = Regex("""<script(?![^>]*\bsrc=)[^>]*>""", RegexOption.IGNORE_CASE)
                .findAll(snippet).count()
            val externalScriptTags = Regex("""<script[^>]*\bsrc=["'][^"']+["'][^>]*>""", RegexOption.IGNORE_CASE)
                .findAll(snippet).toList()
            val externalNoSri = externalScriptTags.count { tag ->
                !tag.value.contains("integrity=", ignoreCase = true) &&
                    (tag.value.contains("http://", ignoreCase = true) ||
                        tag.value.contains("https://", ignoreCase = true) ||
                        tag.value.contains("src=\"//", ignoreCase = true))
            }
            val httpLinks = Regex("""(?:src|href)=["']http://[^"']+["']""", RegexOption.IGNORE_CASE)
                .findAll(snippet).count()
            val formMatches = Regex("""<form\b[\s\S]{0,600}?(?:</form>|$)""", RegexOption.IGNORE_CASE)
                .findAll(snippet).toList()
            val formsWithoutCsrf = formMatches.count { form ->
                val text = form.value
                text.contains("method=\"post\"", ignoreCase = true) &&
                    !text.contains("csrf", ignoreCase = true) &&
                    !text.contains("_token", ignoreCase = true) &&
                    !text.contains("authenticity_token", ignoreCase = true)
            }
            val iframeCount = Regex("""<iframe\b""", RegexOption.IGNORE_CASE)
                .findAll(snippet).count()

            PassiveHtmlSignals(
                contentType = contentType,
                generatorMeta = generator,
                inlineScriptCount = inlineScripts,
                externalScriptNoSriCount = externalNoSri,
                httpMixedLinkCount = httpLinks,
                formsWithoutCsrfHint = formsWithoutCsrf,
                iframeCount = iframeCount
            )
        } catch (_: Exception) {
            PassiveHtmlSignals(contentType = contentType)
        }
    }

    private fun checkHttpToHttpsRedirect(httpUrl: HttpUrl): Boolean? {
        return try {
            val req = Request.Builder()
                .url(httpUrl)
                .head()
                .header("User-Agent", "213WebGuard-PassiveAuditor/1.0 (+defensive-header-check)")
                .build()
            client.newCall(req).execute().use { resp ->
                val location = resp.header("Location")
                if (resp.code in setOf(301, 302, 307, 308) && !location.isNullOrBlank()) {
                    val resolved = httpUrl.resolve(location)
                    resolved?.isHttps == true
                } else {
                    false
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun checkSecurityTxt(baseUrl: HttpUrl): Boolean {
        return try {
            val secUrl = baseUrl.newBuilder()
                .encodedPath("/.well-known/security.txt")
                .query(null)
                .fragment(null)
                .build()
            val req = Request.Builder()
                .url(secUrl)
                .get()
                .header("User-Agent", "213WebGuard-PassiveAuditor/1.0 (+defensive-header-check)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("html")) return false
                val body = resp.body ?: return false
                val source = body.source()
                source.request(2048)
                val preview = source.buffer.clone().readUtf8(minOf(source.buffer.size, 2048L))
                preview.contains("Contact:", ignoreCase = true)
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun verifyTargetOwnership(rawUrl: String, expectedToken: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val validation = UrlValidator.validate(rawUrl)
                if (validation is UrlValidationResult.Invalid) {
                    return@withContext Result.failure(IllegalArgumentException(validation.errorMessageFr))
                }
                val valid = validation as UrlValidationResult.Valid
                val verifyUrl = valid.httpsUrl.newBuilder()
                    .encodedPath("/.well-known/213webguard.txt")
                    .query(null)
                    .fragment(null)
                    .build()
                val req = Request.Builder()
                    .url(verifyUrl)
                    .get()
                    .header("User-Agent", "213WebGuard-PassiveAuditor/1.0 (+ownership-verify)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.success(false)
                    }
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                    if (contentType.contains("html")) {
                        return@withContext Result.success(false)
                    }
                    val body = resp.body ?: return@withContext Result.success(false)
                    val source = body.source()
                    source.request(2048)
                    val preview = source.buffer.clone().readUtf8(minOf(source.buffer.size, 2048L))
                    Result.success(preview.contains(expectedToken, ignoreCase = false))
                }
            } catch (e: Exception) {
                Result.failure(
                    IOException("Vérification impossible : ${e.localizedMessage ?: "erreur réseau"}")
                )
            }
        }

    private fun extractTlsDetails(response: Response, isHttps: Boolean): TlsDetails {
        if (!isHttps) {
            return TlsDetails(
                isHttps = false,
                protocol = null,
                cipherSuite = null,
                issuer = null,
                subject = null,
                validFromMs = null,
                validUntilMs = null,
                daysRemaining = null,
                sanCount = 0
            )
        }
        val handshake = response.handshake
        val leafCert = handshake?.peerCertificates?.firstOrNull() as? X509Certificate
        val validUntilMs = leafCert?.notAfter?.time
        val daysRemaining = validUntilMs?.let {
            TimeUnit.MILLISECONDS.toDays(it - System.currentTimeMillis())
        }
        val sanCount = try {
            leafCert?.subjectAlternativeNames?.size ?: 0
        } catch (_: Exception) {
            0
        }
        return TlsDetails(
            isHttps = true,
            protocol = handshake?.tlsVersion?.javaName,
            cipherSuite = handshake?.cipherSuite?.javaName,
            issuer = leafCert?.issuerX500Principal?.name?.let { extractCommonName(it) },
            subject = leafCert?.subjectX500Principal?.name?.let { extractCommonName(it) },
            validFromMs = leafCert?.notBefore?.time,
            validUntilMs = validUntilMs,
            daysRemaining = daysRemaining,
            sanCount = sanCount
        )
    }

    private fun extractCommonName(dn: String): String {
        val cnMatch = Regex("(?:^|,\\s*)CN=([^,]+)").find(dn)
        val orgMatch = Regex("(?:^|,\\s*)O=([^,]+)").find(dn)
        return cnMatch?.groupValues?.get(1)?.trim()
            ?: orgMatch?.groupValues?.get(1)?.trim()
            ?: dn.take(48)
    }

    private fun redactCookieValue(rawCookie: String): String {
        val parts = rawCookie.split(";")
        if (parts.isEmpty()) return rawCookie
        val nameValue = parts.first().split("=", limit = 2)
        val redactedFirst = if (nameValue.size == 2) "${nameValue[0].trim()}=[masqué]" else nameValue[0].trim()
        val attrs = parts.drop(1).map { it.trim() }
        return (listOf(redactedFirst) + attrs).joinToString("; ")
    }

    private fun evaluateHttpsTransport(isHttps: Boolean, tls: TlsDetails, tlsError: String?): AuditFinding {
        return if (isHttps && tls.protocol != null) {
            AuditFinding(
                id = "https_transport",
                title = "Connexion HTTPS active",
                headerName = "HTTPS / TLS",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.PASS,
                summary = "Le trafic est chiffré entre le navigateur et le serveur.",
                details = "Le site répond correctement en HTTPS via ${tls.protocol}.",
                detectedValue = "${tls.protocol} · ${tls.cipherSuite ?: "inconnu"}",
                recommendation = "Maintenez HTTPS activé sur l'ensemble du domaine et des sous-domaines.",
                headerSnippet = "HTTPS actif (${tls.protocol})",
                nginxSnippet = "listen 443 ssl http2;",
                apacheSnippet = "SSLEngine on",
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "https_transport",
                title = "HTTPS absent ou invalide",
                headerName = "HTTPS / TLS",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.CRITICAL,
                summary = tlsError ?: "Le site est accessible sans chiffrement TLS.",
                details = "Sans HTTPS valide, les échanges (formulaires, cookies, contenus) peuvent être interceptés ou altérés sur le réseau.",
                detectedValue = tlsError ?: "HTTP en clair",
                recommendation = "Installez un certificat TLS valide (ex. Let's Encrypt) et forcez tout le trafic vers HTTPS.",
                headerSnippet = "Redirection 301 HTTP -> HTTPS requise",
                nginxSnippet = "server {\n  listen 80;\n  return 301 https://\$host\$request_uri;\n}",
                apacheSnippet = "Redirect permanent / https://exemple.com/",
                pointsDelta = -35
            )
        }
    }

    private fun evaluateTlsProtocol(tls: TlsDetails): AuditFinding {
        val protocol = tls.protocol ?: "Inconnu"
        return when (protocol) {
            "TLSv1.3" -> AuditFinding(
                id = "tls_version",
                title = "Protocole TLS 1.3 moderne",
                headerName = "TLS Version",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.PASS,
                summary = "Le serveur utilise la version la plus récente et la plus sûre de TLS.",
                details = "TLS 1.3 supprime les algorithmes obsolètes et accélère l'établissement de connexion chiffrée.",
                detectedValue = protocol,
                recommendation = "Conservez TLS 1.3 activé en priorité.",
                headerSnippet = "TLSv1.3",
                nginxSnippet = "ssl_protocols TLSv1.2 TLSv1.3;",
                apacheSnippet = "SSLProtocol -all +TLSv1.2 +TLSv1.3",
                pointsDelta = 0
            )
            "TLSv1.2" -> AuditFinding(
                id = "tls_version",
                title = "Protocole TLS 1.2 (correct)",
                headerName = "TLS Version",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.LOW,
                summary = "TLS 1.2 reste sûr, mais TLS 1.3 est recommandé.",
                details = "La négociation a choisi TLS 1.2. Activer TLS 1.3 améliore la sécurité cryptographique et la latence.",
                detectedValue = protocol,
                recommendation = "Activez TLS 1.3 tout en gardant TLS 1.2 pour la compatibilité.",
                headerSnippet = "TLSv1.2",
                nginxSnippet = "ssl_protocols TLSv1.2 TLSv1.3;\nssl_prefer_server_ciphers off;",
                apacheSnippet = "SSLProtocol -all +TLSv1.2 +TLSv1.3",
                pointsDelta = -3
            )
            else -> AuditFinding(
                id = "tls_version",
                title = "Version TLS obsolète détectée",
                headerName = "TLS Version",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.HIGH,
                summary = "Le protocole $protocol n'est plus considéré comme sûr.",
                details = "Les anciennes versions (TLS 1.0/1.1) présentent des faiblesses connues et doivent être désactivées.",
                detectedValue = protocol,
                recommendation = "Désactivez SSLv3, TLS 1.0 et TLS 1.1 ; n'autorisez que TLS 1.2 et 1.3.",
                headerSnippet = "TLSv1.2 / TLSv1.3 uniquement",
                nginxSnippet = "ssl_protocols TLSv1.2 TLSv1.3;",
                apacheSnippet = "SSLProtocol -all +TLSv1.2 +TLSv1.3",
                pointsDelta = -18
            )
        }
    }

    private fun evaluateCertificateExpiry(tls: TlsDetails): AuditFinding {
        val days = tls.daysRemaining ?: return AuditFinding(
            id = "cert_expiry",
            title = "Expiration du certificat non vérifiable",
            headerName = "Certificat X.509",
            category = AuditCategory.TRANSPORT,
            severity = AuditSeverity.LOW,
            summary = "Impossible de lire la date d'expiration du certificat.",
            details = "Vérifiez manuellement le renouvellement automatique de votre certificat TLS.",
            detectedValue = null,
            recommendation = "Surveillez l'expiration du certificat au moins 30 jours avant échéance.",
            headerSnippet = "Renouvellement automatique recommandé",
            nginxSnippet = "# Utilisez certbot renew --dry-run",
            apacheSnippet = "# Utilisez certbot renew --dry-run",
            pointsDelta = -2
        )
        val formattedDate = tls.validUntilMs?.let {
            SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(it))
        } ?: "—"

        return when {
            days < 0 -> AuditFinding(
                id = "cert_expiry",
                title = "Certificat TLS expiré",
                headerName = "Certificat X.509",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.CRITICAL,
                summary = "Le certificat a expiré le $formattedDate.",
                details = "Les navigateurs affichent un avertissement bloquant pour tous les visiteurs.",
                detectedValue = "Expiré depuis ${-days} j ($formattedDate)",
                recommendation = "Renouvelez immédiatement le certificat TLS et automatisez son renouvellement.",
                headerSnippet = "Certificat expiré",
                nginxSnippet = "# certbot renew && systemctl reload nginx",
                apacheSnippet = "# certbot renew && systemctl reload apache2",
                pointsDelta = -25
            )
            days <= 14 -> AuditFinding(
                id = "cert_expiry",
                title = "Certificat TLS bientôt expiré",
                headerName = "Certificat X.509",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.HIGH,
                summary = "Expiration prévue dans $days jours ($formattedDate).",
                details = "Un délai inférieur à 15 jours expose le site à une interruption imminente.",
                detectedValue = "$days j restants ($formattedDate)",
                recommendation = "Déclenchez le renouvellement du certificat et vérifiez la tâche cron/systemd.",
                headerSnippet = "Expiration imminente",
                nginxSnippet = "# certbot renew && systemctl reload nginx",
                apacheSnippet = "# certbot renew && systemctl reload apache2",
                pointsDelta = -10
            )
            days <= 30 -> AuditFinding(
                id = "cert_expiry",
                title = "Renouvellement TLS à surveiller",
                headerName = "Certificat X.509",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.LOW,
                summary = "Le certificat expire dans $days jours ($formattedDate).",
                details = "Les certificats automatisés (ex. Let's Encrypt) se renouvellent généralement autour de 30 jours restants.",
                detectedValue = "$days j restants ($formattedDate)",
                recommendation = "Vérifiez que l'automatisation de renouvellement fonctionne sans erreur.",
                headerSnippet = "Valide jusqu'au $formattedDate",
                nginxSnippet = "# certbot renew --dry-run",
                apacheSnippet = "# certbot renew --dry-run",
                pointsDelta = -2
            )
            else -> AuditFinding(
                id = "cert_expiry",
                title = "Certificat TLS valide",
                headerName = "Certificat X.509",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.PASS,
                summary = "Expire dans $days jours ($formattedDate).",
                details = "Émis par ${tls.issuer ?: "autorité reconnue"} (${tls.sanCount} noms couverts).",
                detectedValue = "$days j restants ($formattedDate)",
                recommendation = "Aucune action immédiate requise.",
                headerSnippet = "Valide jusqu'au $formattedDate",
                nginxSnippet = "# Renouvellement automatique OK",
                apacheSnippet = "# Renouvellement automatique OK",
                pointsDelta = 0
            )
        }
    }

    private fun evaluateHttpRedirect(redirectsToHttps: Boolean?, isHttps: Boolean): AuditFinding {
        return when {
            redirectsToHttps == true -> AuditFinding(
                id = "http_redirect",
                title = "Redirection HTTP → HTTPS active",
                headerName = "Redirection 301/308",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.PASS,
                summary = "Les requêtes HTTP non chiffrées sont automatiquement redirigées vers HTTPS.",
                details = "Cela réduit le risque qu'un visiteur reste accidentellement sur une connexion non chiffrée.",
                detectedValue = "HTTP redirige vers HTTPS",
                recommendation = "Préférez un code HTTP 301 ou 308 permanent et combinez-le avec HSTS.",
                headerSnippet = "HTTP 301 -> https://...",
                nginxSnippet = "return 301 https://\$host\$request_uri;",
                apacheSnippet = "Redirect permanent / https://exemple.com/",
                pointsDelta = 0
            )
            redirectsToHttps == false && isHttps -> AuditFinding(
                id = "http_redirect",
                title = "Redirection HTTP → HTTPS absente",
                headerName = "Redirection 301/308",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.MEDIUM,
                summary = "Le port 80 (HTTP) ne redirige pas immédiatement vers HTTPS.",
                details = "Si un utilisateur saisit http://, la première requête reste exposée en clair.",
                detectedValue = "Pas de redirection 3xx vers HTTPS",
                recommendation = "Configurez une redirection permanente 301 ou 308 du port 80 vers HTTPS.",
                headerSnippet = "HTTP/1.1 301 Moved Permanently",
                nginxSnippet = "server {\n  listen 80;\n  return 301 https://\$host\$request_uri;\n}",
                apacheSnippet = "RewriteEngine On\nRewriteCond %{HTTPS} off\nRewriteRule ^ https://%{HTTP_HOST}%{REQUEST_URI} [R=301,L]",
                pointsDelta = -8
            )
            else -> AuditFinding(
                id = "http_redirect",
                title = "Port HTTP fermé ou inaccessible",
                headerName = "Redirection 301/308",
                category = AuditCategory.TRANSPORT,
                severity = AuditSeverity.PASS,
                summary = "Aucune réponse HTTP en clair détectée sur le port 80.",
                details = if (isHttps) "Le serveur semble servir exclusivement en HTTPS ou filtrer le port 80." else "Vérifiez la configuration du port 80.",
                detectedValue = "Aucune réponse sur HTTP:80",
                recommendation = "Aucune action requise si HTTPS-only est voulu.",
                headerSnippet = "Port 80 filtré",
                nginxSnippet = "# Optionnel : redirection 301 sur le port 80",
                apacheSnippet = "# Optionnel : redirection 301 sur le port 80",
                pointsDelta = 0
            )
        }
    }

    private fun evaluateHsts(value: String?, isHttps: Boolean): AuditFinding {
        val headerName = "Strict-Transport-Security"
        val recommendedHeader = "Strict-Transport-Security: max-age=31536000; includeSubDomains; preload"
        val nginx = "add_header Strict-Transport-Security \"max-age=31536000; includeSubDomains; preload\" always;"
        val apache = "Header always set Strict-Transport-Security \"max-age=31536000; includeSubDomains; preload\""

        if (!isHttps || value.isNullOrBlank()) {
            return AuditFinding(
                id = "hsts",
                title = "En-tête HSTS manquant",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.HIGH,
                summary = "Le navigateur n'est pas forcé de toujours utiliser HTTPS.",
                details = "Sans HSTS, une attaque de rétrogradation (SSL stripping) peut tenter de ramener un visiteur vers HTTP lors de sa première visite.",
                detectedValue = null,
                recommendation = "Envoyez Strict-Transport-Security avec un max-age d'au moins 1 an (31536000 s).",
                headerSnippet = recommendedHeader,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -12
            )
        }

        val maxAge = Regex("max-age\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(value)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val hasIncludeSub = value.contains("includeSubDomains", ignoreCase = true)

        return when {
            maxAge < 15_552_000L -> AuditFinding(
                id = "hsts",
                title = "Durée HSTS trop courte",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.MEDIUM,
                summary = "Le max-age ($maxAge s) est inférieur à 6 mois (15552000 s).",
                details = "Une durée trop faible réduit fortement l'efficacité de la protection HSTS entre deux visites.",
                detectedValue = value,
                recommendation = "Augmentez max-age à 31536000 (1 an) et ajoutez includeSubDomains si compatible.",
                headerSnippet = recommendedHeader,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -6
            )
            !hasIncludeSub -> AuditFinding(
                id = "hsts",
                title = "HSTS actif (sans includeSubDomains)",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "HSTS est bien configuré sur le domaine principal.",
                details = "L'option includeSubDomains protège également tous vos sous-domaines si ils supportent tous HTTPS.",
                detectedValue = value,
                recommendation = "Ajoutez includeSubDomains lorsque tous vos sous-domaines utilisent HTTPS.",
                headerSnippet = recommendedHeader,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -2
            )
            else -> AuditFinding(
                id = "hsts",
                title = "HSTS solidement configuré",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "Le navigateur mémorise durablement l'obligation HTTPS.",
                details = "Durée max-age de $maxAge secondes avec includeSubDomains activé.",
                detectedValue = value,
                recommendation = "Vous pouvez éventuellement inscrire le domaine sur hstspreload.org si preload est présent.",
                headerSnippet = value,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateCsp(value: String?): AuditFinding {
        val headerName = "Content-Security-Policy"
        val recHeader = "Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'"
        val nginx = "add_header Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'\" always;"
        val apache = "Header always set Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'\""

        if (value.isNullOrBlank()) {
            return AuditFinding(
                id = "csp",
                title = "Politique CSP absente",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.HIGH,
                summary = "Aucune règle ne limite l'origine des scripts et ressources.",
                details = "Content-Security-Policy (CSP) est la principale défense en profondeur contre l'injection de scripts tiers (XSS) et le chargement de ressources non autorisées.",
                detectedValue = null,
                recommendation = "Déployez d'abord une CSP en mode Report-Only puis activez-la en mode bloquant.",
                headerSnippet = recHeader,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -15
            )
        }

        val lower = value.lowercase(Locale.ROOT)
        val hasUnsafeInline = lower.contains("'unsafe-inline'")
        val hasUnsafeEval = lower.contains("'unsafe-eval'")
        val hasWildcardScript = Regex("script-src[^;]*\\*").containsMatchIn(lower)

        return if (hasUnsafeEval || hasWildcardScript || (hasUnsafeInline && !lower.contains("nonce-") && !lower.contains("sha256-"))) {
            val warnings = buildList {
                if (hasUnsafeInline) add("'unsafe-inline'")
                if (hasUnsafeEval) add("'unsafe-eval'")
                if (hasWildcardScript) add("joker '*'")
            }.joinToString(", ")
            AuditFinding(
                id = "csp",
                title = "CSP présente mais permissive",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.MEDIUM,
                summary = "Directives affaiblissantes détectées : $warnings.",
                details = "Ces directives autorisent des scripts en ligne ou arbitraires, ce qui diminue la protection offerte par la CSP.",
                detectedValue = value.take(260),
                recommendation = "Remplacez 'unsafe-inline' et '*' par des nonces ou haches SHA-256 pour vos scripts.",
                headerSnippet = recHeader,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -7
            )
        } else {
            AuditFinding(
                id = "csp",
                title = "Politique CSP bien définie",
                headerName = headerName,
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "Le navigateur applique des restrictions strictes sur les ressources.",
                details = "La CSP est active sans directive critique évidente ('unsafe-eval' ni joker script-src '*').",
                detectedValue = value.take(260),
                recommendation = "Continuez à auditer régulièrement vos directives CSP (notamment object-src 'none' et base-uri).",
                headerSnippet = value.take(180),
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateXContentTypeOptions(value: String?): AuditFinding {
        val headerName = "X-Content-Type-Options"
        val rec = "X-Content-Type-Options: nosniff"
        val nginx = "add_header X-Content-Type-Options \"nosniff\" always;"
        val apache = "Header always set X-Content-Type-Options \"nosniff\""
        return if (value?.trim().equals("nosniff", ignoreCase = true)) {
            AuditFinding(
                id = "x_content_type",
                title = "Protection MIME-sniffing active",
                headerName = headerName,
                category = AuditCategory.XSS,
                severity = AuditSeverity.PASS,
                summary = "Le navigateur respecte strictement le type Content-Type déclaré.",
                details = "Empêche l'exécution accidentelle de fichiers texte ou images interprétés comme du JavaScript.",
                detectedValue = value,
                recommendation = "Conservez la valeur nosniff sur toutes les réponses.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "x_content_type",
                title = "X-Content-Type-Options manquant",
                headerName = headerName,
                category = AuditCategory.XSS,
                severity = AuditSeverity.MEDIUM,
                summary = "Le navigateur peut deviner le type MIME d'une réponse.",
                details = "Sans nosniff, un fichier téléversé avec un type ambigu peut parfois être interprété comme un script exécutable.",
                detectedValue = value,
                recommendation = "Ajoutez systématiquement X-Content-Type-Options: nosniff.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -6
            )
        }
    }

    private fun evaluateFrameProtection(xfo: String?, csp: String?): AuditFinding {
        val hasCspFrameAncestors = csp?.contains("frame-ancestors", ignoreCase = true) == true
        val normalizedXfo = xfo?.trim()?.uppercase(Locale.ROOT)
        val validXfo = normalizedXfo == "DENY" || normalizedXfo == "SAMEORIGIN"
        val rec = "X-Frame-Options: DENY"
        val nginx = "add_header X-Frame-Options \"DENY\" always;"
        val apache = "Header always set X-Frame-Options \"DENY\""

        return if (validXfo || hasCspFrameAncestors) {
            AuditFinding(
                id = "frame_protection",
                title = "Protection anti-clickjacking active",
                headerName = "X-Frame-Options / frame-ancestors",
                category = AuditCategory.CLICKJACKING,
                severity = AuditSeverity.PASS,
                summary = "L'intégration du site dans une iframe tierce est restreinte.",
                details = if (hasCspFrameAncestors) {
                    "La directive CSP frame-ancestors protège efficacement contre le détournement de clics."
                } else {
                    "L'en-tête X-Frame-Options ($normalizedXfo) empêche le clickjacking."
                },
                detectedValue = xfo ?: "CSP frame-ancestors actif",
                recommendation = "Combinez idéalement CSP frame-ancestors avec X-Frame-Options pour les anciens navigateurs.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "frame_protection",
                title = "Risque de clickjacking (iframe)",
                headerName = "X-Frame-Options",
                category = AuditCategory.CLICKJACKING,
                severity = AuditSeverity.MEDIUM,
                summary = "Ni X-Frame-Options ni CSP frame-ancestors n'ont été détectés.",
                details = "Un site tiers peut afficher vos pages dans une iframe transparente pour tromper les clics d'utilisateurs.",
                detectedValue = xfo,
                recommendation = "Ajoutez X-Frame-Options: DENY (ou SAMEORIGIN) et CSP frame-ancestors 'none'.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -8
            )
        }
    }

    private fun evaluateReferrerPolicy(value: String?): AuditFinding {
        val safePolicies = setOf(
            "no-referrer",
            "same-origin",
            "strict-origin",
            "strict-origin-when-cross-origin",
            "no-referrer-when-downgrade"
        )
        val rec = "Referrer-Policy: strict-origin-when-cross-origin"
        val nginx = "add_header Referrer-Policy \"strict-origin-when-cross-origin\" always;"
        val apache = "Header always set Referrer-Policy \"strict-origin-when-cross-origin\""

        if (value.isNullOrBlank()) {
            return AuditFinding(
                id = "referrer_policy",
                title = "Referrer-Policy manquant",
                headerName = "Referrer-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "Le contrôle des URL transmises dans l'en-tête Referer n'est pas explicite.",
                details = "Une politique stricte évite de divulguer des chemins internes ou paramètres sensibles à des domaines tiers.",
                detectedValue = null,
                recommendation = "Définissez strict-origin-when-cross-origin ou no-referrer.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -4
            )
        }

        val tokens = value.split(",").map { it.trim().lowercase(Locale.ROOT) }
        val effective = tokens.lastOrNull().orEmpty()
        return if (effective in safePolicies) {
            AuditFinding(
                id = "referrer_policy",
                title = "Referrer-Policy conforme",
                headerName = "Referrer-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "Les informations de provenance transmises sont correctement limitées.",
                details = "Politique active : $effective.",
                detectedValue = value,
                recommendation = "Conservez cette configuration.",
                headerSnippet = "Referrer-Policy: $effective",
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "referrer_policy",
                title = "Referrer-Policy trop permissive",
                headerName = "Referrer-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.MEDIUM,
                summary = "La valeur '$effective' peut divulguer des URL complètes.",
                details = "Des jetons ou identifiants présents dans l'URL risquent d'être envoyés à des services tiers.",
                detectedValue = value,
                recommendation = "Passez à strict-origin-when-cross-origin ou no-referrer.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -5
            )
        }
    }

    private fun evaluatePermissionsPolicy(value: String?): AuditFinding {
        val rec = "Permissions-Policy: camera=(), microphone=(), geolocation=()"
        val nginx = "add_header Permissions-Policy \"camera=(), microphone=(), geolocation=()\" always;"
        val apache = "Header always set Permissions-Policy \"camera=(), microphone=(), geolocation=()\""

        return if (!value.isNullOrBlank()) {
            AuditFinding(
                id = "permissions_policy",
                title = "Permissions-Policy défini",
                headerName = "Permissions-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "L'accès aux API sensibles du navigateur est encadré.",
                details = "La restriction explicite de la caméra, du micro et de la géolocalisation limite la surface d'exposition.",
                detectedValue = value.take(200),
                recommendation = "Désactivez toutes les fonctionnalités navigateur inutiles à votre site.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "permissions_policy",
                title = "Permissions-Policy absent",
                headerName = "Permissions-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "Aucune restriction explicite sur les capteurs et API du navigateur.",
                details = "Cet en-tête bloque les iframes tierces qui tenteraient d'utiliser caméra, micro ou géolocalisation.",
                detectedValue = null,
                recommendation = "Déclarez une Permissions-Policy restrictive selon les besoins réels de vos pages.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -3
            )
        }
    }

    private fun evaluateCoop(value: String?): AuditFinding {
        val rec = "Cross-Origin-Opener-Policy: same-origin"
        val nginx = "add_header Cross-Origin-Opener-Policy \"same-origin\" always;"
        val apache = "Header always set Cross-Origin-Opener-Policy \"same-origin\""
        val lower = value?.trim()?.lowercase(Locale.ROOT)
        return if (lower == "same-origin" || lower == "same-origin-allow-popups") {
            AuditFinding(
                id = "coop",
                title = "Isolation d'onglet COOP active",
                headerName = "Cross-Origin-Opener-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "La fenêtre du navigateur est isolée des autres origines.",
                details = "Protège contre certaines interactions inter-fenêtres et attaques par canaux auxiliaires.",
                detectedValue = value,
                recommendation = "Conservez COOP activé.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "coop",
                title = "Cross-Origin-Opener-Policy absent",
                headerName = "Cross-Origin-Opener-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "Isolation des contextes de navigation non activée.",
                details = "COOP empêche un onglet externe de conserver une référence window.opener vers votre site.",
                detectedValue = value,
                recommendation = "Ajoutez same-origin (ou same-origin-allow-popups si vous utilisez des popups OAuth).",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -2
            )
        }
    }

    private fun evaluateCorp(value: String?): AuditFinding {
        val rec = "Cross-Origin-Resource-Policy: same-origin"
        val nginx = "add_header Cross-Origin-Resource-Policy \"same-origin\" always;"
        val apache = "Header always set Cross-Origin-Resource-Policy \"same-origin\""
        val lower = value?.trim()?.lowercase(Locale.ROOT)
        return if (lower == "same-origin" || lower == "same-site" || lower == "cross-origin") {
            AuditFinding(
                id = "corp",
                title = "Cross-Origin-Resource-Policy défini",
                headerName = "Cross-Origin-Resource-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "Le partage inter-origines des ressources est explicitement déclaré.",
                details = "Politique active : $lower.",
                detectedValue = value,
                recommendation = "Préférez same-origin ou same-site pour les ressources privées.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "corp",
                title = "Cross-Origin-Resource-Policy absent",
                headerName = "Cross-Origin-Resource-Policy",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "Le chargement inter-origines des ressources n'est pas restreint.",
                details = "CORP aide à empêcher des sites tiers d'embarquer ou lire certaines ressources sensibles.",
                detectedValue = null,
                recommendation = "Définissez CORP sur same-site ou same-origin lorsque possible.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -2
            )
        }
    }

    private fun evaluateCors(acao: String?, acac: String?): AuditFinding {
        val wildcard = acao?.trim() == "*"
        val credentials = acac?.trim().equals("true", ignoreCase = true)
        return when {
            wildcard && credentials -> AuditFinding(
                id = "cors",
                title = "Configuration CORS critique",
                headerName = "Access-Control-Allow-Origin",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.CRITICAL,
                summary = "CORS combine le joker '*' et Allow-Credentials: true.",
                details = "Autoriser toutes les origines avec des identifiants expose les données de session à d'autres domaines.",
                detectedValue = "ACAO: $acao | ACAC: $acac",
                recommendation = "Remplacez '*' par une liste explicite de domaines de confiance.",
                headerSnippet = "Access-Control-Allow-Origin: https://app.exemple.com",
                nginxSnippet = "add_header Access-Control-Allow-Origin \"https://app.exemple.com\" always;",
                apacheSnippet = "Header always set Access-Control-Allow-Origin \"https://app.exemple.com\"",
                pointsDelta = -15
            )
            wildcard -> AuditFinding(
                id = "cors",
                title = "CORS ouvert à toutes les origines (*)",
                headerName = "Access-Control-Allow-Origin",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.LOW,
                summary = "N'importe quel domaine peut lire cette réponse via le navigateur.",
                details = "Acceptable pour une API publique sans authentification, déconseillé pour des pages privées.",
                detectedValue = acao,
                recommendation = "Restreignez CORS aux seuls domaines nécessaires si la réponse est sensible.",
                headerSnippet = "Access-Control-Allow-Origin: https://app.exemple.com",
                nginxSnippet = "add_header Access-Control-Allow-Origin \"https://app.exemple.com\" always;",
                apacheSnippet = "Header always set Access-Control-Allow-Origin \"https://app.exemple.com\"",
                pointsDelta = -2
            )
            else -> AuditFinding(
                id = "cors",
                title = "Politique CORS prudente",
                headerName = "Access-Control-Allow-Origin",
                category = AuditCategory.HEADERS,
                severity = AuditSeverity.PASS,
                summary = "Aucune ouverture CORS wildcard dangereuse détectée.",
                details = acao?.let { "Origine autorisée : $it" } ?: "Pas d'en-tête CORS ouvert renvoyé.",
                detectedValue = acao ?: "Non défini (même origine par défaut)",
                recommendation = "Maintenez une liste blanche explicite d'origines autorisées.",
                headerSnippet = "Origine restreinte par défaut",
                nginxSnippet = "# Aucun wildcard '*' configuré",
                apacheSnippet = "# Aucun wildcard '*' configuré",
                pointsDelta = 0
            )
        }
    }

    private fun evaluateCookies(setCookies: List<String>, isHttps: Boolean): AuditFinding {
        if (setCookies.isEmpty()) {
            return AuditFinding(
                id = "cookies",
                title = "Aucun cookie déposé à l'accueil",
                headerName = "Set-Cookie",
                category = AuditCategory.COOKIES,
                severity = AuditSeverity.PASS,
                summary = "La réponse initiale n'a pas envoyé d'en-tête Set-Cookie.",
                details = "Aucun attribut de cookie faible détecté lors de ce chargement passif.",
                detectedValue = null,
                recommendation = "Pour vos cookies de session, activez toujours Secure, HttpOnly et SameSite=Lax/Strict.",
                headerSnippet = "Set-Cookie: session=...; Secure; HttpOnly; SameSite=Lax",
                nginxSnippet = "proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";",
                apacheSnippet = "Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax",
                pointsDelta = 0
            )
        }

        val issues = mutableListOf<String>()
        var missingSecure = 0
        var missingHttpOnly = 0
        var missingSameSite = 0

        setCookies.forEach { cookie ->
            val lower = cookie.lowercase(Locale.ROOT)
            val name = cookie.substringBefore('=').trim()
            if (!lower.contains("; secure") && !lower.endsWith("secure")) {
                missingSecure++
                issues.add("$name sans Secure")
            }
            if (!lower.contains("httponly")) {
                missingHttpOnly++
                issues.add("$name sans HttpOnly")
            }
            if (!lower.contains("samesite=")) {
                missingSameSite++
                issues.add("$name sans SameSite")
            }
        }

        return if (issues.isEmpty()) {
            AuditFinding(
                id = "cookies",
                title = "Attributs de cookies sécurisés",
                headerName = "Set-Cookie",
                category = AuditCategory.COOKIES,
                severity = AuditSeverity.PASS,
                summary = "${setCookies.size} cookie(s) vérifié(s) avec Secure, HttpOnly et SameSite.",
                details = "Les drapeaux de protection recommandés contre le vol de session et le CSRF sont présents.",
                detectedValue = "${setCookies.size} cookie(s) conformes",
                recommendation = "Conservez ces attributs sur tous les cookies d'authentification.",
                headerSnippet = "Set-Cookie: id=...; Secure; HttpOnly; SameSite=Lax",
                nginxSnippet = "proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";",
                apacheSnippet = "Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax",
                pointsDelta = 0
            )
        } else {
            val severity = if (missingSecure > 0 && isHttps) AuditSeverity.HIGH else AuditSeverity.MEDIUM
            val delta = -(minOf(missingSecure * 4 + missingHttpOnly * 3 + missingSameSite * 2, 12))
            AuditFinding(
                id = "cookies",
                title = "Cookies avec drapeaux manquants",
                headerName = "Set-Cookie",
                category = AuditCategory.COOKIES,
                severity = severity,
                summary = "${issues.size} attribut(s) de sécurité absent(s) sur ${setCookies.size} cookie(s).",
                details = "Détails : ${issues.take(6).joinToString(" · ")}.",
                detectedValue = setCookies.joinToString("\n") { redactCookieValue(it) }.take(240),
                recommendation = "Ajoutez Secure, HttpOnly et SameSite=Lax (ou Strict) sur les cookies sensibles.",
                headerSnippet = "Set-Cookie: session=...; Secure; HttpOnly; SameSite=Lax",
                nginxSnippet = "proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";",
                apacheSnippet = "Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax",
                pointsDelta = delta
            )
        }
    }

    private fun evaluateServerDisclosure(headers: okhttp3.Headers): AuditFinding {
        val exposed = mutableListOf<String>()
        listOf("Server", "X-Powered-By", "X-AspNet-Version", "X-AspNetMvc-Version").forEach { name ->
            val v = headers[name]
            if (!v.isNullOrBlank()) {
                val hasVersion = Regex("\\d+\\.\\d+").containsMatchIn(v)
                if (name != "Server" || hasVersion) {
                    exposed.add("$name: $v")
                }
            }
        }
        return if (exposed.isEmpty()) {
            AuditFinding(
                id = "server_disclosure",
                title = "Empreinte serveur discrète",
                headerName = "Server / X-Powered-By",
                category = AuditCategory.DISCLOSURE,
                severity = AuditSeverity.PASS,
                summary = "Aucune version logicielle détaillée n'est divulguée.",
                details = "Masquer les versions techniques complique le ciblage opportuniste par version.",
                detectedValue = headers["Server"] ?: "Non divulgué",
                recommendation = "Maintenez les bannières serveur minimales.",
                headerSnippet = "server_tokens off;",
                nginxSnippet = "server_tokens off;",
                apacheSnippet = "ServerTokens Prod\nServerSignature Off",
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "server_disclosure",
                title = "Versions serveur divulguées",
                headerName = "Server / X-Powered-By",
                category = AuditCategory.DISCLOSURE,
                severity = AuditSeverity.LOW,
                summary = "Des en-têtes exposent la pile technique ou son numéro de version.",
                details = "En-têtes repérés : ${exposed.joinToString(" · ")}.",
                detectedValue = exposed.joinToString(" | "),
                recommendation = "Masquez les numéros de version dans Server et supprimez X-Powered-By.",
                headerSnippet = "Supprimer X-Powered-By / masquer version Server",
                nginxSnippet = "server_tokens off;\nproxy_hide_header X-Powered-By;",
                apacheSnippet = "ServerTokens Prod\nServerSignature Off\nHeader unset X-Powered-By",
                pointsDelta = -3
            )
        }
    }

    private fun evaluateSecurityTxt(found: Boolean): AuditFinding {
        return if (found) {
            AuditFinding(
                id = "security_txt",
                title = "Fichier security.txt publié",
                headerName = "RFC 9116",
                category = AuditCategory.DISCLOSURE,
                severity = AuditSeverity.PASS,
                summary = "Un canal officiel de signalement de failles est présent.",
                details = "Le fichier /.well-known/security.txt facilite le signalement responsable par les chercheurs.",
                detectedValue = "Présent (Contact: détecté)",
                recommendation = "Pensez à maintenir la date Expires à jour.",
                headerSnippet = "/.well-known/security.txt",
                nginxSnippet = "# Fichier déjà en place",
                apacheSnippet = "# Fichier déjà en place",
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "security_txt",
                title = "security.txt non trouvé",
                headerName = "RFC 9116",
                category = AuditCategory.DISCLOSURE,
                severity = AuditSeverity.LOW,
                summary = "Aucun fichier /.well-known/security.txt valide détecté.",
                details = "Recommandé par la RFC 9116 pour indiquer comment contacter votre équipe sécurité.",
                detectedValue = null,
                recommendation = "Publiez un court fichier texte avec vos champs Contact et Expires.",
                headerSnippet = "Contact: mailto:security@exemple.com\nExpires: 2027-12-31T00:00:00.000Z",
                nginxSnippet = "location = /.well-known/security.txt {\n  default_type text/plain;\n}",
                apacheSnippet = "# Placer dans /.well-known/security.txt",
                pointsDelta = -1
            )
        }
    }

    private fun evaluateMixedContent(csp: String?, isHttps: Boolean): AuditFinding {
        val lower = csp?.lowercase(Locale.ROOT).orEmpty()
        val hasUpgrade = lower.contains("upgrade-insecure-requests")
        val hasBlockMixed = lower.contains("block-all-mixed-content")
        val rec = "Content-Security-Policy: upgrade-insecure-requests;"
        val nginx = "add_header Content-Security-Policy \"upgrade-insecure-requests;\" always;"
        val apache = "Header always set Content-Security-Policy \"upgrade-insecure-requests;\""

        return when {
            !isHttps -> AuditFinding(
                id = "mixed_content",
                title = "Scripts / contenu mixte non protégés",
                headerName = "upgrade-insecure-requests",
                category = AuditCategory.MIXED_CONTENT,
                severity = AuditSeverity.HIGH,
                summary = "Le site ne fonctionne pas en HTTPS.",
                details = "Sans HTTPS, toutes les ressources et scripts sont chargés en clair. Ce contrôle reste passif (sans exécution du DOM).",
                detectedValue = "HTTP non chiffré",
                recommendation = "Activez HTTPS et ajoutez la directive CSP upgrade-insecure-requests.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -5
            )
            hasUpgrade || hasBlockMixed -> AuditFinding(
                id = "mixed_content",
                title = "Protection contre le contenu mixte active",
                headerName = "CSP upgrade-insecure-requests",
                category = AuditCategory.MIXED_CONTENT,
                severity = AuditSeverity.PASS,
                summary = "Le navigateur est invité à bloquer ou convertir les scripts HTTP en HTTPS.",
                details = "Directive détectée : ${if (hasUpgrade) "upgrade-insecure-requests" else "block-all-mixed-content"}. Contrôle passif via en-têtes uniquement.",
                detectedValue = if (hasUpgrade) "upgrade-insecure-requests" else "block-all-mixed-content",
                recommendation = "Conservez cette directive et servez tous les scripts/images via HTTPS.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
            else -> AuditFinding(
                id = "mixed_content",
                title = "Directive anti-contenu mixte absente",
                headerName = "upgrade-insecure-requests",
                category = AuditCategory.MIXED_CONTENT,
                severity = AuditSeverity.LOW,
                summary = "Aucune directive CSP n'oblige le navigateur à passer les ressources HTTP en HTTPS.",
                details = "En mode passif, l'application vérifie la directive serveur upgrade-insecure-requests (elle n'analyse pas le DOM exécuté).",
                detectedValue = null,
                recommendation = "Ajoutez upgrade-insecure-requests à votre Content-Security-Policy.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -2
            )
        }
    }

    private fun evaluateXssDefenseSummary(
        csp: String?,
        xContentType: String?,
        setCookies: List<String>
    ): AuditFinding {
        val lowerCsp = csp?.lowercase(Locale.ROOT).orEmpty()
        val hasCsp = !csp.isNullOrBlank()
        val weakCsp = lowerCsp.contains("'unsafe-eval'") ||
            Regex("script-src[^;]*\\*").containsMatchIn(lowerCsp) ||
            (lowerCsp.contains("'unsafe-inline'") && !lowerCsp.contains("nonce-") && !lowerCsp.contains("sha256-"))
        val hasNosniff = xContentType?.trim().equals("nosniff", ignoreCase = true)
        val cookiesMissingHttpOnly = setCookies.count { !it.lowercase(Locale.ROOT).contains("httponly") }

        val rec = "CSP stricte (nonces/hashes) + X-Content-Type-Options: nosniff + cookies HttpOnly"
        val nginx = "add_header Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'\" always;\nadd_header X-Content-Type-Options \"nosniff\" always;"
        val apache = "Header always set Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'\"\nHeader always set X-Content-Type-Options \"nosniff\""

        return if (hasCsp && !weakCsp && hasNosniff && cookiesMissingHttpOnly == 0) {
            AuditFinding(
                id = "xss_posture",
                title = "Défense passive anti-XSS solide",
                headerName = "CSP + nosniff + HttpOnly",
                category = AuditCategory.XSS,
                severity = AuditSeverity.PASS,
                summary = "Les protections navigateur contre l'injection de scripts sont bien combinées.",
                details = "Contrôle strictement passif (aucun script ni payload n'est injecté). L'encodage des sorties HTML reste à vérifier côté code source.",
                detectedValue = "CSP stricte · nosniff · HttpOnly OK",
                recommendation = "Continuez d'échapper systématiquement toutes les entrées utilisateur côté serveur et client.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            val missing = buildList {
                if (!hasCsp) add("CSP absente")
                else if (weakCsp) add("CSP permissive")
                if (!hasNosniff) add("nosniff absent")
                if (cookiesMissingHttpOnly > 0) add("$cookiesMissingHttpOnly cookie(s) sans HttpOnly")
            }.joinToString(" · ")
            AuditFinding(
                id = "xss_posture",
                title = "Défenses navigateur anti-XSS incomplètes",
                headerName = "CSP + nosniff + HttpOnly",
                category = AuditCategory.XSS,
                severity = if (!hasCsp) AuditSeverity.HIGH else AuditSeverity.MEDIUM,
                summary = missing,
                details = "Analyse passive uniquement : aucun test d'injection XSS n'est exécuté. Renforcez les en-têtes pour limiter l'impact d'une injection éventuelle.",
                detectedValue = missing,
                recommendation = "Déployez une CSP stricte sans 'unsafe-inline'/'unsafe-eval', activez nosniff et marquez les cookies HttpOnly.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0 // Scored via underlying individual checks to avoid double penalty
            )
        }
    }

    private fun evaluateCsrfDefenseSummary(
        setCookies: List<String>,
        acao: String?,
        acac: String?
    ): AuditFinding {
        val cookiesMissingSameSite = setCookies.count { !it.lowercase(Locale.ROOT).contains("samesite=") }
        val dangerousCors = acao?.trim() == "*" && acac?.trim().equals("true", ignoreCase = true)
        val rec = "Set-Cookie: ...; SameSite=Lax; Secure; HttpOnly"
        val nginx = "proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";"
        val apache = "Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax"

        return when {
            dangerousCors || cookiesMissingSameSite > 0 -> AuditFinding(
                id = "csrf_posture",
                title = "Protection passive anti-CSRF à renforcer",
                headerName = "SameSite / CORS",
                category = AuditCategory.CSRF,
                severity = if (dangerousCors) AuditSeverity.HIGH else AuditSeverity.MEDIUM,
                summary = if (dangerousCors) {
                    "CORS autorise '*' avec les identifiants."
                } else {
                    "$cookiesMissingSameSite cookie(s) sans attribut SameSite explicite."
                },
                details = "Vérification passive des en-têtes uniquement. Les jetons anti-CSRF des formulaires et API doivent être vérifiés en revue interne.",
                detectedValue = if (dangerousCors) "ACAO: * | ACAC: true" else "$cookiesMissingSameSite cookie(s) sans SameSite",
                recommendation = "Définissez SameSite=Lax ou Strict sur les cookies et vérifiez l'en-tête Origin + jeton CSRF côté serveur.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
            else -> AuditFinding(
                id = "csrf_posture",
                title = "Signaux passifs anti-CSRF conformes",
                headerName = "SameSite / CORS",
                category = AuditCategory.CSRF,
                severity = AuditSeverity.PASS,
                summary = "Aucun cookie sans SameSite ni CORS ouvert avec identifiants détecté.",
                details = "Complétez cette hygiène par des jetons anti-CSRF côté serveur sur toute action POST/PUT/DELETE.",
                detectedValue = "SameSite & CORS prudents",
                recommendation = "Maintenez SameSite=Lax/Strict et une liste blanche explicite pour CORS.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateAuthCacheHygiene(
        headers: okhttp3.Headers,
        isHttps: Boolean,
        setCookies: List<String>
    ): AuditFinding {
        val wwwAuth = headers["WWW-Authenticate"]
        val cacheControl = headers["Cache-Control"].orEmpty().lowercase(Locale.ROOT)
        val basicOverHttp = !isHttps && wwwAuth?.contains("basic", ignoreCase = true) == true
        val cachesWithSessionCookie = setCookies.isNotEmpty() &&
            !cacheControl.contains("no-store") &&
            !cacheControl.contains("private")

        val rec = "Cache-Control: no-store, private"
        val nginx = "add_header Cache-Control \"no-store, private\" always;"
        val apache = "Header always set Cache-Control \"no-store, private\""

        return when {
            basicOverHttp -> AuditFinding(
                id = "auth_privilege_hygiene",
                title = "Authentification Basic exposée en HTTP",
                headerName = "WWW-Authenticate",
                category = AuditCategory.AUTH_SESSION,
                severity = AuditSeverity.CRITICAL,
                summary = "Le serveur demande une authentification Basic sans chiffrement HTTPS.",
                details = "Les identifiants envoyés via Basic Auth en HTTP ne sont pas chiffrés. Note : le contournement d'auth et l'élévation de privilèges nécessitent un audit interne autorisé.",
                detectedValue = wwwAuth,
                recommendation = "Imposez HTTPS avant toute demande d'authentification et préférez des mécanismes modernes (OAuth2/OIDC + MFA).",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -10
            )
            cachesWithSessionCookie -> AuditFinding(
                id = "auth_privilege_hygiene",
                title = "Cache public possible avec cookie déposé",
                headerName = "Cache-Control",
                category = AuditCategory.AUTH_SESSION,
                severity = AuditSeverity.LOW,
                summary = "La réponse dépose un cookie sans directive no-store ni private.",
                details = "Éviter la mise en cache partagée des réponses authentifiées réduit le risque d'exposition inter-comptes. Le contrôle des droits (privilèges) se vérifie uniquement côté serveur.",
                detectedValue = headers["Cache-Control"] ?: "Absent",
                recommendation = "Ajoutez Cache-Control: no-store, private sur les pages authentifiées et contrôlez chaque permission côté serveur.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -2
            )
            else -> AuditFinding(
                id = "auth_privilege_hygiene",
                title = "Hygiène passive Auth & session correcte",
                headerName = "Cache-Control / Auth",
                category = AuditCategory.AUTH_SESSION,
                severity = AuditSeverity.PASS,
                summary = "Aucune authentification Basic en clair ni cache ambigu sur cookie détecté.",
                details = "Rappel : le contournement d'authentification et l'élévation de privilèges ne se testent pas passivement par URL ; vérifiez les autorisations dans votre code serveur.",
                detectedValue = headers["Cache-Control"] ?: "Standard",
                recommendation = "Appliquez le principe du moindre privilège et l'authentification multifacteur (MFA) côté serveur.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateDataLeakPrevention(headers: okhttp3.Headers, isHttps: Boolean): AuditFinding {
        val referrer = headers["Referrer-Policy"]
        val hasSafeReferrer = !referrer.isNullOrBlank() &&
            !referrer.contains("unsafe-url", ignoreCase = true)
        val hasNoSniff = headers["X-Content-Type-Options"]?.trim().equals("nosniff", ignoreCase = true)
        val rec = "Referrer-Policy: strict-origin-when-cross-origin\nX-Download-Options: noopen\nX-Permitted-Cross-Domain-Policies: none"
        val nginx = "add_header Referrer-Policy \"strict-origin-when-cross-origin\" always;\nadd_header X-Permitted-Cross-Domain-Policies \"none\" always;"
        val apache = "Header always set Referrer-Policy \"strict-origin-when-cross-origin\"\nHeader always set X-Permitted-Cross-Domain-Policies \"none\""

        return if (isHttps && hasSafeReferrer && hasNoSniff) {
            AuditFinding(
                id = "data_leak_hygiene",
                title = "Prévention passive de fuite de données OK",
                headerName = "Referrer / Transport",
                category = AuditCategory.DATA_LEAK,
                severity = AuditSeverity.PASS,
                summary = "Chiffrement en transit, Referrer-Policy et nosniff sont en place.",
                details = "Aucune donnée utilisateur n'est lue ni extraite. Pour évaluer un risque de violation de données, effectuez un audit interne (base de données, logs, accès et conformité PCI-DSS/RGPD).",
                detectedValue = "HTTPS + Referrer-Policy + nosniff",
                recommendation = "Chiffrez les données au repos, masquez les secrets dans les logs et utilisez la tokenisation pour les paiements.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            val missing = buildList {
                if (!isHttps) add("HTTPS absent")
                if (!hasSafeReferrer) add("Referrer-Policy absente/permissive")
                if (!hasNoSniff) add("nosniff absent")
            }.joinToString(" · ")
            AuditFinding(
                id = "data_leak_hygiene",
                title = "Hygiène de protection des données à renforcer",
                headerName = "Referrer / Transport",
                category = AuditCategory.DATA_LEAK,
                severity = if (!isHttps) AuditSeverity.CRITICAL else AuditSeverity.LOW,
                summary = missing,
                details = "Contrôle passif des en-têtes uniquement (aucune donnée utilisateur n'est interrogée). Une évaluation complète de fuite de données requiert un audit interne autorisé.",
                detectedValue = missing,
                recommendation = "Activez HTTPS, Referrer-Policy stricte et nosniff ; ne stockez jamais de données bancaires brutes (utilisez un prestataire PCI-DSS).",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateServerExecutionHygiene(headers: okhttp3.Headers): AuditFinding {
        val techHeaders = listOf("Server", "X-Powered-By", "X-AspNet-Version", "X-Runtime", "X-Generator")
            .mapNotNull { name ->
                val v = headers[name]
                if (!v.isNullOrBlank() && (name != "Server" || Regex("\\d+\\.\\d+").containsMatchIn(v))) {
                    "$name: $v"
                } else null
            }

        val rec = "server_tokens off; / masquer X-Powered-By, X-Generator, X-Runtime"
        val nginx = "server_tokens off;\nproxy_hide_header X-Powered-By;\nproxy_hide_header X-Generator;"
        val apache = "ServerTokens Prod\nServerSignature Off\nHeader unset X-Powered-By"

        return AuditFinding(
            id = "server_rce_hygiene",
            title = if (techHeaders.isEmpty()) {
                "Surface serveur discrète (audit interne requis)"
            } else {
                "Pile serveur exposée (audit interne requis)"
            },
            headerName = "Server / RCE (Passif)",
            category = AuditCategory.SERVER_RCE,
            severity = if (techHeaders.isEmpty()) AuditSeverity.PASS else AuditSeverity.LOW,
            summary = if (techHeaders.isEmpty()) {
                "Aucune version logicielle exposée. L'exécution de code serveur / RCE ne peut pas être testée passivement par URL."
            } else {
                "Indices techniques exposés (${techHeaders.size}). L'exécution de code / RCE nécessite un audit interne."
            },
            details = "Par sécurité et légalité, 213 WebGuard n'exécute aucune sonde d'exécution de code côté serveur ni à distance (RCE). Vérifiez les correctifs OS, les dépendances (CI/CD), la désérialisation et la validation des entrées dans votre propre code.",
            detectedValue = if (techHeaders.isEmpty()) "En-têtes discrets" else techHeaders.joinToString(" | "),
            recommendation = "Maintenez vos runtimes et bibliothèques à jour, supprimez les bannières de version et activez l'analyse statique (SAST/SCA) en interne.",
            headerSnippet = rec,
            nginxSnippet = nginx,
            apacheSnippet = apache,
            pointsDelta = 0
        )
    }

    private fun evaluateSupplyChainHygiene(headers: okhttp3.Headers): AuditFinding {
        val cmsOrStackHeaders = listOf("X-Generator", "X-Powered-By", "X-Drupal-Cache", "X-AspNet-Version")
            .mapNotNull { name ->
                headers[name]?.takeIf { it.isNotBlank() }?.let { "$name: $it" }
            }
        val rec = "server_tokens off; / masquer X-Generator et X-Powered-By"
        val nginx = "server_tokens off;\nproxy_hide_header X-Powered-By;\nproxy_hide_header X-Generator;"
        val apache = "Header unset X-Powered-By\nHeader unset X-Generator"

        return AuditFinding(
            id = "owasp25_supply_chain",
            title = if (cmsOrStackHeaders.isEmpty()) {
                "Chaîne logistique : pile non exposée (audit interne*)"
            } else {
                "Chaîne logistique : CMS/pile détectée (${cmsOrStackHeaders.size})"
            },
            headerName = "OWASP 2025 A03",
            category = AuditCategory.SUPPLY_CHAIN,
            severity = if (cmsOrStackHeaders.isEmpty()) AuditSeverity.PASS else AuditSeverity.LOW,
            summary = if (cmsOrStackHeaders.isEmpty()) {
                "Aucun indice de CMS ou plugin exposé dans les en-têtes. Les dépendances se vérifient en interne."
            } else {
                "En-têtes révélant la pile logicielle : ${cmsOrStackHeaders.joinToString(" · ")}."
            },
            details = "OWASP 2025 A03 (Défaillances de la chaîne logistique logicielle) : ce contrôle passif relève uniquement les en-têtes déclarés et ne scanne ni plugins ni dépendances. Auditez vos bibliothèques et extensions (SBOM/SCA) en interne.",
            detectedValue = if (cmsOrStackHeaders.isEmpty()) "Aucun en-tête CMS/générateur" else cmsOrStackHeaders.joinToString(" | "),
            recommendation = "Mettez à jour rapidement CMS, plugins et dépendances tierces, supprimez les composants inutilisés et masquez X-Generator.",
            headerSnippet = rec,
            nginxSnippet = nginx,
            apacheSnippet = apache,
            pointsDelta = 0
        )
    }

    private fun evaluateDesignRateLimitHygiene(headers: okhttp3.Headers): AuditFinding {
        val rateHeaders = listOf("RateLimit-Limit", "X-RateLimit-Limit", "RateLimit-Policy", "Retry-After")
            .mapNotNull { name -> headers[name]?.let { "$name: $it" } }
        val rec = "limit_req_zone \$binary_remote_addr zone=api:10m rate=10r/s;"
        val nginx = "limit_req_zone \$binary_remote_addr zone=web:10m rate=10r/s;\nlimit_req zone=web burst=20 nodelay;"
        val apache = "# Utiliser mod_evasive ou mod_ratelimit sur les routes sensibles"

        return AuditFinding(
            id = "owasp25_insecure_design",
            title = if (rateHeaders.isNotEmpty()) {
                "Conception : signaux de limitation de débit"
            } else {
                "Conception sécurisée : revue d'architecture requise"
            },
            headerName = "OWASP 2025 A06",
            category = AuditCategory.DESIGN,
            severity = AuditSeverity.PASS,
            summary = if (rateHeaders.isNotEmpty()) {
                "En-têtes de limitation de débit observés (${rateHeaders.first()})."
            } else {
                "La conception métier (quotas, anti-abus) ne s'évalue pas passivement par URL."
            },
            details = "OWASP 2025 A06 (Conception non sécurisée) : les failles de logique métier et d'architecture nécessitent une modélisation des menaces et une revue de code interne.",
            detectedValue = if (rateHeaders.isEmpty()) "Aucun en-tête RateLimit visible (normal sur page publique)" else rateHeaders.joinToString(" · "),
            recommendation = "Limitez les tentatives sur formulaires/APIs (rate limiting), validez les règles métier côté serveur et appliquez la modélisation des menaces.",
            headerSnippet = rec,
            nginxSnippet = nginx,
            apacheSnippet = apache,
            pointsDelta = 0
        )
    }

    private fun evaluateIntegrityPosture(csp: String?): AuditFinding {
        val lower = csp?.lowercase(Locale.ROOT).orEmpty()
        val restrictsObjects = lower.contains("object-src 'none'")
        val hasScriptPolicy = lower.contains("script-src") || lower.contains("default-src")
        val wildcardScript = Regex("script-src[^;]*\\*").containsMatchIn(lower)
        val hasSriDirective = lower.contains("require-sri-for")

        val rec = "Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'\n<script src=\"...\" integrity=\"sha384-...\" crossorigin=\"anonymous\"></script>"
        val nginx = "add_header Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'\" always;"
        val apache = "Header always set Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'\""

        return if (hasScriptPolicy && restrictsObjects && !wildcardScript) {
            AuditFinding(
                id = "owasp25_integrity",
                title = "Intégrité : restrictions de scripts actives",
                headerName = "OWASP 2025 A08",
                category = AuditCategory.INTEGRITY,
                severity = AuditSeverity.PASS,
                summary = if (hasSriDirective) {
                    "CSP restrictive avec vérification d'intégrité déclarée."
                } else {
                    "CSP limite l'origine des scripts et bloque object-src."
                },
                details = "OWASP 2025 A08 (Défaillances d'intégrité des logiciels et données) : vérifiez aussi en interne que chaque script CDN externe utilise l'attribut HTML integrity (SRI) et que vos pipelines CI/CD signent vos artefacts.",
                detectedValue = "object-src 'none' & script/default-src définis",
                recommendation = "Ajoutez des haches Subresource Integrity (SRI) sur tous les scripts/CSS externes et signez vos mises à jour logicielles.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        } else {
            AuditFinding(
                id = "owasp25_integrity",
                title = "Intégrité logicielle et scripts tiers à encadrer",
                headerName = "OWASP 2025 A08",
                category = AuditCategory.INTEGRITY,
                severity = AuditSeverity.MEDIUM,
                summary = "CSP sans verrouillage complet des scripts ou object-src 'none'.",
                details = "OWASP 2025 A08 : sans contrôle strict des sources de scripts ni haches SRI, une ressource tierce compromise peut modifier le comportement de la page.",
                detectedValue = if (csp.isNullOrBlank()) "CSP absente" else "CSP sans object-src 'none' ou script-src restrictif",
                recommendation = "Définissez object-src 'none' et base-uri 'self' dans votre CSP, et ajoutez integrity=\"sha384-...\" sur vos scripts externes.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    private fun evaluateLoggingTelemetry(headers: okhttp3.Headers, csp: String?): AuditFinding {
        val reporting = headers["Reporting-Endpoints"] ?: headers["Report-To"]
        val nel = headers["NEL"]
        val hasCspReport = csp?.lowercase(Locale.ROOT)?.let {
            it.contains("report-to") || it.contains("report-uri")
        } == true
        val detected = listOfNotNull(
            reporting?.let { "Reporting-Endpoints/Report-To" },
            nel?.let { "NEL" },
            if (hasCspReport) "CSP report" else null
        )
        val rec = "Reporting-Endpoints: default=\"https://exemple.com/csp-reports\""
        val nginx = "add_header Reporting-Endpoints 'default=\"https://exemple.com/csp-reports\"' always;"
        val apache = "Header always set Reporting-Endpoints \"default=\\\"https://exemple.com/csp-reports\\\"\""

        return AuditFinding(
            id = "owasp25_logging",
            title = if (detected.isNotEmpty()) {
                "Télémétrie de sécurité navigateur active"
            } else {
                "Journalisation & alertes (audit interne*)"
            },
            headerName = "OWASP 2025 A09",
            category = AuditCategory.LOGGING,
            severity = AuditSeverity.PASS,
            summary = if (detected.isNotEmpty()) {
                "En-têtes de signalement détectés : ${detected.joinToString(", ")}."
            } else {
                "Aucun en-tête de rapport navigateur (CSP report / NEL) ; la journalisation serveur reste interne."
            },
            details = "OWASP 2025 A09 (Carence de journalisation et d'alerte) : les journaux d'authentification, d'accès et les alertes SIEM sont internes au serveur et ne sont pas visibles publiquement.",
            detectedValue = if (detected.isEmpty()) "Journalisation côté serveur non observable passivement" else detected.joinToString(" · "),
            recommendation = "Centralisez les journaux d'authentification et erreurs critiques, alertez sur les anomalies et ne journalisez jamais de secrets.",
            headerSnippet = rec,
            nginxSnippet = nginx,
            apacheSnippet = apache,
            pointsDelta = 0
        )
    }

    private fun evaluateExceptionalConditions(statusCode: Int, headers: okhttp3.Headers): AuditFinding {
        val debugHeaders = listOf("X-Debug-Token", "X-Debug-Token-Link", "X-Debug", "X-Error-Detail")
            .mapNotNull { name -> headers[name]?.let { "$name: $it" } }
        val isServerError = statusCode >= 500
        val rec = "proxy_intercept_errors on; / error_page 500 502 503 504 /50x.html;"
        val nginx = "proxy_intercept_errors on;\nerror_page 500 502 503 504 /50x.html;"
        val apache = "ErrorDocument 500 /500.html\nServerSignature Off"

        return when {
            debugHeaders.isNotEmpty() -> AuditFinding(
                id = "owasp25_exceptions",
                title = "En-têtes de débogage exposés en production",
                headerName = "OWASP 2025 A10",
                category = AuditCategory.EXCEPTIONS,
                severity = AuditSeverity.HIGH,
                summary = "Des en-têtes internes de diagnostic ont été renvoyés (${debugHeaders.joinToString(", ")}).",
                details = "OWASP 2025 A10 (Mauvaise gestion des conditions exceptionnelles) : exposer des jetons de debug ou traces d'erreur révèle la structure interne de l'application.",
                detectedValue = debugHeaders.joinToString(" | "),
                recommendation = "Désactivez le mode debug en production et affichez uniquement des pages d'erreur génériques (fail-closed).",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -8
            )
            isServerError -> AuditFinding(
                id = "owasp25_exceptions",
                title = "Erreur serveur HTTP $statusCode détectée",
                headerName = "OWASP 2025 A10",
                category = AuditCategory.EXCEPTIONS,
                severity = AuditSeverity.MEDIUM,
                summary = "L'URL a répondu avec un code d'erreur serveur ($statusCode) lors du chargement normal.",
                details = "OWASP 2025 A10 : vérifiez que le serveur gère les erreurs proprement sans fuiter de pile d'exécution (stack trace) et échoue de manière sécurisée (fail-closed).",
                detectedValue = "HTTP $statusCode",
                recommendation = "Configurez des pages d'erreur génériques, interceptez toutes les exceptions et surveillez les erreurs 5xx dans vos logs.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = -4
            )
            else -> AuditFinding(
                id = "owasp25_exceptions",
                title = "Gestion nominale des erreurs (HTTP $statusCode)",
                headerName = "OWASP 2025 A10",
                category = AuditCategory.EXCEPTIONS,
                severity = AuditSeverity.PASS,
                summary = "Aucun en-tête de débogage ni erreur 5xx sur la réponse nominale.",
                details = "OWASP 2025 A10 : l'audit passif n'envoie pas de données malformées. Vérifiez en interne que chaque exception échoue de façon sûre (fail-closed) sans divulguer de traces techniques.",
                detectedValue = "HTTP $statusCode · Aucun en-tête debug",
                recommendation = "Utilisez des gestionnaires globaux d'exceptions et masquez les traces techniques en production.",
                headerSnippet = rec,
                nginxSnippet = nginx,
                apacheSnippet = apache,
                pointsDelta = 0
            )
        }
    }

    fun resolveEffectiveSector(host: String, requested: AuditSectorProfile): AuditSectorProfile {
        if (requested != AuditSectorProfile.AUTO) return requested
        val h = host.lowercase(Locale.ROOT)
        val isGovDomain = Regex("(^|\\.)(gov|gouv|gob|gv|go|govt|mil|fed)(\\.[a-z]{2,4})?$").containsMatchIn(h) ||
            h.endsWith(".europa.eu") ||
            h.endsWith(".un.org") ||
            h.endsWith(".admin.ch") ||
            h.endsWith(".gc.ca") ||
            h.endsWith(".overheid.nl") ||
            h.contains("service-public") ||
            h.contains("gouvernement") ||
            h.contains("government")
        if (isGovDomain) return AuditSectorProfile.GOVERNMENT

        val isBankDomain = h.endsWith(".bank") ||
            h.endsWith(".insurance") ||
            listOf(
                "bank", "banque", "banco", "banca", "banorte", "barclays", "hsbc",
                "bnp", "jpmorgan", "citibank", "ubs", "credit", "bourse", "treasury",
                "worldbank", "ecb.europa", "imf.org", "baridimob", "satim", "cnep",
                "bna.dz", "bea.dz", "bdl.dz", "badr", "poste.dz"
            ).any { it in h }
        if (isBankDomain) return AuditSectorProfile.BANKING

        return AuditSectorProfile.STANDARD
    }

    private fun evaluateBankingCompliance(
        isHttps: Boolean,
        tls: TlsDetails,
        headers: okhttp3.Headers
    ): List<AuditFinding> {
        val findings = mutableListOf<AuditFinding>()
        val cipher = tls.cipherSuite.orEmpty().uppercase(Locale.ROOT)
        val strongAead = (tls.protocol == "TLSv1.3" || tls.protocol == "TLSv1.2") &&
            ("GCM" in cipher || "CHACHA20" in cipher) &&
            (tls.protocol == "TLSv1.3" || "ECDHE" in cipher)

        findings += AuditFinding(
            id = "bank_pci_tls_cipher",
            title = if (isHttps && strongAead) {
                "[Banque] Cryptographie TLS conforme PCI-DSS v4.0"
            } else {
                "[Banque] Suite TLS/AEAD à durcir (PCI-DSS / DORA)"
            },
            headerName = "PCI-DSS / TLS AEAD",
            category = AuditCategory.TRANSPORT,
            severity = when {
                !isHttps -> AuditSeverity.CRITICAL
                strongAead -> AuditSeverity.PASS
                else -> AuditSeverity.HIGH
            },
            summary = if (isHttps && strongAead) {
                "Confidentialité persistante (Forward Secrecy) et chiffrement AEAD vérifiés (${tls.protocol})."
            } else {
                "Les services bancaires exigent TLS 1.2/1.3 avec ECDHE + AES-GCM ou CHACHA20."
            },
            details = "Pour la protection des comptes bancaires et transactions mondiales (PCI-DSS v4.0 / DORA), seules les suites cryptographiques modernes à confidentialité persistante (ECDHE) et authentifiées (AEAD) doivent être acceptées.",
            detectedValue = "${tls.protocol ?: "HTTP"} · ${tls.cipherSuite ?: "aucune suite"}",
            recommendation = "Désactivez les suites CBC et RSA statique ; imposez TLS 1.3 et ECDHE-AES-GCM / CHACHA20.",
            headerSnippet = "TLSv1.3 + ECDHE-ECDSA-AES256-GCM-SHA384",
            nginxSnippet = "ssl_protocols TLSv1.2 TLSv1.3;\nssl_ciphers ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256:ECDHE-ECDSA-CHACHA20-POLY1305;\nssl_prefer_server_ciphers on;",
            apacheSnippet = "SSLProtocol -all +TLSv1.2 +TLSv1.3\nSSLCipherSuite ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256",
            pointsDelta = if (!isHttps || !strongAead) -6 else 0
        )

        val hsts = headers["Strict-Transport-Security"].orEmpty()
        val hstsMaxAge = Regex("max-age\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(hsts)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val hasPreload = hsts.contains("preload", ignoreCase = true) &&
            hsts.contains("includeSubDomains", ignoreCase = true) &&
            hstsMaxAge >= 31_536_000L

        findings += AuditFinding(
            id = "bank_hsts_preload",
            title = if (isHttps && hasPreload) {
                "[Banque] HSTS Preload actif contre le SSL-stripping"
            } else {
                "[Banque] HSTS Preload recommandé pour domaine bancaire"
            },
            headerName = "HSTS Preload",
            category = AuditCategory.HEADERS,
            severity = if (isHttps && hasPreload) AuditSeverity.PASS else AuditSeverity.MEDIUM,
            summary = if (isHttps && hasPreload) {
                "max-age >= 1 an avec includeSubDomains et preload configurés."
            } else {
                "Un portail financier doit inclure includeSubDomains et preload dans HSTS."
            },
            details = "L'inscription HSTS Preload protège même la toute première connexion client contre les attaques d'interception réseau (Wi-Fi publics, proxies malveillants).",
            detectedValue = hsts.ifBlank { "HSTS absent" },
            recommendation = "Définissez max-age=31536000; includeSubDomains; preload et vérifiez l'éligibilité sur hstspreload.org.",
            headerSnippet = "Strict-Transport-Security: max-age=63072000; includeSubDomains; preload",
            nginxSnippet = "add_header Strict-Transport-Security \"max-age=63072000; includeSubDomains; preload\" always;",
            apacheSnippet = "Header always set Strict-Transport-Security \"max-age=63072000; includeSubDomains; preload\"",
            pointsDelta = if (!isHttps || !hasPreload) -3 else 0
        )

        val cache = headers["Cache-Control"].orEmpty().lowercase(Locale.ROOT)
        val hasNoStore = "no-store" in cache || "private" in cache
        findings += AuditFinding(
            id = "bank_session_cache",
            title = if (hasNoStore) {
                "[Banque] Mise en cache de session bloquée"
            } else {
                "[Banque] Cache-Control no-store recommandé"
            },
            headerName = "Cache-Control",
            category = AuditCategory.DATA_LEAK,
            severity = if (hasNoStore) AuditSeverity.PASS else AuditSeverity.LOW,
            summary = if (hasNoStore) {
                "Cache-Control empêche la rétention des écrans sensibles."
            } else {
                "Aucun Cache-Control: no-store détecté sur la réponse observée."
            },
            details = "Sur un espace bancaire authentifié, Cache-Control: no-store, no-cache évite qu'un poste partagé ou proxy intermédiaire ne conserve des relevés en cache.",
            detectedValue = headers["Cache-Control"] ?: "Non déclaré",
            recommendation = "Imposez Cache-Control: no-store, no-cache, must-revalidate sur toutes les routes connectées et API financières.",
            headerSnippet = "Cache-Control: no-store, no-cache, must-revalidate, private",
            nginxSnippet = "add_header Cache-Control \"no-store, no-cache, must-revalidate, private\" always;",
            apacheSnippet = "Header always set Cache-Control \"no-store, no-cache, must-revalidate, private\"",
            pointsDelta = 0
        )

        return findings
    }

    private fun evaluateGovernmentCompliance(
        isHttps: Boolean,
        redirectsToHttps: Boolean?,
        hasSecurityTxt: Boolean,
        headers: okhttp3.Headers
    ): List<AuditFinding> {
        val findings = mutableListOf<AuditFinding>()
        val xfo = headers["X-Frame-Options"].orEmpty().uppercase(Locale.ROOT)
        val csp = headers["Content-Security-Policy"].orEmpty().lowercase(Locale.ROOT)
        val antiClickjacking = "DENY" in xfo || "SAMEORIGIN" in xfo || "frame-ancestors" in csp

        findings += AuditFinding(
            id = "gov_sovereign_portal_shield",
            title = if (isHttps && antiClickjacking && redirectsToHttps != false) {
                "[Gouvernement] Portail public protégé (HTTPS & anti-iframe)"
            } else {
                "[Gouvernement] Protection souveraine du portail à renforcer"
            },
            headerName = "ANSSI / .gov Shield",
            category = AuditCategory.CLICKJACKING,
            severity = when {
                !isHttps -> AuditSeverity.CRITICAL
                !antiClickjacking -> AuditSeverity.HIGH
                else -> AuditSeverity.PASS
            },
            summary = if (isHttps && antiClickjacking) {
                "Transport HTTPS et protection contre l'usurpation par iframe actifs."
            } else {
                "Un site administratif ou ministériel doit bloquer l'intégration en iframe et imposer HTTPS."
            },
            details = "Les portails gouvernementaux mondiaux (.gov, .gouv, .gov.dz, ministères) sont ciblés par l'hameçonnage et le clickjacking. L'isolation stricte protège les démarches citoyennes.",
            detectedValue = "HTTPS=$isHttps · Redirection=$redirectsToHttps · XFO=${xfo.ifBlank { "absent" }}",
            recommendation = "Activez X-Frame-Options: DENY (ou CSP frame-ancestors 'none'), HSTS et une redirection 301 stricte vers HTTPS.",
            headerSnippet = "X-Frame-Options: DENY\nContent-Security-Policy: default-src 'self'; frame-ancestors 'none'",
            nginxSnippet = "add_header X-Frame-Options \"DENY\" always;\nadd_header Content-Security-Policy \"default-src 'self'; frame-ancestors 'none'\" always;",
            apacheSnippet = "Header always set X-Frame-Options \"DENY\"\nHeader always set Content-Security-Policy \"default-src 'self'; frame-ancestors 'none'\"",
            pointsDelta = if (!isHttps || !antiClickjacking) -5 else 0
        )

        findings += AuditFinding(
            id = "gov_security_txt_rfc9116",
            title = if (hasSecurityTxt) {
                "[Gouvernement] Canal CERT / security.txt publié (RFC 9116)"
            } else {
                "[Gouvernement] security.txt manquant pour divulgation responsable"
            },
            headerName = "RFC 9116 security.txt",
            category = AuditCategory.DISCLOSURE,
            severity = if (hasSecurityTxt) AuditSeverity.PASS else AuditSeverity.MEDIUM,
            summary = if (hasSecurityTxt) {
                "Le fichier /.well-known/security.txt facilite le signalement au CERT."
            } else {
                "Les services publics doivent publier un point de contact sécurité officiel."
            },
            details = "Conformément aux référentiels internationaux (CISA BOD 20-01, ANSSI, RFC 9116), /.well-known/security.txt permet aux chercheurs et partenaires de signaler rapidement une vulnérabilité.",
            detectedValue = if (hasSecurityTxt) "Présent" else "Absent",
            recommendation = "Publiez /.well-known/security.txt avec Contact:, Expires:, Canonical: et Encryption: (clé PGP du CSIRT).",
            headerSnippet = "Contact: mailto:cert@institution.gov\nExpires: 2027-12-31T23:59:59.000Z",
            nginxSnippet = "location = /.well-known/security.txt {\n  default_type text/plain;\n}",
            apacheSnippet = "# Placer le fichier signé dans .well-known/security.txt",
            pointsDelta = if (!hasSecurityTxt) -3 else 0
        )

        return findings
    }

    private fun calculateScore(findings: List<AuditFinding>, isHttps: Boolean, tls: TlsDetails): Int {
        val raw = 100 + findings.sumOf { it.pointsDelta }
        val bounded = raw.coerceIn(0, 100)
        return when {
            !isHttps -> minOf(bounded, 40)
            tls.daysRemaining != null && tls.daysRemaining < 0 -> minOf(bounded, 35)
            else -> bounded
        }
    }

    private fun scoreToGrade(score: Int): String = when {
        score >= 95 -> "A+"
        score >= 85 -> "A"
        score >= 70 -> "B"
        score >= 55 -> "C"
        score >= 40 -> "D"
        score >= 25 -> "E"
        else -> "F"
    }
}
