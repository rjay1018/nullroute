package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DnsLogEntity::class,
        BlocklistSourceEntity::class,
        BlocklistDomainEntity::class,
        DomainOverrideEntity::class,
        BypassedAppEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(NullRouteTypeConverters::class)
abstract class NullRouteDatabase : RoomDatabase() {
    abstract fun dao(): NullRouteDao
    abstract fun blocklistDao(): BlocklistDao
    abstract fun domainOverrideDao(): DomainOverrideDao

    companion object {
        @Volatile
        private var INSTANCE: NullRouteDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocklist_sources` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `sourceUrl` TEXT,
                        `isEnabled` INTEGER NOT NULL,
                        `isBuiltIn` INTEGER NOT NULL,
                        `domainCount` INTEGER NOT NULL,
                        `lastUpdatedEpochMs` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `lastSyncError` TEXT,
                        `etag` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_blocklist_sources_sourceUrl` ON `blocklist_sources` (`sourceUrl`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_blocklist_sources_isEnabled` ON `blocklist_sources` (`isEnabled`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocklist_domains` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `domain` TEXT NOT NULL,
                        FOREIGN KEY(`sourceId`) REFERENCES `blocklist_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_blocklist_domains_sourceId_domain` ON `blocklist_domains` (`sourceId`, `domain`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_blocklist_domains_domain` ON `blocklist_domains` (`domain`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `domain_overrides` (
                        `domain` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `matchSubdomains` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`domain`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_domain_overrides_action` ON `domain_overrides` (`action`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_domain_overrides_isEnabled` ON `domain_overrides` (`isEnabled`)"
                )

                // Migrate legacy v1 data if tables exist
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `blocklist_sources` (
                        `id`, `name`, `description`, `category`, `sourceUrl`, `isEnabled`, `isBuiltIn`,
                        `domainCount`, `lastUpdatedEpochMs`, `syncStatus`, `lastSyncError`, `etag`, `createdAtEpochMs`
                    )
                    SELECT `id`, `name`, `description`, `category`, `sourceUrl`, `isEnabled`, `isBuiltIn`,
                           `domainCount`, `lastUpdatedEpochMs`,
                           CASE WHEN `lastUpdatedEpochMs` > 0 THEN 'SUCCESS' ELSE 'IDLE' END,
                           NULL, NULL, `lastUpdatedEpochMs`
                    FROM `filter_lists`
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `blocklist_domains` (`sourceId`, `domain`)
                    SELECT `listId`, `domain` FROM `remote_domains`
                    WHERE `listId` IN (SELECT `id` FROM `blocklist_sources`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `domain_overrides` (
                        `domain`, `action`, `matchSubdomains`, `isEnabled`, `note`, `createdAtEpochMs`, `updatedAtEpochMs`
                    )
                    SELECT `domain`,
                           CASE WHEN `isAllowlist` = 1 THEN 'ALLOW' ELSE 'BLOCK' END,
                           1, 1, '', `createdAt`, `createdAt`
                    FROM `custom_rules`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE IF EXISTS `remote_domains`")
                db.execSQL("DROP TABLE IF EXISTS `filter_lists`")
                db.execSQL("DROP TABLE IF EXISTS `custom_rules`")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `bypassed_apps` ADD COLUMN `uid` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bypassed_apps_uid` ON `bypassed_apps` (`uid`)")
            }
        }

        fun getInstance(context: Context): NullRouteDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NullRouteDatabase::class.java,
                    "nullroute.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
