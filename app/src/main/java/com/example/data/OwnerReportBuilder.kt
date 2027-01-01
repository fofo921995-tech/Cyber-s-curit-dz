package com.example.data

import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.FindingTriageStatus
import com.example.model.UserAccount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OwnerExecutiveConclusion(
    val riskVerdictLabel: String,
    val riskSeverity: AuditSeverity,
    val executiveSummary: String,
    val transportConclusion: String,
    val priorityActions: List<String>,
    val complianceOverview: String,
    val finalConclusionParagraph: String
)

object OwnerReportBuilder {

    fun buildConclusion(report: AuditReport): OwnerExecutiveConclusion {
        val criticals = report.findings.filter { it.severity == AuditSeverity.CRITICAL }
        val highs = report.findings.filter { it.severity == AuditSeverity.HIGH }
        val mediums = report.findings.filter { it.severity == AuditSeverity.MEDIUM }
        val lows = report.findings.filter { it.severity == AuditSeverity.LOW }
        val passed = report.findings.filter { it.severity == AuditSeverity.PASS }

        val (verdictLabel, verdictSeverity) = when {
            criticals.isNotEmpty() || !report.tls.isHttps ->
                "Risque Critique — Action immédiate requise" to AuditSeverity.CRITICAL
            highs.isNotEmpty() || report.score < 65 ->
                "Risque Élevé — Corrections prioritaires" to AuditSeverity.HIGH
            mediums.isNotEmpty() || report.score < 85 ->
                "Posture Modérée — Durcissement conseillé" to AuditSeverity.MEDIUM
            lows.isNotEmpty() ->
                "Posture Satisfaisante — Finitions mineures" to AuditSeverity.LOW
            else ->
                "Posture Exemplaire — Conforme" to AuditSeverity.PASS
        }

        val executiveSummary = buildString {
            append("L'audit passif du domaine ${report.host} (${report.finalUrl}) attribue un score de ${report.score}/100 (note ${report.grade}). ")
            append("Sur ${report.findings.size} points de contrôle évalués, ${passed.size} sont conformes, ")
            append("${criticals.size + highs.size} présentent une gravité critique ou élevée, ")
            append("et ${mediums.size + lows.size} nécessitent un ajustement modéré ou mineur.")
        }

        val transportConclusion = buildString {
            if (!report.tls.isHttps || report.tls.protocol == null) {
                append("ALERTE : Le site ne garantit pas une connexion HTTPS valide. Les données échangées (identifiants, formulaires, cookies de session) transitent sans chiffrement fiable.")
            } else {
                append("Le chiffrement HTTPS est actif via ${report.tls.protocol}")
                if (!report.tls.issuer.isNullOrBlank()) {
                    append(" (certificat émis par ${report.tls.issuer}")
                    if (report.tls.daysRemaining != null) {
                        append(", ${report.tls.daysRemaining} jours restants")
                    }
                    append(")")
                }
                append(". ")
                append(
                    when (report.redirectsHttpToHttps) {
                        true -> "La redirection automatique HTTP vers HTTPS est correctement activée."
                        false -> "Attention : le port HTTP (80) ne redirige pas encore systématiquement vers HTTPS."
                        null -> "Le port HTTP (80) semble fermé ou filtré en amont."
                    }
                )
            }
        }

        val priorityActions = report.findings
            .filter { it.severity != AuditSeverity.PASS }
            .sortedBy { it.severity.sortOrder }
            .take(5)
            .map { finding ->
                "[${finding.severity.labelFr}] ${finding.title} (${finding.headerName}) : ${finding.recommendation}"
            }
            .ifEmpty {
                listOf("Maintenir la surveillance périodique et vérifier le renouvellement automatique du certificat TLS.")
            }

        val complianceOverview = buildComplianceLine(report)

        val finalConclusion = buildString {
            append("En conclusion, pour le propriétaire et l'équipe technique de ${report.host} : ")
            when {
                criticals.isNotEmpty() || highs.isNotEmpty() -> {
                    append("il est fortement recommandé d'appliquer en priorité les correctifs de niveau Critique et Élevé ci-dessus (notamment le chiffrement HTTPS/TLS, HSTS, la politique CSP et la protection des cookies). ")
                    append("Ces mesures défensives réduisent immédiatement l'exposition face aux interceptions réseau, au détournement de session, au clickjacking et aux injections XSS côté navigateur.")
                }
                mediums.isNotEmpty() -> {
                    append("les fondations de sécurité sont globalement présentes, mais le déploiement des en-têtes défensifs manquants permettra d'atteindre un niveau de protection optimal (note A/A+) et d'améliorer la conformité OWASP et PCI-DSS.")
                }
                else -> {
                    append("le site présente une excellente hygiène défensive sur ses en-têtes HTTP et sa couche TLS. Pour une couverture complète des risques applicatifs internes (logique métier, droits d'accès, SQLi/RCE et dépendances), complétez ce suivi passif par une revue de code et des tests internes autorisés.")
                }
            }
        }

        return OwnerExecutiveConclusion(
            riskVerdictLabel = verdictLabel,
            riskSeverity = verdictSeverity,
            executiveSummary = executiveSummary,
            transportConclusion = transportConclusion,
            priorityActions = priorityActions,
            complianceOverview = complianceOverview,
            finalConclusionParagraph = finalConclusion
        )
    }

    fun buildOwnerEmailSubject(report: AuditReport): String {
        return "[213 WebGuard] Rapport d'audit & conclusion — ${report.host} (${report.score}/100 · Note ${report.grade})"
    }

