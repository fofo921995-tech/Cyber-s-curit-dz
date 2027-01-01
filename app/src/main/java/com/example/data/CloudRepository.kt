package com.example.data

import android.content.Context
import android.util.Patterns
import androidx.annotation.Keep
import com.example.R
import com.example.model.AuditCategory
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.FindingTriageStatus
import com.example.model.ResponseHeaderEntry
import com.example.model.ScanSchedule
import com.example.model.SecurityTarget
import com.example.model.TargetCriticality
import com.example.model.TargetType
import com.example.model.TlsDetails
import com.example.model.UserAccount
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val organization: String = "",
    val city: String = "",
    val websiteUrl: String = "",
    val role: String = "USER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreAuditReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetUrl: String = "",
    val finalUrl: String = "",
    val host: String = "",
    val timestampMs: Long = 0L,
    val responseTimeMs: Long = 0L,
    val httpStatusCode: Long = 0L,
    val score: Long = 0L,
    val grade: String = "",
    val redirectsHttps: Boolean? = null,
    val hasSecurityTxt: Boolean = false,
    val tlsHttps: Boolean = false,
    val tlsProtocol: String? = null,
    val tlsCipherSuite: String? = null,
    val tlsIssuer: String? = null,
    val tlsSubject: String? = null,
    val tlsValidFromMs: Long? = null,
    val tlsValidUntilMs: Long? = null,
    val tlsDaysRemaining: Long? = null,
    val tlsSanCount: Long = 0L,
    val findings: List<Map<String, Any?>> = emptyList(),
    val rawHeaders: List<Map<String, Any?>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSecurityTarget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val url: String = "",
    val host: String = "",
    val targetType: String = TargetType.WEB_APP.name,
    val criticality: String = TargetCriticality.NORMAL.name,
    val schedule: String = ScanSchedule.MANUAL.name,
    val verificationToken: String = "",
    val verified: Boolean = false,
    val lastScore: Long? = null,
    val lastGrade: String? = null,
    val lastCriticalCount: Long = 0L,
    val lastScannedAtMs: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreFindingTriage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val host: String = "",
    val findingId: String = "",
    val status: String = FindingTriageStatus.OPEN.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreChecklistState(
    @DocumentId val id: String = "",
    val userId: String = "",
    val checked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class CloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("L'utilisateur doit être connecté avec Google avant d'accéder à Firestore.")
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .trim('_')
            .ifBlank { "doc" }
        return cleaned.take(120)
    }

    // --- 1. User Profile Operations ---

    suspend fun isAdminUidDocumentPresent(userId: String): Boolean {
        if (userId.isBlank()) return false
        return try {
            val uid = auth.currentUser?.uid ?: return false
            if (uid != userId) return false
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun observeUserProfile(userId: String): Flow<UserAccount?> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        FirestoreUserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.toDomain()
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                }
        )
    }

    fun observeAllUsersForAdmin(): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreUserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                        .sortedByDescending { it.registeredAtMs }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun saveUserProfile(
        userId: String,
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ): Result<UserAccount> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Session modifiée ; écriture refusée." }
            val cleanName = fullName.trim()
            val cleanEmail = email.trim().lowercase()
            val cleanPhone = phone.trim()
            val cleanOrg = organization.trim()
            val cleanCity = city.trim()
            val cleanSite = websiteUrl.trim()

            validateUserFields(cleanName, cleanEmail, cleanPhone, cleanCity)?.let { msg ->
                return Result.failure(IllegalArgumentException(msg))
            }

            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updatePayload = buildMap<String, Any> {
                    put("fullName", cleanName.take(100))
                    put("email", cleanEmail.take(150))
                    put("phone", cleanPhone.take(30))
                    put("organization", cleanOrg.take(120))
                    put("city", cleanCity.take(100))
                    put("websiteUrl", cleanSite.take(250))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
                val createdAtMs = existing.getTimestamp("createdAt")?.toDate()?.time
                    ?: System.currentTimeMillis()
                Result.success(
                    UserAccount(
                        id = uid.hashCode().toLong(),
                        cloudId = uid,
                        fullName = cleanName,
                        email = cleanEmail,
                        phone = cleanPhone,
                        organization = cleanOrg,
                        city = cleanCity,
                        websiteUrl = cleanSite,
                        registeredAtMs = createdAtMs
                    )
                )
            } else {
                val createPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("fullName", cleanName.take(100))
                    put("email", cleanEmail.take(150))
                    put("phone", cleanPhone.take(30))
                    put("city", cleanCity.take(100))
                    if (cleanOrg.isNotEmpty()) put("organization", cleanOrg.take(120))
                    if (cleanSite.isNotEmpty()) put("websiteUrl", cleanSite.take(250))
                    put("role", "USER")
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createPayload).await()
                Result.success(
                    UserAccount(
                        id = uid.hashCode().toLong(),
                        cloudId = uid,
                        fullName = cleanName,
                        email = cleanEmail,
                        phone = cleanPhone,
                        organization = cleanOrg,
                        city = cleanCity,
                        websiteUrl = cleanSite,
                        registeredAtMs = System.currentTimeMillis()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteUserProfile(targetUid: String): Result<Unit> {
        val docPath = "users/$targetUid"
        return try {
            requireUserId()
            require(targetUid.isNotBlank())
            db.collection("users").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- 2. Audit Reports Operations ---

    fun observeAudits(userId: String): Flow<List<AuditReport>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/audits"
        emitAll(
            db.collection("users").document(userId).collection("audits")
                .orderBy("timestampMs", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreAuditReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                }
        )
    }

    suspend fun saveAudit(userId: String, report: AuditReport): Result<AuditReport> {
        var docPath = "users/$userId/audits"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Session modifiée ; écriture refusée." }
            val docRef = db.collection("users").document(uid).collection("audits").document()
            docPath = docRef.path

            val boundedFindings = report.findings.take(40).map { f ->
                buildMap<String, Any> {
                    put("id", f.id.take(100))
                    put("title", f.title.take(180))
                    put("headerName", f.headerName.take(120))
                    put("category", f.category.name)
                    put("severity", f.severity.name)
                    put("summary", f.summary.take(500))
                    put("details", f.details.take(1200))
                    if (!f.detectedValue.isNullOrBlank()) put("detectedValue", f.detectedValue.take(400))
                    put("recommendation", f.recommendation.take(800))
                    put("headerSnippet", f.headerSnippet.take(500))
                    put("nginxSnippet", f.nginxSnippet.take(800))
                    put("apacheSnippet", f.apacheSnippet.take(800))
                    put("pointsDelta", f.pointsDelta.toLong())
                }
            }

            val boundedHeaders = report.rawHeaders.take(60).map { h ->
                mapOf(
                    "name" to h.name.take(120),
                    "value" to h.value.take(500)
                )
            }

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("targetUrl", report.targetUrl.take(500))
                put("finalUrl", report.finalUrl.take(500))
                put("host", report.host.take(255))
                put("timestampMs", report.timestampMs)
                put("responseTimeMs", report.responseTimeMs.coerceAtLeast(0L))
                put("httpStatusCode", report.httpStatusCode.coerceIn(0, 999).toLong())
                put("score", report.score.coerceIn(0, 100).toLong())
                put("grade", report.grade.ifBlank { "F" }.take(8))
                if (report.redirectsHttpToHttps != null) {
                    put("redirectsHttps", report.redirectsHttpToHttps)
                }
                put("hasSecurityTxt", report.hasSecurityTxt)
                put("tlsHttps", report.tls.isHttps)
                if (!report.tls.protocol.isNullOrBlank()) put("tlsProtocol", report.tls.protocol.take(64))
                if (!report.tls.cipherSuite.isNullOrBlank()) put("tlsCipherSuite", report.tls.cipherSuite.take(128))
                if (!report.tls.issuer.isNullOrBlank()) put("tlsIssuer", report.tls.issuer.take(256))
                if (!report.tls.subject.isNullOrBlank()) put("tlsSubject", report.tls.subject.take(256))
                if (report.tls.validFromMs != null && report.tls.validFromMs >= 0L) {
                    put("tlsValidFromMs", report.tls.validFromMs)
                }
                if (report.tls.validUntilMs != null && report.tls.validUntilMs >= 0L) {
                    put("tlsValidUntilMs", report.tls.validUntilMs)
                }
                if (report.tls.daysRemaining != null) {
                    put("tlsDaysRemaining", report.tls.daysRemaining)
                }
                put("tlsSanCount", report.tls.sanCount.coerceIn(0, 1000).toLong())
                put("findings", boundedFindings)
                put("rawHeaders", boundedHeaders)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            docRef.set(payload).await()
            Result.success(
                report.copy(
                    id = docRef.id.hashCode().toLong(),
                    cloudId = docRef.id
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAudit(userId: String, auditCloudId: String): Result<Unit> {
        val docPath = "users/$userId/audits/$auditCloudId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(auditCloudId.isNotBlank())
            db.collection("users").document(uid)
                .collection("audits").document(auditCloudId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAudits(userId: String): Result<Unit> {
        val colPath = "users/$userId/audits"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docs = db.collection("users").document(uid)
                .collection("audits").get().await()
            docs.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    // --- 3. Monitored Targets Operations ---

    fun observeTargets(userId: String): Flow<List<SecurityTarget>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/targets"
        emitAll(
            db.collection("users").document(userId).collection("targets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreSecurityTarget::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                        .sortedByDescending { it.createdAtMs }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                }
        )
    }

    suspend fun addTarget(
        userId: String,
        name: String,
        rawUrl: String,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ): Result<SecurityTarget> {
        var docPath = "users/$userId/targets"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val validation = UrlValidator.validate(rawUrl)
            if (validation is UrlValidationResult.Invalid) {
                return Result.failure(IllegalArgumentException(validation.errorMessageFr))
            }
            val valid = validation as UrlValidationResult.Valid
            val host = valid.httpsUrl.host.lowercase()
            val targetDocId = sanitizeDocId(host)
            val docRef = db.collection("users").document(uid).collection("targets").document(targetDocId)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                return Result.failure(IllegalStateException("Une cible existe déjà pour le domaine $host."))
            }

            val cleanName = name.trim().ifBlank { host }.take(120)
            val token = generateVerificationToken()
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "url" to valid.httpsUrl.toString().take(500),
                "host" to host.take(255),
                "targetType" to type.name,
                "criticality" to criticality.name,
                "schedule" to schedule.name,
                "verificationToken" to token,
                "verified" to false,
                "lastCriticalCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                SecurityTarget(
                    id = targetDocId.hashCode().toLong(),
                    cloudId = targetDocId,
                    name = cleanName,
                    url = valid.httpsUrl.toString(),
                    host = host,
                    type = type,
                    criticality = criticality,
                    schedule = schedule,
                    verificationToken = token,
                    isVerified = false,
                    lastScore = null,
                    lastGrade = null,
                    lastCriticalCount = 0,
                    lastScannedAtMs = null,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun ensureTargetForReport(userId: String, report: AuditReport): Result<Unit> {
        val host = report.host.lowercase()
        val targetDocId = sanitizeDocId(host)
        val docPath = "users/$userId/targets/$targetDocId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("targets").document(targetDocId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "lastScore" to report.score.coerceIn(0, 100).toLong(),
                        "lastGrade" to report.grade.ifBlank { "F" }.take(8),
                        "lastCriticalCount" to report.criticalCount.coerceIn(0, 200).toLong(),
                        "lastScannedAtMs" to report.timestampMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun pinReportAsTarget(
        userId: String,
        report: AuditReport,
        type: TargetType = TargetType.WEB_APP,
        criticality: TargetCriticality = TargetCriticality.HIGH,
        schedule: ScanSchedule = ScanSchedule.WEEKLY
    ): Result<SecurityTarget> {
        val host = report.host.lowercase()
        val targetDocId = sanitizeDocId(host)
        val docPath = "users/$userId/targets/$targetDocId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("targets").document(targetDocId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "lastScore" to report.score.coerceIn(0, 100).toLong(),
                        "lastGrade" to report.grade.ifBlank { "F" }.take(8),
                        "lastCriticalCount" to report.criticalCount.coerceIn(0, 200).toLong(),
                        "lastScannedAtMs" to report.timestampMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val mapped = existing.toObject(
                    FirestoreSecurityTarget::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDomain() ?: SecurityTarget(
                    id = targetDocId.hashCode().toLong(),
                    cloudId = targetDocId,
                    name = host,
                    url = report.targetUrl,
                    host = host,
                    type = type,
                    criticality = criticality,
                    schedule = schedule,
                    verificationToken = generateVerificationToken(),
                    isVerified = false,
                    lastScore = report.score,
                    lastGrade = report.grade,
                    lastCriticalCount = report.criticalCount,
                    lastScannedAtMs = report.timestampMs,
                    createdAtMs = System.currentTimeMillis()
                )
                Result.success(
                    mapped.copy(
                        lastScore = report.score,
                        lastGrade = report.grade,
                        lastCriticalCount = report.criticalCount,
                        lastScannedAtMs = report.timestampMs
                    )
                )
            } else {
                val token = generateVerificationToken()
                val payload = mapOf(
                    "userId" to uid,
                    "name" to host.take(120),
                    "url" to report.targetUrl.take(500),
                    "host" to host.take(255),
                    "targetType" to type.name,
                    "criticality" to criticality.name,
                    "schedule" to schedule.name,
                    "verificationToken" to token,
                    "verified" to false,
                    "lastScore" to report.score.coerceIn(0, 100).toLong(),
                    "lastGrade" to report.grade.ifBlank { "F" }.take(8),
                    "lastCriticalCount" to report.criticalCount.coerceIn(0, 200).toLong(),
                    "lastScannedAtMs" to report.timestampMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(
                    SecurityTarget(
                        id = targetDocId.hashCode().toLong(),
                        cloudId = targetDocId,
                        name = host,
                        url = report.targetUrl,
                        host = host,
                        type = type,
                        criticality = criticality,
                        schedule = schedule,
                        verificationToken = token,
                        isVerified = false,
                        lastScore = report.score,
                        lastGrade = report.grade,
                        lastCriticalCount = report.criticalCount,
                        lastScannedAtMs = report.timestampMs,
                        createdAtMs = System.currentTimeMillis()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTargetConfig(
        userId: String,
        target: SecurityTarget,
        type: TargetType,
        criticality: TargetCriticality,
        schedule: ScanSchedule
    ): Result<Unit> {
        val docId = target.cloudId.ifBlank { sanitizeDocId(target.host) }
        val docPath = "users/$userId/targets/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("targets").document(docId)
                .update(
                    mapOf(
                        "targetType" to type.name,
                        "criticality" to criticality.name,
                        "schedule" to schedule.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markTargetVerified(
        userId: String,
        target: SecurityTarget,
        verified: Boolean
    ): Result<Unit> {
        val docId = target.cloudId.ifBlank { sanitizeDocId(target.host) }
        val docPath = "users/$userId/targets/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("targets").document(docId)
                .update(
                    mapOf(
                        "verified" to verified,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTarget(userId: String, targetCloudId: String): Result<Unit> {
        val docPath = "users/$userId/targets/$targetCloudId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(targetCloudId.isNotBlank())
            db.collection("users").document(uid).collection("targets").document(targetCloudId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- 4. Triage Operations ---

    fun observeTriageForHost(userId: String, host: String): Flow<Map<String, FindingTriageStatus>> = flow {
        require(userId.isNotBlank())
        val normalizedHost = host.lowercase()
        val path = "users/$userId/triage"
        emitAll(
            db.collection("users").document(userId).collection("triage")
                .whereEqualTo("host", normalizedHost)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreFindingTriage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).associate { doc ->
                        val status = enumValues<FindingTriageStatus>()
                            .firstOrNull { it.name == doc.status } ?: FindingTriageStatus.OPEN
                        doc.findingId to status
                    }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                }
        )
    }

    suspend fun setFindingStatus(
        userId: String,
        host: String,
        findingId: String,
        status: FindingTriageStatus
    ): Result<Unit> {
        val normalizedHost = host.lowercase()
        val docId = sanitizeDocId("${normalizedHost}__${findingId}")
        val docPath = "users/$userId/triage/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("triage").document(docId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "status" to status.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "host" to normalizedHost.take(255),
                        "findingId" to findingId.take(128),
                        "status" to status.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncRetestTriage(userId: String, report: AuditReport): Result<Unit> {
        val normalizedHost = report.host.lowercase()
        val path = "users/$userId/triage"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val existingDocs = db.collection("users").document(uid).collection("triage")
                .whereEqualTo("host", normalizedHost)
                .get()
                .await()
                .toObjects(
                    FirestoreFindingTriage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                .associateBy { it.findingId }

            report.findings.forEach { finding ->
                val currentStatusRaw = existingDocs[finding.id]?.status
                if (finding.severity == AuditSeverity.PASS &&
                    (currentStatusRaw == FindingTriageStatus.OPEN.name ||
                        currentStatusRaw == FindingTriageStatus.IN_PROGRESS.name)
                ) {
                    val docId = sanitizeDocId("${normalizedHost}__${finding.id}")
                    db.collection("users").document(uid).collection("triage").document(docId)
                        .update(
                            mapOf(
                                "status" to FindingTriageStatus.FIXED.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 5. Checklist Operations ---

    fun observeChecklist(userId: String): Flow<Set<String>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/checklist"
        emitAll(
            db.collection("users").document(userId).collection("checklist")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreChecklistState::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { it.checked }.map { it.id }.toSet()
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                }
        )
    }

    suspend fun setChecklistChecked(
        userId: String,
        itemId: String,
        checked: Boolean
    ): Result<Unit> {
        val docId = sanitizeDocId(itemId)
        val docPath = "users/$userId/checklist/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("checklist").document(docId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "checked" to checked,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "checked" to checked,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resetChecklist(userId: String): Result<Unit> {
        val path = "users/$userId/checklist"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docs = db.collection("users").document(uid).collection("checklist").get().await()
            docs.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Helpers ---

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    private fun validateUserFields(
        fullName: String,
        email: String,
        phone: String,
        city: String
    ): String? {
        if (fullName.length < 2) {
            return "Veuillez saisir votre nom complet (min. 2 caractères)."
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return "Veuillez saisir une adresse e-mail valide."
        }
        val digitsCount = phone.count { it.isDigit() }
        if (digitsCount < 6) {
            return "Veuillez saisir un numéro de téléphone valide."
        }
        if (city.length < 2) {
            return "Veuillez saisir votre ville ou wilaya."
        }
        return null
    }

    private fun generateVerificationToken(): String {
        val bytes = ByteArray(10).also { SecureRandom().nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "213wg-verify-$hex"
    }

    private fun FirestoreUserProfile.toDomain(): UserAccount {
        val docKey = id.ifBlank { userId }
        return UserAccount(
            id = docKey.hashCode().toLong(),
            cloudId = docKey,
            fullName = fullName,
            email = email,
            phone = phone,
            organization = organization,
            city = city,
            websiteUrl = websiteUrl,
            registeredAtMs = createdAt?.toDate()?.time ?: System.currentTimeMillis()
        )
    }

    private fun FirestoreSecurityTarget.toDomain(): SecurityTarget {
        val docKey = id.ifBlank { sanitizeDocId(host) }
        return SecurityTarget(
            id = docKey.hashCode().toLong(),
            cloudId = docKey,
            name = name,
            url = url,
            host = host,
            type = enumValues<TargetType>().firstOrNull { it.name == targetType } ?: TargetType.WEB_APP,
            criticality = enumValues<TargetCriticality>().firstOrNull { it.name == criticality }
                ?: TargetCriticality.NORMAL,
            schedule = enumValues<ScanSchedule>().firstOrNull { it.name == schedule }
                ?: ScanSchedule.MANUAL,
            verificationToken = verificationToken,
            isVerified = verified,
            lastScore = lastScore?.toInt(),
            lastGrade = lastGrade,
            lastCriticalCount = lastCriticalCount.toInt(),
            lastScannedAtMs = lastScannedAtMs,
            createdAtMs = createdAt?.toDate()?.time ?: System.currentTimeMillis()
        )
    }

    private fun FirestoreAuditReport.toDomain(): AuditReport {
        val mappedFindings = findings.map { map ->
            val catRaw = map["category"] as? String ?: ""
            val sevRaw = map["severity"] as? String ?: ""
            AuditFinding(
                id = map["id"] as? String ?: "",
                title = map["title"] as? String ?: "",
                headerName = map["headerName"] as? String ?: "",
                category = enumValues<AuditCategory>().firstOrNull { it.name == catRaw }
                    ?: AuditCategory.HEADERS,
                severity = enumValues<AuditSeverity>().firstOrNull { it.name == sevRaw }
                    ?: AuditSeverity.LOW,
                summary = map["summary"] as? String ?: "",
                details = map["details"] as? String ?: "",
                detectedValue = map["detectedValue"] as? String,
                recommendation = map["recommendation"] as? String ?: "",
                headerSnippet = map["headerSnippet"] as? String ?: "",
                nginxSnippet = map["nginxSnippet"] as? String ?: "",
                apacheSnippet = map["apacheSnippet"] as? String ?: "",
                pointsDelta = (map["pointsDelta"] as? Number)?.toInt() ?: 0
            )
        }

        val mappedHeaders = rawHeaders.map { map ->
            ResponseHeaderEntry(
                name = map["name"] as? String ?: "",
                value = map["value"] as? String ?: ""
            )
        }

        return AuditReport(
            id = id.hashCode().toLong(),
            cloudId = id,
            targetUrl = targetUrl,
            finalUrl = finalUrl,
            host = host,
            timestampMs = timestampMs,
            responseTimeMs = responseTimeMs,
            httpStatusCode = httpStatusCode.toInt(),
            score = score.toInt(),
            grade = grade,
            redirectsHttpToHttps = redirectsHttps,
            hasSecurityTxt = hasSecurityTxt,
            tls = TlsDetails(
                isHttps = tlsHttps,
                protocol = tlsProtocol,
                cipherSuite = tlsCipherSuite,
                issuer = tlsIssuer,
                subject = tlsSubject,
                validFromMs = tlsValidFromMs,
                validUntilMs = tlsValidUntilMs,
                daysRemaining = tlsDaysRemaining,
                sanCount = tlsSanCount.toInt()
            ),
            findings = mappedFindings,
            rawHeaders = mappedHeaders
        )
    }
}
