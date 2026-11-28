package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NullRouteDao {

    // --- DNS Logs ---
    @Query("SELECT * FROM dns_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeRecentLogs(): Flow<List<DnsLogEntity>>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 1 AND timestamp >= :sinceEpochMs")
    fun observeBlockedCountSince(sinceEpochMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 1")
    fun observeTotalBlockedLogs(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs")
    fun observeTotalLogsCount(): Flow<Int>

    @Query(
        "SELECT category, COUNT(*) as count FROM dns_logs " +
            "WHERE isBlocked = 1 GROUP BY category ORDER BY count DESC"
    )
    fun observeBlockedBreakdown(): Flow<List<CategoryBreakdownRow>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLog(log: DnsLogEntity)

    @Query(
        "DELETE FROM dns_logs WHERE id NOT IN " +
            "(SELECT id FROM dns_logs ORDER BY timestamp DESC LIMIT 2000)"
    )
    suspend fun pruneOldLogs()

    @Query("DELETE FROM dns_logs")
    suspend fun clearAllLogs()

    // --- Bypassed Apps ---
    @Query("SELECT * FROM bypassed_apps ORDER BY appLabel ASC")
    fun observeBypassedApps(): Flow<List<BypassedAppEntity>>

    @Query("SELECT * FROM bypassed_apps")
    suspend fun getBypassedAppsSnapshot(): List<BypassedAppEntity>

    @Query("SELECT packageName FROM bypassed_apps")
    suspend fun getBypassedPackageNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addBypassedApp(app: BypassedAppEntity)

    @Query("DELETE FROM bypassed_apps WHERE packageName = :packageName")
    suspend fun removeBypassedApp(packageName: String)

    @Query("DELETE FROM bypassed_apps")
    suspend fun clearAllBypassedApps()
}
