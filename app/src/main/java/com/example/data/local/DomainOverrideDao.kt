package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DomainOverrideDao {

    @Query("SELECT * FROM domain_overrides ORDER BY updatedAtEpochMs DESC, domain ASC")
    fun observeAllOverrides(): Flow<List<DomainOverrideEntity>>

    @Query("SELECT * FROM domain_overrides WHERE action = :action ORDER BY updatedAtEpochMs DESC, domain ASC")
    fun observeOverridesByAction(action: OverrideAction): Flow<List<DomainOverrideEntity>>

    @Query("SELECT * FROM domain_overrides WHERE isEnabled = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeEnabledOverrides(): Flow<List<DomainOverrideEntity>>

    @Query("SELECT * FROM domain_overrides ORDER BY domain ASC")
    suspend fun getAllOverridesSnapshot(): List<DomainOverrideEntity>

    @Query("SELECT * FROM domain_overrides WHERE isEnabled = 1")
    suspend fun getEnabledOverridesSnapshot(): List<DomainOverrideEntity>

    @Query("SELECT * FROM domain_overrides WHERE domain = :domain LIMIT 1")
    suspend fun getOverrideByDomain(domain: String): DomainOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(override: DomainOverrideEntity)

    @Query("UPDATE domain_overrides SET isEnabled = :enabled, updatedAtEpochMs = :updatedAt WHERE domain = :domain")
    suspend fun setOverrideEnabled(domain: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE domain_overrides SET action = :action, updatedAtEpochMs = :updatedAt WHERE domain = :domain")
    suspend fun setOverrideAction(domain: String, action: OverrideAction, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM domain_overrides WHERE domain = :domain")
    suspend fun deleteOverride(domain: String)

    @Query("DELETE FROM domain_overrides WHERE action = :action")
    suspend fun clearOverridesByAction(action: OverrideAction)
}
