package com.cfpanel.android.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecurityProvidesModule {

    private const val VAULT_DATASTORE_NAME = "cfpanel_profile_vault"

    @Provides
    @Singleton
    fun provideProfileVaultDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile(VAULT_DATASTORE_NAME) },
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityBindsModule {

    @Binds
    @Singleton
    abstract fun bindTokenCrypto(impl: TinkTokenCrypto): TokenCrypto

    @Binds
    @Singleton
    abstract fun bindProfileVaultRepository(
        impl: DataStoreProfileVaultRepository,
    ): ProfileVaultRepository

    @Binds
    @Singleton
    abstract fun bindProfileSessionSideEffects(
        impl: AndroidProfileSessionSideEffects,
    ): ProfileSessionSideEffects
}
