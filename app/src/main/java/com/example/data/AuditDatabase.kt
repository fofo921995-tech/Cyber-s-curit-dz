package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.AuditCategory
import com.example.model.AuditFinding
import com.example.model.AuditReport
import com.example.model.AuditSeverity
import com.example.model.ResponseHeaderEntry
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

@Database(
    entities = [AuditRecordEntity::class, ChecklistStateEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AuditDatabase : RoomDatabase() {
    abstract fun auditDao(): AuditDao
    abstract fun checklistDao(): ChecklistDao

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

        fun getInstance(context: Context): AuditDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuditDatabase::class.java,
                    "webguard_audit.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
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
