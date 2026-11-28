package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BlocklistDao {

    @Query("SELECT * FROM blocklist_sources ORDER BY isBuiltIn DESC, createdAtEpochMs ASC, name ASC")
    fun observeAllBlocklists(): Flow<List<BlocklistSourceEntity>>

    @Query("SELECT * FROM blocklist_sources WHERE isEnabled = 1 ORDER BY isBuiltIn DESC, name ASC")
    fun observeEnabledBlocklists(): Flow<List<BlocklistSourceEntity>>

    @Query("SELECT * FROM blocklist_sources ORDER BY isBuiltIn DESC, name ASC")
    suspend fun getAllBlocklistsSnapshot(): List<BlocklistSourceEntity>

    @Query("SELECT * FROM blocklist_sources WHERE id = :id LIMIT 1")
    suspend fun getBlocklistById(id: String): BlocklistSourceEntity?

    @Query("SELECT * FROM blocklist_sources WHERE sourceUrl = :url LIMIT 1")
    suspend fun getBlocklistByUrl(url: String): BlocklistSourceEntity?

    @Transaction
    @Query("SELECT * FROM blocklist_sources WHERE id = :id LIMIT 1")
    suspend fun getBlocklistWithDomains(id: String): BlocklistWithDomains?

    @Transaction
    @Query("SELECT * FROM blocklist_sources WHERE isEnabled = 1")
    suspend fun getEnabledBlocklistsWithDomains(): List<BlocklistWithDomains>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocklist(source: BlocklistSourceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBlocklistsIfAbsent(sources: List<BlocklistSourceEntity>)

    @Query(
        "UPDATE blocklist_sources SET name = :name, sourceUrl = :sourceUrl, " +
            "category = :category, description = :description WHERE id = :id AND isBuiltIn = 0"
    )
    suspend fun updateCustomBlocklistDetails(
        id: String,
        name: String,
        sourceUrl: String,
        category: String,
        description: String
    )

    @Query("UPDATE blocklist_sources SET isEnabled = :enabled WHERE id = :id")
    suspend fun setBlocklistEnabled(id: String, enabled: Boolean)

    @Query("UPDATE blocklist_sources SET syncStatus = :status, lastSyncError = :error WHERE id = :id")
    suspend fun updateSyncState(id: String, status: SyncStatus, error: String?)

    @Query(
        "UPDATE blocklist_sources SET domainCount = :count, lastUpdatedEpochMs = :updatedAt, " +
            "syncStatus = :status, lastSyncError = NULL, etag = :etag WHERE id = :id"
    )
    suspend fun updateSyncSuccess(
        id: String,
        count: Int,
        updatedAt: Long,
        etag: String?,
        status: SyncStatus = SyncStatus.SUCCESS
    )

    /**
     * Deletes a custom blocklist source; Room ForeignKey CASCADE removes all child blocklist_domains.
     */
    @Query("DELETE FROM blocklist_sources WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomBlocklist(id: String)

    // --- Cached Remote Domains ---
    @Query("SELECT domain FROM blocklist_domains WHERE sourceId = :sourceId")
    suspend fun getDomainsForSource(sourceId: String): List<String>

    @Query("SELECT COUNT(*) FROM blocklist_domains WHERE sourceId = :sourceId")
    suspend fun countDomainsForSource(sourceId: String): Int

    @Query("DELETE FROM blocklist_domains WHERE sourceId = :sourceId")
    suspend fun deleteDomainsForSource(sourceId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDomains(domains: List<BlocklistDomainEntity>)

    @Transaction
    suspend fun replaceDomainsForSource(
        sourceId: String,
        domains: List<String>,
        updatedAt: Long,
        etag: String?
    ) {
        deleteDomainsForSource(sourceId)
        val chunkSize = 500
        domains.chunked(chunkSize).forEach { chunk ->
            insertDomains(chunk.map { BlocklistDomainEntity(sourceId = sourceId, domain = it) })
        }
        updateSyncSuccess(
            id = sourceId,
            count = domains.size,
            updatedAt = updatedAt,
            etag = etag
        )
    }
}
