package com.cfpanel.android.core.data.local

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileCacheCleaner @Inject constructor(
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val pinnedZoneDao: PinnedZoneDao,
) {
    suspend fun clearAllForProfile(profileId: String) {
        cacheSnapshotDao.deleteForProfile(profileId)
        pinnedZoneDao.deleteForProfile(profileId)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): CfPanelDatabase =
        Room.databaseBuilder(
            context,
            CfPanelDatabase::class.java,
            "cfpanel_cache.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build()

    @Provides
    @Singleton
    fun provideCacheSnapshotDao(database: CfPanelDatabase): CacheSnapshotDao =
        database.cacheSnapshotDao()

    @Provides
    @Singleton
    fun providePinnedZoneDao(database: CfPanelDatabase): PinnedZoneDao =
        database.pinnedZoneDao()
}
