package com.example.data.local

import androidx.room.TypeConverter

enum class OverrideAction {
    ALLOW,
    BLOCK
}

enum class SyncStatus {
    IDLE,
    SYNCING,
    SUCCESS,
    ERROR
}

class NullRouteTypeConverters {

    @TypeConverter
    fun fromOverrideAction(action: OverrideAction): String = action.name

    @TypeConverter
    fun toOverrideAction(value: String): OverrideAction =
        runCatching { OverrideAction.valueOf(value) }.getOrDefault(OverrideAction.BLOCK)

    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.IDLE)
}
