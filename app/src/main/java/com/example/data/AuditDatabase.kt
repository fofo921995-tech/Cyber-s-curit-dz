package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Update
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "audit_records")
data class AuditRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    val isHttps: Boolean,
    val tlsProtocol: String?,
    val tlsCipherSuite: String?,
    val tlsIssuer: String?,
    val tlsSubject: String?,
    val tlsValidFromMs: Long?,
    val tlsValidUntilMs: Long?,
    val tlsDaysRemaining: Long?,
    val tlsSanCount: Int,
    val findingsJson: String,
    val headersJson: String
)

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_records ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<AuditRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AuditRecordEntity): Long

    @Query("DELETE FROM audit_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM audit_records")
    suspend fun deleteAll()
}

@Entity(tableName = "checklist_states")
data class ChecklistStateEntity(
    @PrimaryKey val id: String,
    val checked: Boolean
)

@Dao
interface ChecklistDao {
    @Query("SELECT id FROM checklist_states WHERE checked = 1")
    fun observeCheckedIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setChecked(state: ChecklistStateEntity)

    @Query("DELETE FROM checklist_states")
    suspend fun clearAll()
}

@Entity(tableName = "registered_users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val email: String,
    val phone: String,
    val organization: String,
    val city: String,
    val websiteUrl: String,
    val registeredAtMs: Long
)

@Dao
interface UserDao {
    @Query("SELECT * FROM registered_users ORDER BY registeredAtMs DESC")
    fun observeAll(): Flow<List<UserEntity>>

    @Query("SELECT * FROM registered_users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun findByEmail(email: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Update
    suspend fun update(user: UserEntity)

    @Query("DELETE FROM registered_users WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Entity(tableName = "owner_config")
data class OwnerConfigEntity(
    @PrimaryKey val id: Int = 1,
    val username: String,
    val passwordSaltBase64: String,
    val passwordHashBase64: String,
    val updatedAtMs: Long
)

@Dao
interface OwnerConfigDao {
    @Query("SELECT * FROM owner_config WHERE id = 1 LIMIT 1")
    fun observeConfig(): Flow<OwnerConfigEntity?>

    @Query("SELECT * FROM owner_config WHERE id = 1 LIMIT 1")
    suspend fun getConfig(): OwnerConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: OwnerConfigEntity)
}

@Entity(tableName = "security_targets")
data class SecurityTargetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val host: String,
    val type: String,
    val criticality: String,
    val schedule: String,
    val verificationToken: String,
    val isVerified: Boolean,
    val lastScore: Int?,
    val lastGrade: String?,
    val lastCriticalCount: Int,
    val lastScannedAtMs: Long?,
    val createdAtMs: Long
)

@Dao
interface TargetDao {
    @Query("SELECT * FROM security_targets ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<SecurityTargetEntity>>

    @Query("SELECT * FROM security_targets WHERE LOWER(host) = LOWER(:host) LIMIT 1")
    suspend fun findByHost(host: String): SecurityTargetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SecurityTargetEntity): Long

    @Update
    suspend fun update(entity: SecurityTargetEntity)

