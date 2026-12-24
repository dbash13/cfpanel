package com.cfpanel.android.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CacheSnapshotEntity::class,
        PinnedZoneEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class CfPanelDatabase : RoomDatabase() {
    abstract fun cacheSnapshotDao(): CacheSnapshotDao
    abstract fun pinnedZoneDao(): PinnedZoneDao
}
