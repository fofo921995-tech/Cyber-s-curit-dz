package com.example.ai

import android.util.Log
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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

private const val TAG = "AiRemediationRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
            - Fournis exclusivement des solutions défensives, des correctifs de configuration (en-têtes HTTP, TLS, cookies, CSP, CORS, Nginx, Apache, Node.js, PHP) et des vérifications passives (curl -I).
            - Ne fournis jamais de payloads d'attaque, d'exploits ni d'instructions offensives.
            - Base tes correctifs exactement sur les constatations de l'audit fourni.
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

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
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
}
