package com.cfpanel.android.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CacheSnapshotDao {

    @Query("SELECT * FROM cache_snapshots WHERE profileId = :profileId AND cacheKey = :cacheKey LIMIT 1")
    suspend fun get(profileId: String, cacheKey: String): CacheSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CacheSnapshotEntity)

    @Query("DELETE FROM cache_snapshots WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}

@Dao
interface PinnedZoneDao {

    @Query("SELECT zoneId FROM pinned_zones WHERE profileId = :profileId ORDER BY pinnedAtEpochMs DESC")
    fun observePinnedZoneIds(profileId: String): Flow<List<String>>

    @Query("SELECT zoneId FROM pinned_zones WHERE profileId = :profileId")
    suspend fun getPinnedZoneIds(profileId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pin(entity: PinnedZoneEntity)

    @Query("DELETE FROM pinned_zones WHERE profileId = :profileId AND zoneId = :zoneId")
    suspend fun unpin(profileId: String, zoneId: String)

    @Query("DELETE FROM pinned_zones WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}
