package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "dns_logs",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["isBlocked"])
    ]
)
data class DnsLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val queryType: String,
    val isBlocked: Boolean,
    val matchedSource: String,
    val category: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Stores both bundled offline blocklists and user/community remote blocklist URLs.
 * Unique index on sourceUrl prevents duplicate remote URL entries while allowing
 * multiple NULL sourceUrl entries for bundled offline lists in SQLite.
 */
@Entity(
    tableName = "blocklist_sources",
    indices = [
        Index(value = ["sourceUrl"], unique = true),
        Index(value = ["isEnabled"])
    ]
)
data class BlocklistSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val category: String,
    val sourceUrl: String?,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val domainCount: Int = 0,
    val lastUpdatedEpochMs: Long = 0L,
    val syncStatus: SyncStatus = SyncStatus.IDLE,
    val lastSyncError: String? = null,
    val etag: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Normalized child table caching parsed domains belonging to a remote [BlocklistSourceEntity].
 * Deleting a blocklist source automatically cascades and removes all of its cached domains.
 */
@Entity(
    tableName = "blocklist_domains",
    foreignKeys = [
        ForeignKey(
            entity = BlocklistSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sourceId", "domain"], unique = true),
        Index(value = ["domain"])
    ]
)
data class BlocklistDomainEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: String,
    val domain: String
)

/**
 * Relational projection joining a [BlocklistSourceEntity] with its cached [BlocklistDomainEntity] rows.
 */
data class BlocklistWithDomains(
    @Embedded val source: BlocklistSourceEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sourceId"
    )
    val domains: List<BlocklistDomainEntity>
)

/**
 * Stores individual domain allowlist and blocklist overrides with support for
 * subdomain matching scope, temporary pause/enable toggling, and user notes.
 */
@Entity(
    tableName = "domain_overrides",
    indices = [
        Index(value = ["action"]),
        Index(value = ["isEnabled"])
    ]
)
data class DomainOverrideEntity(
    @PrimaryKey val domain: String,
    val action: OverrideAction,
    val matchSubdomains: Boolean = true,
    val isEnabled: Boolean = true,
    val note: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
) {
    val isAllowlist: Boolean
        get() = action == OverrideAction.ALLOW
}

@Entity(
    tableName = "bypassed_apps",
    indices = [Index(value = ["uid"])]
)
data class BypassedAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val uid: Int = -1,
    val addedAt: Long = System.currentTimeMillis()
)

data class CategoryBreakdownRow(
    val category: String,
    val count: Int
)
