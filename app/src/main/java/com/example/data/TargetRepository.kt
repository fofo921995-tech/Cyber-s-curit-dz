package com.example.data

import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.FindingTriageStatus
import com.example.model.ScanSchedule
import com.example.model.SecurityTarget
import com.example.model.TargetCriticality
import com.example.model.TargetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

class TargetRepository(
    private val targetDao: TargetDao,
    private val triageDao: FindingTriageDao
) {
    val allTargets: Flow<List<SecurityTarget>> = targetDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    fun observeTriageForHost(host: String): Flow<Map<String, FindingTriageStatus>> {
        return triageDao.observeByHost(host.lowercase()).map { entries ->
            entries.associate { it.findingId to it.toStatus() }
        }
    }

    suspend fun addTarget(
        name: String,
        rawUrl: String,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ): Result<SecurityTarget> {
        val validation = UrlValidator.validate(rawUrl)
        if (validation is UrlValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.errorMessageFr))
        }
        val valid = validation as UrlValidationResult.Valid
        val host = valid.httpsUrl.host.lowercase()
        val existing = targetDao.findByHost(host)
        if (existing != null) {
            return Result.failure(IllegalStateException("Une cible existe déjà pour le domaine $host."))
        }

        val cleanName = name.trim().ifBlank { host }
        val token = generateVerificationToken()
        val entity = SecurityTargetEntity(
            name = cleanName,
            url = valid.httpsUrl.toString(),
            host = host,
            type = type.name,
            criticality = criticality.name,
            schedule = schedule.name,
            verificationToken = token,
            isVerified = false,
            lastScore = null,
            lastGrade = null,
            lastCriticalCount = 0,
            lastScannedAtMs = null,
            createdAtMs = System.currentTimeMillis()
        )
        val id = targetDao.insert(entity)
        return Result.success(entity.copy(id = id).toDomain())
    }

    suspend fun ensureTargetForReport(report: AuditReport) {
        val host = report.host.lowercase()
        val existing = targetDao.findByHost(host)
        if (existing != null) {
            targetDao.update(
                existing.copy(
                    lastScore = report.score,
                    lastGrade = report.grade,
                    lastCriticalCount = report.criticalCount,
                    lastScannedAtMs = report.timestampMs
                )
            )
        }
    }

    suspend fun pinReportAsTarget(
        report: AuditReport,
        type: TargetType = TargetType.WEB_APP,
        criticality: TargetCriticality = TargetCriticality.HIGH,
        schedule: ScanSchedule = ScanSchedule.WEEKLY
    ): SecurityTarget {
        val host = report.host.lowercase()
        val existing = targetDao.findByHost(host)
        if (existing != null) {
            val updated = existing.copy(
                lastScore = report.score,
                lastGrade = report.grade,
                lastCriticalCount = report.criticalCount,
                lastScannedAtMs = report.timestampMs
            )
            targetDao.update(updated)
            return updated.toDomain()
        }
        val entity = SecurityTargetEntity(
            name = host,
            url = report.targetUrl,
            host = host,
            type = type.name,
            criticality = criticality.name,
            schedule = schedule.name,
            verificationToken = generateVerificationToken(),
            isVerified = false,
            lastScore = report.score,
            lastGrade = report.grade,
            lastCriticalCount = report.criticalCount,
            lastScannedAtMs = report.timestampMs,
            createdAtMs = System.currentTimeMillis()
        )
        val id = targetDao.insert(entity)
        return entity.copy(id = id).toDomain()
    }

    suspend fun updateTargetConfig(
        target: SecurityTarget,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ) {
        targetDao.update(
            target.copy(
                type = type,
                criticality = criticality,
                schedule = schedule
            ).toEntity()
        )
    }

    suspend fun markTargetVerified(target: SecurityTarget, verified: Boolean) {
        targetDao.update(target.copy(isVerified = verified).toEntity())
    }

    suspend fun deleteTarget(id: Long) {
        targetDao.deleteById(id)
    }

    suspend fun setFindingStatus(
        host: String,
        findingId: String,
        status: FindingTriageStatus
    ) {
        triageDao.upsert(
            FindingTriageEntity(
                host = host.lowercase(),
                findingId = findingId,
                status = status.name,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun syncRetestTriage(report: AuditReport) {
        val normalizedHost = report.host.lowercase()
        val existing = triageDao.getByHost(normalizedHost).associateBy { it.findingId }
        val now = System.currentTimeMillis()
        report.findings.forEach { finding ->
            val currentStatus = existing[finding.id]?.toStatus()
            if (finding.severity == AuditSeverity.PASS &&
                (currentStatus == FindingTriageStatus.OPEN || currentStatus == FindingTriageStatus.IN_PROGRESS)
            ) {
                triageDao.upsert(
                    FindingTriageEntity(
                        host = normalizedHost,
                        findingId = finding.id,
                        status = FindingTriageStatus.FIXED.name,
                        updatedAtMs = now
                    )
                )
            }
        }
    }

    private fun generateVerificationToken(): String {
        val bytes = ByteArray(10).also { SecureRandom().nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "213wg-verify-$hex"
    }
}
