package com.example.model

enum class AuditSeverity(val labelFr: String, val sortOrder: Int) {
    CRITICAL("Critique", 0),
    HIGH("Élevée", 1),
    MEDIUM("Moyenne", 2),
    LOW("Faible", 3),
    PASS("Conforme", 4)
}

enum class AuditCategory(val labelFr: String) {
    TRANSPORT("TLS & HTTPS"),
    HEADERS("En-têtes HTTP"),
    CLICKJACKING("Clickjacking"),
    XSS("Protection XSS"),
    CSRF("Protection CSRF"),
    MIXED_CONTENT("Contenu mixte"),
    AUTH_SESSION("Auth & Privilèges"),
    SERVER_RCE("Code serveur / RCE"),
    DATA_LEAK("Données utilisateur"),
    SUPPLY_CHAIN("Chaîne logistique"),
    DESIGN("Conception"),
    INTEGRITY("Intégrité"),
    LOGGING("Journalisation"),
    EXCEPTIONS("Conditions exceptionnelles"),
    COOKIES("Cookies"),
    DISCLOSURE("Exposition")
}

data class AuditFinding(
    val id: String,
    val title: String,
    val headerName: String,
    val category: AuditCategory,
    val severity: AuditSeverity,
    val summary: String,
    val details: String,
    val detectedValue: String?,
    val recommendation: String,
    val headerSnippet: String,
    val nginxSnippet: String,
    val apacheSnippet: String,
    val pointsDelta: Int
)

data class TlsDetails(
    val isHttps: Boolean,
    val protocol: String?,
    val cipherSuite: String?,
    val issuer: String?,
    val subject: String?,
    val validFromMs: Long?,
    val validUntilMs: Long?,
    val daysRemaining: Long?,
    val sanCount: Int
)

data class ResponseHeaderEntry(
    val name: String,
    val value: String
)

data class AuditReport(
    val id: Long = 0,
    val targetUrl: String,
    val finalUrl: String,
    val host: String,
    val timestampMs: Long,
    val responseTimeMs: Long,
    val httpStatusCode: Int,
    val score: Int,
    val grade: String,
    val redirectsHttpToHttps: Boolean?,
    val hasSecurityTxt: Boolean,
    val tls: TlsDetails,
    val findings: List<AuditFinding>,
    val rawHeaders: List<ResponseHeaderEntry>
) {
    val passedCount: Int get() = findings.count { it.severity == AuditSeverity.PASS }
    val warningCount: Int get() = findings.count {
        it.severity == AuditSeverity.MEDIUM || it.severity == AuditSeverity.LOW
    }
    val criticalCount: Int get() = findings.count {
        it.severity == AuditSeverity.CRITICAL || it.severity == AuditSeverity.HIGH
    }
}

enum class AuditStep(val labelFr: String) {
    VALIDATING("Validation sécurisée de l'URL"),
    CHECKING_REDIRECT("Vérification de la redirection HTTPS"),
    TLS_HANDSHAKE("Inspection du certificat TLS"),
    HEADERS_ANALYSIS("Analyse des en-têtes défensifs HTTP"),
    COOKIES_SECURITY_TXT("Contrôle des cookies et security.txt"),
    SCORING("Calcul du score et des recommandations")
}

data class GuideTopic(
    val id: String,
    val title: String,
    val headerName: String,
    val priorityLabel: String,
    val shortDescription: String,
    val whyItMatters: String,
    val recommendedValue: String,
    val nginxConfig: String,
    val apacheConfig: String
)

enum class AppTab(val labelFr: String) {
    SCANNER("Scanner"),
    HISTORY("Historique"),
    GUIDE("Guide")
}

enum class FindingFilter(val labelFr: String) {
    ALL("Tout"),
    ISSUES("À corriger"),
    PASSED("Conformes")
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Scanning(val url: String, val currentStep: AuditStep, val stepIndex: Int) : ScanUiState
    data class Error(val message: String) : ScanUiState
}

enum class GuideSubTab(val labelFr: String) {
    HEADERS("En-têtes"),
    CHECKLIST("Checklist"),
    GENERATOR("Générateur")
}

enum class ChecklistCategory(val labelFr: String) {
    ALL("Tout"),
    OWASP("OWASP Top 10"),
    PCI_DSS("Paiements / PCI-DSS"),
    INFRA("Serveur & TLS")
}

data class ChecklistItem(
    val id: String,
    val code: String,
    val title: String,
    val description: String,
    val recommendation: String,
    val category: ChecklistCategory
)

data class HardeningOptions(
    val enableHsts: Boolean = true,
    val enableHstsPreload: Boolean = false,
    val enableCsp: Boolean = true,
    val enableXfoDeny: Boolean = true,
    val enableNosniff: Boolean = true,
    val enableReferrerStrict: Boolean = true,
    val enablePermissionsPolicy: Boolean = true,
    val enableCoopCorp: Boolean = true,
    val hideServerTokens: Boolean = true
)

