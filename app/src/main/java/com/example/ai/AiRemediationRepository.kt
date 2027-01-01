package com.example.ai

import android.util.Log
import com.example.data.PassiveHtmlSignals
import com.example.model.AuditCategory
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSectorProfile
import com.example.model.AuditSeverity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiRemediationRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val SCAN_AI_PRIMARY_TIMEOUT_MS = 18_000L
private const val SCAN_AI_FALLBACK_TIMEOUT_MS = 22_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface AiStreamEvent {
    data object Loading : AiStreamEvent
    data class Streaming(val text: String) : AiStreamEvent
    data class Success(val text: String) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}

enum class TechStackChoice(val labelFr: String) {
    AUTO("Multi-serveurs (Nginx / Apache)"),
    NGINX("Nginx"),
    APACHE("Apache (.htaccess)"),
    NODE_EXPRESS("Node.js / Express"),
    PHP("PHP"),
    CLOUDFLARE("Cloudflare / Reverse Proxy")
}

class AiRemediationRepository {

    private val sharedSystemInstruction = content {
        text(
            """
            Tu es un ingénieur senior en cybersécurité défensive (AppSec & DevSecOps) assistant 213 WebGuard.
            Règles strictes :
            - Réponds toujours en français clair, structuré et directement actionnable pour le propriétaire ou développeur d'un site web.
            - Fournis exclusivement des analyses passives, des corrélations défensives et des correctifs de configuration (en-têtes HTTP, TLS, cookies, CSP, CORS, Nginx, Apache, Node.js, PHP) ainsi que des vérifications passives (curl -I).
            - Ne fournis jamais de payloads d'attaque, d'exploits ni d'instructions offensives.
            - Base tes analyses exactement sur les constatations de l'audit fourni.
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val scanJsonSchema = Schema.obj(
        mapOf(
            "findings" to Schema.array(
                Schema.obj(
                    mapOf(
                        "title" to Schema.string("Titre court de la faille détectée en français"),
                        "headerName" to Schema.string("En-tête, composant ou référence OWASP 2025 concernée"),
                        "category" to Schema.enumeration(
                            AuditCategory.entries.map { it.name },
                            "Catégorie de sécurité"
                        ),
                        "severity" to Schema.enumeration(
                            listOf("CRITICAL", "HIGH", "MEDIUM", "LOW"),
                            "Gravité de l'anomalie"
                        ),
                        "summary" to Schema.string("Résumé clair en une phrase"),
                        "details" to Schema.string("Explication technique défensive basée uniquement sur les signaux passifs"),
                        "recommendation" to Schema.string("Action concrète pour corriger la faille"),
                        "headerSnippet" to Schema.string("Exemple court d'en-tête HTTP ou directive sécurisée"),
                        "nginxSnippet" to Schema.string("Extrait de configuration Nginx"),
                        "apacheSnippet" to Schema.string("Extrait de configuration Apache")
                    )
                )
            )
        )
    )

    private fun createStructuredScanModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = scanJsonSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val primaryScanModel by lazy {
        createStructuredScanModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackScanModel by lazy {
        createStructuredScanModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    suspend fun discoverPassiveVulnerabilities(
        report: AuditReport,
        htmlSignals: PassiveHtmlSignals,
        sectorProfile: AuditSectorProfile = AuditSectorProfile.STANDARD
    ): List<AuditFinding> {
        val headersSummary = report.rawHeaders.take(35).joinToString("\n") { entry ->
            "- ${entry.name}: ${entry.value.take(180)}"
        }
        val alreadyFlagged = report.findings
            .filter { it.severity != AuditSeverity.PASS }
            .joinToString("\n") { "- [${it.severity.name}] ${it.id}: ${it.title}" }
        val sectorContext = when (sectorProfile) {
            AuditSectorProfile.BANKING -> "Secteur BANQUE & FINANCE (exigences mondiales PCI-DSS v4.0, DORA, Forward Secrecy, HSTS preload, Cache-Control no-store)"
            AuditSectorProfile.GOVERNMENT -> "Secteur GOUVERNEMENT & SERVICE PUBLIC mondial (exigences ANSSI, CISA BOD 20-01, RFC 9116 security.txt, protection anti-usurpation)"
            else -> "Secteur Web général (OWASP Top 10 2025)"
        }

        val prompt = buildString {
            appendLine("Analyse de manière 100 % passive ces signaux HTTP, TLS et HTML pour identifier jusqu'à 4 failles ou risques supplémentaires non encore couverts ou corrélés :")
            appendLine("- Profil de protection : $sectorContext")
            appendLine("- URL finale : ${report.finalUrl} (HTTP ${report.httpStatusCode})")
            appendLine("- HTTPS : ${report.tls.isHttps}, Protocole : ${report.tls.protocol ?: "aucun"}, Suite : ${report.tls.cipherSuite ?: "inconnue"}")
            appendLine("- Redirection HTTP->HTTPS : ${report.redirectsHttpToHttps}")
            appendLine("- Signaux HTML passifs : Content-Type=${htmlSignals.contentType ?: "inconnu"}, Generator=${htmlSignals.generatorMeta ?: "aucun"}, inlineScripts=${htmlSignals.inlineScriptCount}, externalScriptsSansSRI=${htmlSignals.externalScriptNoSriCount}, liensHttp=${htmlSignals.httpMixedLinkCount}, postFormsSansCsrf=${htmlSignals.formsWithoutCsrfHint}, iframes=${htmlSignals.iframeCount}")
            appendLine()
            appendLine("En-têtes HTTP observés :")
            appendLine(headersSummary.ifBlank { "(aucun en-tête)" })
            appendLine()
            appendLine("Constats déjà relevés par le moteur déterministe :")
            appendLine(alreadyFlagged.ifBlank { "(aucune anomalie déterministe)" })
            appendLine()
            appendLine("Instructions :")
            appendLine("- Retourne uniquement de vrais risques défensifs observables dans ces signaux (ex. CSP permissive unsafe-inline/wildcard, formulaires POST sans indice CSRF, scripts externes sans SRI, exposition CMS/version via generator, iframes sans frame-ancestors, contenu mixte HTML, exposition cache/auth, CORS/cookie, conformité bancaire/gouvernementale).")
            appendLine("- Ne répète pas exactement un constat déjà listé sauf si tu apportes une corrélation précise issue des en-têtes/signaux HTML.")
            appendLine("- Retourne un JSON conforme avec au maximum 4 éléments dans `findings`. Si tout est robuste, retourne une liste vide.")
        }

        return try {
            val responseText = runScanWithFallback { model ->
                model.generateContent(prompt).text.orEmpty()
            }
            parseAiScanFindings(responseText)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AI passive scan enrichment skipped due to error: ${e.message}")
            emptyList()
        }
    }

    private fun parseAiScanFindings(rawJson: String): List<AuditFinding> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("findings") ?: return emptyList()
            val out = mutableListOf<AuditFinding>()
            for (i in 0 until minOf(arr.length(), 4)) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val summary = obj.optString("summary").trim()
                if (title.isBlank() || summary.isBlank()) continue
                val severity = when (obj.optString("severity").uppercase()) {
                    "CRITICAL" -> AuditSeverity.CRITICAL
                    "HIGH" -> AuditSeverity.HIGH
                    "MEDIUM" -> AuditSeverity.MEDIUM
                    else -> AuditSeverity.LOW
                }
                val category = enumValues<AuditCategory>().firstOrNull {
                    it.name.equals(obj.optString("category"), ignoreCase = true)
                } ?: AuditCategory.HEADERS
                val delta = when (severity) {
                    AuditSeverity.CRITICAL -> -6
                    AuditSeverity.HIGH -> -4
                    AuditSeverity.MEDIUM -> -2
                    else -> -1
                }
                out.add(
                    AuditFinding(
                        id = "ai_scan_${i + 1}",
                        title = "[IA] $title",
                        headerName = obj.optString("headerName").ifBlank { "Analyse IA" },
                        category = category,
                        severity = severity,
                        summary = summary,
                        details = obj.optString("details").ifBlank { summary },
                        detectedValue = "Détecté par corrélation IA Firebase",
                        recommendation = obj.optString("recommendation").ifBlank {
                            "Appliquez le durcissement recommandé ci-dessous."
                        },
                        headerSnippet = obj.optString("headerSnippet").ifBlank { "# Voir configuration" },
                        nginxSnippet = obj.optString("nginxSnippet").ifBlank { "# Voir correctif IA" },
                        apacheSnippet = obj.optString("apacheSnippet").ifBlank { "# Voir correctif IA" },
                        pointsDelta = delta
                    )
                )
            }
            out
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse AI scan JSON", e)
            emptyList()
        }
    }

    fun streamFindingFix(
        report: AuditReport,
        finding: AuditFinding,
        stack: TechStackChoice
    ): Flow<AiStreamEvent> {
        val prompt = buildString {
            appendLine("Génère une solution technique précise pour corriger cette faille détectée lors d'un audit passif :")
            appendLine("- Site : ${report.finalUrl} (Hôte : ${report.host}, HTTP ${report.httpStatusCode})")
            appendLine("- Faille : ${finding.title}")
            appendLine("- Gravité : ${finding.severity.labelFr}")
            appendLine("- En-tête / Domaine : ${finding.headerName} (${finding.category.labelFr})")
            appendLine("- Constat : ${finding.summary}")
            appendLine("- Détail : ${finding.details}")
            if (!finding.detectedValue.isNullOrBlank()) {
                appendLine("- Valeur actuellement détectée : ${finding.detectedValue}")
            }
            appendLine("- Environnement ciblé : ${stack.labelFr}")
            appendLine()
            appendLine("Structure attendue :")
            appendLine("1. Pourquoi corriger cette faille (impact métier/sécurité en 2 phrases)")
            appendLine("2. Configuration exacte prête à copier pour ${stack.labelFr}")
            appendLine("3. Points de vigilance pour éviter toute régression sur le site")
            appendLine("4. Commande passive pour vérifier le correctif (ex. curl -I)")
        }
        return streamPrompt(prompt)
    }

    fun streamFullReportRemediation(
        report: AuditReport,
        stack: TechStackChoice
    ): Flow<AiStreamEvent> {
        val issues = report.findings.filter { it.severity != AuditSeverity.PASS }
        val prompt = buildString {
            appendLine("Génère un plan de remédiation complet et priorisé pour le propriétaire du site :")
            appendLine("- Site : ${report.finalUrl}")
            appendLine("- Score actuel : ${report.score}/100 (Note ${report.grade})")
            appendLine("- Protocole TLS : ${report.tls.protocol ?: "HTTP non chiffré"}")
            appendLine("- Environnement ciblé : ${stack.labelFr}")
            appendLine()
            if (issues.isEmpty()) {
                appendLine("Aucune faille majeure n'a été détectée. Propose des optimisations avancées de durcissement défensif (CSP stricte par nonce, HSTS preload, monitoring security.txt, audits récurrents).")
            } else {
                appendLine("Anomalies détectées (${issues.size}) :")
                issues.forEachIndexed { index, f ->
                    appendLine("${index + 1}. [${f.severity.labelFr}] ${f.title} (${f.headerName}) — ${f.summary}")
                    if (!f.detectedValue.isNullOrBlank()) {
                        appendLine("   Valeur actuelle : ${f.detectedValue}")
                    }
                }
                appendLine()
                appendLine("Fournis :")
                appendLine("1. Ordre de priorité des corrections (Phase 1 urgente, Phase 2 durcissement)")
                appendLine("2. Bloc de configuration unifié prêt à déployer pour ${stack.labelFr}")
                appendLine("3. Plan de validation post-déploiement sans coupure de service")
            }
        }
        return streamPrompt(prompt)
    }

    private fun streamPrompt(prompt: String): Flow<AiStreamEvent> = flow {
        emit(AiStreamEvent.Loading)
        try {
            var emittedAnyText = false
            val fullText = runWithFallback { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAnyText = true
                        accumulated.append(delta)
                        emit(AiStreamEvent.Streaming(accumulated.toString()))
                    }
                }
                accumulated.toString()
            }
            if (fullText.isNotBlank() && emittedAnyText) {
                emit(AiStreamEvent.Success(fullText))
            } else {
                emit(AiStreamEvent.Error("Le modèle IA n'a retourné aucune solution."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI remediation generation timed out after fallback", e)
            emit(AiStreamEvent.Error("Délai d'attente dépassé lors de la génération IA. Réessayez."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI remediation failed", e)
            emit(
                AiStreamEvent.Error(
                    e.localizedMessage ?: "Erreur lors de la génération des solutions par l'IA."
                )
            )
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private suspend fun <T> runScanWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(SCAN_AI_PRIMARY_TIMEOUT_MS) { block(primaryScanModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary scan AI timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary scan AI hit transient error; falling back", e)
        }
        return withTimeout(SCAN_AI_FALLBACK_TIMEOUT_MS) { block(fallbackScanModel) }
    }
}
