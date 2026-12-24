package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.network.AccountDto
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.safeCloudflareCall
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface AccountsRepository {
    suspend fun getAccounts(forceRefresh: Boolean = false): AppResult<List<CloudflareAccount>>
}

@Singleton
class DefaultAccountsRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val activeAuthProvider: ActiveAuthProvider,
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val json: Json,
) : AccountsRepository {

    override suspend fun getAccounts(forceRefresh: Boolean): AppResult<List<CloudflareAccount>> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        val cached = cacheSnapshotDao.get(auth.profileId, CACHE_KEY)
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.savedAtEpochMs) < TTL_MS) {
            decodeAccounts(cached.payloadJson)?.let { return AppResult.Success(it) }
        }

        return when (val remote = safeCloudflareCall(json) { cloudflareApi.listAccounts(auth.bearerHeader) }) {
            is AppResult.Success -> {
                cacheSnapshotDao.upsert(
                    CacheSnapshotEntity(
                        profileId = auth.profileId,
                        cacheKey = CACHE_KEY,
                        payloadJson = json.encodeToString(remote.data),
                        savedAtEpochMs = now,
                    ),
                )
                AppResult.Success(remote.data.map { it.toDomain() })
            }
            is AppResult.Error -> {
                if (remote.error == AppError.NetworkUnavailable && cached != null) {
                    decodeAccounts(cached.payloadJson)?.let { return AppResult.Success(it) }
                }
                remote
            }
        }
    }

    private fun decodeAccounts(raw: String): List<CloudflareAccount>? = runCatching {
        json.decodeFromString<List<AccountDto>>(raw).map { it.toDomain() }
    }.getOrNull()

    private fun AccountDto.toDomain(): CloudflareAccount = CloudflareAccount(
        id = id,
        name = LogSanitizer.sanitize(name).ifBlank { id },
        type = LogSanitizer.sanitize(type).ifBlank { "standard" },
    )

    companion object {
        private const val CACHE_KEY = "accounts_list"
        private const val TTL_MS = 5L * 60L * 1000L
    }
}
