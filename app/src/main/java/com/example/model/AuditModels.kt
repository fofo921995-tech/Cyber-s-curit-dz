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
    val cloudId: String = "",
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
    AI_ANALYSIS("Analyse IA des failles"),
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
    TARGETS("Cibles"),
    HISTORY("Historique"),
    GUIDE("Guide"),
    ACCOUNT("Compte")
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

data class UserAccount(
    val id: Long = 0,
    val cloudId: String = "",
    val fullName: String,
    val email: String,
    val phone: String,
    val organization: String,
    val city: String,
    val websiteUrl: String,
    val registeredAtMs: Long
)

sealed interface ProfileLoadState {
    data object Loading : ProfileLoadState
    data object NeedsOnboarding : ProfileLoadState
    data class Ready(val account: UserAccount) : ProfileLoadState
    data class Error(val message: String) : ProfileLoadState
}

sealed interface OwnerAuthState {
    data object NeedsSetup : OwnerAuthState
    data class Locked(val configuredUsername: String) : OwnerAuthState
    data class Unlocked(val username: String) : OwnerAuthState
}

enum class AuditSectorProfile(val labelFr: String, val standardLabel: String) {
    AUTO("Auto", "Détection auto"),
    STANDARD("Web standard", "OWASP 2025"),
    BANKING("Banque", "PCI-DSS / DORA"),
    GOVERNMENT("Gouvernement", "ANSSI / .gov")
}

enum class TargetType(val labelFr: String) {
    WEB_APP("App Web"),
    API("API / REST"),
    SPA("SPA / Front"),
    BANKING("Banque / Finance"),
    GOVERNMENT("Gouvernement / Public")
}

enum class TargetCriticality(val labelFr: String) {
    CRITICAL("Critique"),
    HIGH("Élevée"),
    NORMAL("Normale")
}

enum class ScanSchedule(val labelFr: String) {
    MANUAL("Manuel"),
    WEEKLY("Hebdo"),
    MONTHLY("Mensuel")
}

enum class FindingTriageStatus(val labelFr: String) {
    OPEN("Ouvert"),
    IN_PROGRESS("En cours"),
    FIXED("Corrigé"),
    ACCEPTED("Accepté")
}

data class SecurityTarget(
    val id: Long = 0,
    val cloudId: String = "",
    val name: String,
    val url: String,
    val host: String,
    val type: TargetType,
    val criticality: TargetCriticality,
    val schedule: ScanSchedule,
    val verificationToken: String,
    val isVerified: Boolean,
    val lastScore: Int?,
    val lastGrade: String?,
    val lastCriticalCount: Int,
    val lastScannedAtMs: Long?,
    val createdAtMs: Long
)