    @Query("DELETE FROM security_targets WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Entity(tableName = "finding_triage", primaryKeys = ["host", "findingId"])
data class FindingTriageEntity(
    val host: String,
    val findingId: String,
    val status: String,
    val updatedAtMs: Long
)

@Dao
interface FindingTriageDao {
    @Query("SELECT * FROM finding_triage WHERE LOWER(host) = LOWER(:host)")
    fun observeByHost(host: String): Flow<List<FindingTriageEntity>>

    @Query("SELECT * FROM finding_triage WHERE LOWER(host) = LOWER(:host)")
    suspend fun getByHost(host: String): List<FindingTriageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FindingTriageEntity)
}

@Database(
    entities = [
        AuditRecordEntity::class,
        ChecklistStateEntity::class,
        UserEntity::class,
        OwnerConfigEntity::class,
        SecurityTargetEntity::class,
        FindingTriageEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AuditDatabase : RoomDatabase() {
    abstract fun auditDao(): AuditDao
    abstract fun checklistDao(): ChecklistDao
    abstract fun userDao(): UserDao
    abstract fun ownerConfigDao(): OwnerConfigDao
    abstract fun targetDao(): TargetDao
    abstract fun findingTriageDao(): FindingTriageDao

    companion object {
        @Volatile
        private var INSTANCE: AuditDatabase? = null

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `checklist_states` (`id` TEXT NOT NULL, `checked` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `registered_users` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `phone` TEXT NOT NULL,
                        `organization` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `websiteUrl` TEXT NOT NULL,
                        `registeredAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `owner_config` (
                        `id` INTEGER NOT NULL,
                        `username` TEXT NOT NULL,
                        `passwordSaltBase64` TEXT NOT NULL,
                        `passwordHashBase64` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `security_targets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `criticality` TEXT NOT NULL,
                        `schedule` TEXT NOT NULL,
                        `verificationToken` TEXT NOT NULL,
                        `isVerified` INTEGER NOT NULL,
                        `lastScore` INTEGER,
                        `lastGrade` TEXT,
                        `lastCriticalCount` INTEGER NOT NULL,
                        `lastScannedAtMs` INTEGER,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `finding_triage` (
                        `host` TEXT NOT NULL,
                        `findingId` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`host`, `findingId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AuditDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuditDatabase::class.java,
                    "webguard_audit.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

fun SecurityTargetEntity.toDomain(): SecurityTarget {
    return SecurityTarget(
        id = id,
        name = name,
        url = url,
        host = host,
        type = runCatching { TargetType.valueOf(type) }.getOrDefault(TargetType.WEB_APP),
        criticality = runCatching { TargetCriticality.valueOf(criticality) }.getOrDefault(TargetCriticality.NORMAL),
        schedule = runCatching { ScanSchedule.valueOf(schedule) }.getOrDefault(ScanSchedule.MANUAL),
        verificationToken = verificationToken,
        isVerified = isVerified,
        lastScore = lastScore,
        lastGrade = lastGrade,
        lastCriticalCount = lastCriticalCount,
        lastScannedAtMs = lastScannedAtMs,
        createdAtMs = createdAtMs
    )
}

fun SecurityTarget.toEntity(): SecurityTargetEntity {
    return SecurityTargetEntity(
        id = id,
        name = name,
        url = url,
        host = host,
        type = type.name,
        criticality = criticality.name,
        schedule = schedule.name,
        verificationToken = verificationToken,
        isVerified = isVerified,
        lastScore = lastScore,
        lastGrade = lastGrade,
        lastCriticalCount = lastCriticalCount,
        lastScannedAtMs = lastScannedAtMs,
        createdAtMs = createdAtMs
    )
}

fun FindingTriageEntity.toStatus(): FindingTriageStatus {
    return runCatching { FindingTriageStatus.valueOf(status) }.getOrDefault(FindingTriageStatus.OPEN)
}

object AuditCodec {

    fun toEntity(report: AuditReport): AuditRecordEntity {
        return AuditRecordEntity(
            id = report.id,
            targetUrl = report.targetUrl,
            finalUrl = report.finalUrl,
            host = report.host,
            timestampMs = report.timestampMs,
            responseTimeMs = report.responseTimeMs,
            httpStatusCode = report.httpStatusCode,
            score = report.score,
            grade = report.grade,
            redirectsHttpToHttps = report.redirectsHttpToHttps,
            hasSecurityTxt = report.hasSecurityTxt,
            isHttps = report.tls.isHttps,
            tlsProtocol = report.tls.protocol,
            tlsCipherSuite = report.tls.cipherSuite,
            tlsIssuer = report.tls.issuer,
            tlsSubject = report.tls.subject,
            tlsValidFromMs = report.tls.validFromMs,
            tlsValidUntilMs = report.tls.validUntilMs,
            tlsDaysRemaining = report.tls.daysRemaining,
            tlsSanCount = report.tls.sanCount,
            findingsJson = encodeFindings(report.findings),
            headersJson = encodeHeaders(report.rawHeaders)
        )
    }

    fun fromEntity(entity: AuditRecordEntity): AuditReport {
        return AuditReport(
            id = entity.id,
            targetUrl = entity.targetUrl,
            finalUrl = entity.finalUrl,
            host = entity.host,
            timestampMs = entity.timestampMs,
            responseTimeMs = entity.responseTimeMs,
            httpStatusCode = entity.httpStatusCode,
            score = entity.score,
            grade = entity.grade,
            redirectsHttpToHttps = entity.redirectsHttpToHttps,
            hasSecurityTxt = entity.hasSecurityTxt,
            tls = TlsDetails(
                isHttps = entity.isHttps,
                protocol = entity.tlsProtocol,
                cipherSuite = entity.tlsCipherSuite,
                issuer = entity.tlsIssuer,
                subject = entity.tlsSubject,
                validFromMs = entity.tlsValidFromMs,
                validUntilMs = entity.tlsValidUntilMs,
                daysRemaining = entity.tlsDaysRemaining,
                sanCount = entity.tlsSanCount
            ),
            findings = decodeFindings(entity.findingsJson),
            rawHeaders = decodeHeaders(entity.headersJson)
        )
    }

    private fun encodeFindings(list: List<AuditFinding>): String {
        val arr = JSONArray()
        list.forEach { f ->
            val obj = JSONObject()
            obj.put("id", f.id)
            obj.put("title", f.title)
            obj.put("headerName", f.headerName)
            obj.put("category", f.category.name)
            obj.put("severity", f.severity.name)
            obj.put("summary", f.summary)
            obj.put("details", f.details)
            obj.put("detectedValue", f.detectedValue ?: JSONObject.NULL)
            obj.put("recommendation", f.recommendation)
            obj.put("headerSnippet", f.headerSnippet)
            obj.put("nginxSnippet", f.nginxSnippet)
            obj.put("apacheSnippet", f.apacheSnippet)
            obj.put("pointsDelta", f.pointsDelta)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeFindings(json: String): List<AuditFinding> {
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                AuditFinding(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    headerName = obj.optString("headerName"),
                    category = runCatching {
                        AuditCategory.valueOf(obj.optString("category"))
                    }.getOrDefault(AuditCategory.HEADERS),
                    severity = runCatching {
                        AuditSeverity.valueOf(obj.optString("severity"))
                    }.getOrDefault(AuditSeverity.LOW),
                    summary = obj.optString("summary"),
                    details = obj.optString("details"),
                    detectedValue = if (obj.isNull("detectedValue")) null else obj.optString("detectedValue"),
                    recommendation = obj.optString("recommendation"),
                    headerSnippet = obj.optString("headerSnippet"),
                    nginxSnippet = obj.optString("nginxSnippet"),
                    apacheSnippet = obj.optString("apacheSnippet"),
                    pointsDelta = obj.optInt("pointsDelta")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeHeaders(list: List<ResponseHeaderEntry>): String {
        val arr = JSONArray()
        list.forEach { entry ->
            val obj = JSONObject()
            obj.put("name", entry.name)
            obj.put("value", entry.value)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeHeaders(json: String): List<ResponseHeaderEntry> {
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ResponseHeaderEntry(
                    name = obj.optString("name"),
                    value = obj.optString("value")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

class AuditRepository(
    private val dao: AuditDao,
    private val checklistDao: ChecklistDao
) {
    val allReports: Flow<List<AuditReport>> = dao.observeAll().map { entities ->
        entities.map { AuditCodec.fromEntity(it) }
    }

    val checkedChecklistIds: Flow<Set<String>> = checklistDao.observeCheckedIds()
        .map { it.toSet() }

    suspend fun save(report: AuditReport): AuditReport {
        val id = dao.insert(AuditCodec.toEntity(report))
        return report.copy(id = id)
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.deleteAll()

    suspend fun setChecklistChecked(id: String, checked: Boolean) {
        checklistDao.setChecked(ChecklistStateEntity(id = id, checked = checked))
    }

    suspend fun resetChecklist() {
        checklistDao.clearAll()
    }
}
