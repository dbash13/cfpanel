package com.cfpanel.android.core.data

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindTokenVerificationRepository(
        impl: DefaultTokenVerificationRepository,
    ): TokenVerificationRepository

    @Binds
    @Singleton
    abstract fun bindAccountsRepository(
        impl: DefaultAccountsRepository,
    ): AccountsRepository

    @Binds
    @Singleton
    abstract fun bindZonesRepository(
        impl: DefaultZonesRepository,
    ): ZonesRepository

    @Binds
    @Singleton
    abstract fun bindSecurityRepository(
        impl: DefaultSecurityRepository,
    ): SecurityRepository

    @Binds
    @Singleton
    abstract fun bindZeroTrustRepository(
        impl: DefaultZeroTrustRepository,
    ): ZeroTrustRepository

    @Binds
    @Singleton
    abstract fun bindAccountInsightsRepository(
        impl: DefaultAccountInsightsRepository,
    ): AccountInsightsRepository

    @Binds
    @Singleton
    abstract fun bindCloudflareDiagnosticsRepository(
        impl: DefaultCloudflareDiagnosticsRepository,
    ): CloudflareDiagnosticsRepository
}
