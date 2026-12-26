package dev.adi.wlandroid.data.local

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scan_snapshots")
data class ScanSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val subnetCidr: String,
    val ssid: String?,
    val hostCount: Int,
    val durationMs: Long,
    val summaryJson: String,
    val statusNote: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracyM: Float? = null
)

@Entity(tableName = "known_hosts")
data class KnownHostEntity(
    @PrimaryKey val ip: String,
    val customLabel: String?,
    val lastHostname: String?,
    val lastMac: String?,
    val lastVendor: String?,
    val lastSeenMs: Long,
    val trusted: Boolean = false
)

@Entity(tableName = "port_scan_history")
data class PortScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val targetHost: String,
    val resolvedIp: String,
    val presetName: String,
    val openCount: Int,
    val openPortsSummary: String,
    val resultsJson: String,
    val durationMs: Long,
    val statusNote: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracyM: Float? = null
)

@Entity(tableName = "traceroute_history")
data class TracerouteHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val targetHost: String,
    val resolvedIp: String,
    val isIpv6: Boolean,
    val hopCount: Int,
    val responderCount: Int,
    val reachedDestination: Boolean,
    val resultsJson: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracyM: Float? = null
)

@Entity(tableName = "dns_history")
data class DnsHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val domain: String,
    val recordType: String,
    val customDns: String,
    val recordCount: Int,
    val summaryText: String,
    val resultsJson: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracyM: Float? = null
)

@Entity(tableName = "whois_history")
data class WhoisHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val query: String,
    val lookupKind: String,
    val geoJson: String,
    val rdapOutput: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracyM: Float? = null
)

@Dao
interface WlanDroidDao {
    @Query("SELECT * FROM scan_snapshots ORDER BY timestampMs DESC LIMIT 50")
    fun observeScanSnapshots(): Flow<List<ScanSnapshotEntity>>

    @Insert
    suspend fun insertScanSnapshot(entity: ScanSnapshotEntity): Long

    @Query("DELETE FROM scan_snapshots WHERE id = :id")
    suspend fun deleteScanSnapshot(id: Long)

    @Query("DELETE FROM scan_snapshots")
    suspend fun clearScanSnapshots()

    @Query("SELECT * FROM known_hosts")
    suspend fun getAllKnownHosts(): List<KnownHostEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKnownHosts(hosts: List<KnownHostEntity>)

    @Query("DELETE FROM known_hosts")
    suspend fun clearKnownHosts()

    @Query("SELECT * FROM port_scan_history ORDER BY timestampMs DESC LIMIT 50")
    fun observePortHistory(): Flow<List<PortScanHistoryEntity>>

    @Insert
    suspend fun insertPortHistory(entity: PortScanHistoryEntity)

    @Query("DELETE FROM port_scan_history WHERE id = :id")
    suspend fun deletePortHistory(id: Long)

    @Query("DELETE FROM port_scan_history")
    suspend fun clearPortHistory()

    @Query("SELECT * FROM traceroute_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeTracerouteHistory(): Flow<List<TracerouteHistoryEntity>>

    @Insert
    suspend fun insertTracerouteHistory(entity: TracerouteHistoryEntity)

    @Query("DELETE FROM traceroute_history WHERE id = :id")
    suspend fun deleteTracerouteHistory(id: Long)

    @Query("DELETE FROM traceroute_history")
    suspend fun clearTracerouteHistory()

    @Query("SELECT * FROM dns_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeDnsHistory(): Flow<List<DnsHistoryEntity>>

    @Insert
    suspend fun insertDnsHistory(entity: DnsHistoryEntity)

    @Query("DELETE FROM dns_history WHERE id = :id")
    suspend fun deleteDnsHistory(id: Long)

    @Query("DELETE FROM dns_history")
    suspend fun clearDnsHistory()

    @Query("SELECT * FROM whois_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeWhoisHistory(): Flow<List<WhoisHistoryEntity>>

    @Insert
    suspend fun insertWhoisHistory(entity: WhoisHistoryEntity)

    @Query("DELETE FROM whois_history WHERE id = :id")
    suspend fun deleteWhoisHistory(id: Long)

    @Query("DELETE FROM whois_history")
    suspend fun clearWhoisHistory()
}

@Database(
    entities = [
        ScanSnapshotEntity::class,
        KnownHostEntity::class,
        PortScanHistoryEntity::class,
        TracerouteHistoryEntity::class,
        DnsHistoryEntity::class,
        WhoisHistoryEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class WlanDroidDatabase : RoomDatabase() {
    abstract fun dao(): WlanDroidDao

    companion object {
        @Volatile
        private var INSTANCE: WlanDroidDatabase? = null

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val tables = listOf(
                    "scan_snapshots",
                    "port_scan_history",
                    "traceroute_history",
                    "dns_history",
                    "whois_history"
                )
                tables.forEach { table ->
                    db.execSQL("ALTER TABLE $table ADD COLUMN latitude REAL")
                    db.execSQL("ALTER TABLE $table ADD COLUMN longitude REAL")
                    db.execSQL("ALTER TABLE $table ADD COLUMN locationAccuracyM REAL")
                }
            }
        }

        fun getInstance(context: Context): WlanDroidDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WlanDroidDatabase::class.java,
                    "wlandroid.db"
                )
                    .addMigrations(MIGRATION_5_6)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
