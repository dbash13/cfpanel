package com.cfpanel.android.core.data.local

import androidx.room.Entity

@Entity(
    tableName = "cache_snapshots",
    primaryKeys = ["profileId", "cacheKey"],
)
data class CacheSnapshotEntity(
    val profileId: String,
    val cacheKey: String,
    val payloadJson: String,
    val savedAtEpochMs: Long,
)

@Entity(
    tableName = "pinned_zones",
    primaryKeys = ["profileId", "zoneId"],
)
data class PinnedZoneEntity(
    val profileId: String,
    val zoneId: String,
    val pinnedAtEpochMs: Long,
)