    fun buildDetailedOwnerReportText(
        report: AuditReport,
        triageMap: Map<String, FindingTriageStatus> = emptyMap(),
        auditorUser: UserAccount? = null,
        ownerUsername: String? = null
    ): String {
        val dateStr = SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE)
            .format(Date(report.timestampMs))
        val conclusion = buildConclusion(report)
        val issues = report.findings.filter { it.severity != AuditSeverity.PASS }
        val conformed = report.findings.filter { it.severity == AuditSeverity.PASS }

        return buildString {
            appendLine("====================================================")
            appendLine("RAPPORT D'AUDIT DE SÉCURITÉ WEB — 213 WEBGUARD")
            appendLine("Document destiné au propriétaire du site")
            appendLine("====================================================")
            appendLine()
            appendLine("1. INFORMATIONS GÉNÉRALES")
            appendLine("- Domaine analysé      : ${report.host}")
            appendLine("- URL finale           : ${report.finalUrl}")
            appendLine("- Date de l'audit      : $dateStr")
            appendLine("- Code HTTP / Latence  : HTTP ${report.httpStatusCode} (${report.responseTimeMs} ms)")
            appendLine("- Score global         : ${report.score}/100 (Note ${report.grade})")
            appendLine("- Verdict              : ${conclusion.riskVerdictLabel}")
            appendLine("- security.txt         : ${if (report.hasSecurityTxt) "Publié (/.well-known/security.txt)" else "Absent"}")
            if (auditorUser != null) {
                appendLine("- Auditeur             : ${auditorUser.fullName} (${auditorUser.email})")
            } else if (!ownerUsername.isNullOrBlank()) {
                appendLine("- Auditeur             : Administrateur $ownerUsername")
            }
            appendLine()
            appendLine("2. SYNTHÈSE EXÉCUTIVE")
            appendLine(conclusion.executiveSummary)
            appendLine()
            appendLine("3. TRANSPORT HTTPS & CERTIFICAT TLS")
            appendLine(conclusion.transportConclusion)
            if (report.tls.cipherSuite != null) {
                appendLine("- Suite cryptographique : ${report.tls.cipherSuite}")
            }
            appendLine()
            appendLine("4. CONFORMITÉ MULTI-RÉFÉRENTIELS")
            appendLine(conclusion.complianceOverview)
            appendLine()
            appendLine("5. ANOMALIES & POINTS À CORRIGER (${issues.size})")
            if (issues.isEmpty()) {
                appendLine("Aucune anomalie passive majeure détectée lors de cette analyse.")
            } else {
                issues.forEachIndexed { idx, finding ->
                    val status = triageMap[finding.id] ?: FindingTriageStatus.OPEN
                    appendLine("${idx + 1}. [${finding.severity.labelFr.uppercase(Locale.FRANCE)}] ${finding.title}")
                    appendLine("   En-tête / Domaine : ${finding.headerName} (${finding.category.labelFr})")
                    appendLine("   Statut actuel     : ${status.labelFr}")
                    appendLine("   Constat           : ${finding.summary}")
                    if (!finding.detectedValue.isNullOrBlank()) {
                        appendLine("   Valeur observée   : ${finding.detectedValue}")
                    }
                    appendLine("   Impact            : ${finding.details}")
                    appendLine("   Correctif         : ${finding.recommendation}")
                    appendLine("   Exemple en-tête   : ${finding.headerSnippet}")
                    appendLine()
                }
            }
            appendLine("6. CONTRÔLES CONFORMES (${conformed.size})")
            if (conformed.isEmpty()) {
                appendLine("Aucun contrôle conforme validé.")
            } else {
                conformed.forEach { f ->
                    appendLine("- [OK] ${f.title} (${f.headerName})")
                }
            }
            appendLine()
            appendLine("7. PLAN D'ACTION PRIORITAIRE")
            conclusion.priorityActions.forEachIndexed { idx, action ->
                appendLine("${idx + 1}. $action")
            }
            appendLine()
            appendLine("8. CONCLUSION POUR LE PROPRIÉTAIRE DU SITE")
            appendLine(conclusion.finalConclusionParagraph)
            appendLine()
            appendLine("----------------------------------------------------")
            appendLine("Périmètre : Audit défensif 100 % passif et non intrusif (analyse des en-têtes HTTP, redirections, cookies et certificat TLS publics). Aucune tentative d'intrusion ou d'exploitation n'a été effectuée.")
        }
    }

    private fun buildComplianceLine(report: AuditReport): String {
        fun passCount(ids: List<String>): Int = ids.count { id ->
            report.findings.firstOrNull { it.id == id }?.severity == AuditSeverity.PASS
        }

        val pciIds = listOf("https_transport", "tls_version", "cert_expiry", "hsts", "csp", "cookies", "xss_posture")
        val owaspIds = listOf("hsts", "csp", "frame_protection", "x_content_type", "cors", "https_transport", "cookies")
        val isoIds = listOf("https_transport", "tls_version", "http_redirect", "hsts", "x_content_type", "frame_protection", "server_disclosure")
        val rgpdIds = listOf("https_transport", "hsts", "cookies", "referrer_policy", "data_leak_hygiene", "cors")

        val pci = passCount(pciIds)
        val owasp = passCount(owaspIds)
        val iso = passCount(isoIds)
        val rgpd = passCount(rgpdIds)

        return buildString {
            appendLine("- PCI-DSS v4.0 : $pci/${pciIds.size} contrôles validés (${(pci * 100) / pciIds.size}%)")
            appendLine("- OWASP Top 10 (2025) : $owasp/${owaspIds.size} contrôles validés (${(owasp * 100) / owaspIds.size}%)")
            appendLine("- ISO / IEC 27001 : $iso/${isoIds.size} contrôles validés (${(iso * 100) / isoIds.size}%)")
            append("- RGPD (Transit & Vie privée) : $rgpd/${rgpdIds.size} contrôles validés (${(rgpd * 100) / rgpdIds.size}%)")
        }
    }
}
