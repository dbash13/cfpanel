package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.model.AccountAuditLogItem
import com.cfpanel.android.core.model.AccountInsightsOverview
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.KvKeyItem
import com.cfpanel.android.core.model.KvNamespaceItem
import com.cfpanel.android.core.model.PagesDeploymentItem
import com.cfpanel.android.core.model.PagesProjectItem
import com.cfpanel.android.core.model.R2BucketItem
import com.cfpanel.android.core.model.WorkerBindingItem
import com.cfpanel.android.core.model.WorkerScriptItem
import com.cfpanel.android.core.model.WorkerScriptSettings
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.PatchWorkerScriptSettingsRequestDto
import com.cfpanel.android.core.network.WorkerObservabilityDto
import com.cfpanel.android.core.network.WorkerSettingsDto
import com.cfpanel.android.core.network.safeCloudflareCall
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface AccountInsightsRepository {
    suspend fun getOverview(
        accountId: String,
        forceRefresh: Boolean = false,
    ): AppResult<AccountInsightsOverview>

    suspend fun getWorkerSettings(
        accountId: String,
        scriptName: String,
    ): AppResult<WorkerScriptSettings>

    suspend fun updateWorkerScriptSettings(
        accountId: String,
        scriptName: String,
        logpush: Boolean? = null,
        observabilityEnabled: Boolean? = null,
    ): AppResult<WorkerScriptSettings>

    suspend fun getPagesDeployments(
        accountId: String,
        projectName: String,
    ): AppResult<List<PagesDeploymentItem>>

    suspend fun retryPagesDeployment(
        accountId: String,
        projectName: String,
        deploymentId: String,
    ): AppResult<Unit>

    suspend fun listKvKeys(
        accountId: String,
        namespaceId: String,
    ): AppResult<List<KvKeyItem>>

    suspend fun getKvValue(
        accountId: String,
        namespaceId: String,
        keyName: String,
    ): AppResult<String>
}

@Serializable
private data class CachedAccountInsights(
    val workers: List<CachedWorker> = emptyList(),
    val workersPermissionMissing: Boolean = false,
    val pages: List<CachedPagesProject> = emptyList(),
    val pagesPermissionMissing: Boolean = false,
    val auditLogs: List<CachedAccountAuditLog> = emptyList(),
    val auditLogsPermissionMissing: Boolean = false,
    val r2Buckets: List<CachedR2Bucket> = emptyList(),
    val r2PermissionMissing: Boolean = false,
    val kvNamespaces: List<CachedKvNamespace> = emptyList(),
    val kvPermissionMissing: Boolean = false,
)

@Serializable
private data class CachedR2Bucket(
    val name: String,
    val location: String,
    val creationDate: String? = null,
    val storageClass: String = "",
)

@Serializable
private data class CachedKvNamespace(
    val id: String,
    val title: String,
    val supportsUrlEncoding: Boolean = false,
)

@Serializable
private data class CachedWorker(
    val id: String,
    val usageModel: String,
    val createdOn: String? = null,
    val modifiedOn: String? = null,
)

@Serializable
private data class CachedPagesProject(
    val id: String,
    val name: String,
    val subdomain: String,
    val domains: List<String> = emptyList(),
    val productionBranch: String,
    val latestDeploymentStatus: String,
    val latestDeploymentStage: String,
    val latestDeploymentEnv: String,
    val latestDeploymentUrl: String,
    val latestDeploymentCreatedOn: String? = null,
)

@Serializable
private data class CachedAccountAuditLog(
    val id: String,
    val actionType: String,
    val actionResult: Boolean,
    val actorEmail: String,
    val actorIp: String,
    val actorType: String,
    val resourceType: String,
    val resourceId: String,
    val timestamp: String,
    val sourceInterface: String,
)

@Singleton
class DefaultAccountInsightsRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val activeAuthProvider: ActiveAuthProvider,
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val json: Json,
) : AccountInsightsRepository {

    override suspend fun getOverview(
        accountId: String,
        forceRefresh: Boolean,
    ): AppResult<AccountInsightsOverview> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        val cacheKey = "acct_insights_$accountId"
        val cached = cacheSnapshotDao.get(auth.profileId, cacheKey)
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.savedAtEpochMs) < INSIGHTS_TTL_MS) {
            decodeCached(cached.payloadJson, cached.savedAtEpochMs, accountId)?.let { return AppResult.Success(it) }
        }

        val overview = coroutineScope {
            val workersDef = async {
                safeCloudflareCall(json) { cloudflareApi.listWorkerScripts(auth.bearerHeader, accountId) }
            }
            val pagesDef = async {
                safeCloudflareCall(json) { cloudflareApi.listPagesProjects(auth.bearerHeader, accountId) }
            }
            val auditDef = async {
                safeCloudflareCall(json) { cloudflareApi.listAccountAuditLogs(auth.bearerHeader, accountId) }
            }
            val r2Def = async {
                safeCloudflareCall(json) { cloudflareApi.listR2Buckets(auth.bearerHeader, accountId) }
            }
            val kvDef = async {
                safeCloudflareCall(json) { cloudflareApi.listKvNamespaces(auth.bearerHeader, accountId) }
            }

            val workersRes = workersDef.await()
            val pagesRes = pagesDef.await()
            val auditRes = auditDef.await()
            val r2Res = r2Def.await()
            val kvRes = kvDef.await()

            val allOffline = listOf(workersRes, pagesRes, auditRes, r2Res, kvRes)
                .all { it is AppResult.Error && it.error == AppError.NetworkUnavailable }
            if (allOffline) {
                if (cached != null) {
                    decodeCached(cached.payloadJson, cached.savedAtEpochMs, accountId)?.let {
                        return@coroutineScope AppResult.Success(it)
                    }
                }
                return@coroutineScope AppResult.Error(AppError.NetworkUnavailable)
            }

            val workersMissing = workersRes is AppResult.Error && workersRes.error == AppError.Forbidden
            val workers = (workersRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                WorkerScriptItem(
                    id = LogSanitizer.sanitize(dto.id, 128),
                    usageModel = LogSanitizer.sanitize(dto.usageModel, 32).ifBlank { "standard" },
                    createdOn = dto.createdOn?.let { LogSanitizer.sanitize(it, 48) },
                    modifiedOn = dto.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                    accountId = accountId,
                )
            }

            val pagesMissing = pagesRes is AppResult.Error && (
                pagesRes.error == AppError.Forbidden ||
                    (pagesRes.error is AppError.ApiError && pagesRes.error.code == 10000)
                )
            val pages = (pagesRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                PagesProjectItem(
                    id = dto.id.orEmpty().ifBlank { dto.name },
                    name = LogSanitizer.sanitize(dto.name, 128),
                    subdomain = LogSanitizer.sanitize(dto.subdomain, 128),
                    domains = dto.domains.orEmpty().map { LogSanitizer.sanitize(it, 128) },
                    productionBranch = LogSanitizer.sanitize(dto.productionBranch, 64),
                    latestDeploymentStatus = LogSanitizer.sanitize(dto.latestDeployment?.latestStage?.status, 32).ifBlank { "unknown" },
                    latestDeploymentStage = LogSanitizer.sanitize(dto.latestDeployment?.latestStage?.name, 32),
                    latestDeploymentEnv = LogSanitizer.sanitize(dto.latestDeployment?.environment, 32),
                    latestDeploymentUrl = LogSanitizer.sanitize(dto.latestDeployment?.url, 160),
                    latestDeploymentCreatedOn = dto.latestDeployment?.createdOn?.let { LogSanitizer.sanitize(it, 48) },
                    accountId = accountId,
                )
            }

            val auditMissing = auditRes is AppResult.Error && auditRes.error == AppError.Forbidden
            val auditLogs = (auditRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                AccountAuditLogItem(
                    id = dto.id,
                    actionType = LogSanitizer.sanitize(dto.action?.type, 64).ifBlank { "unknown" },
                    actionResult = dto.action?.result ?: true,
                    actorEmail = LogSanitizer.sanitize(dto.actor?.email, 128),
                    actorIp = LogSanitizer.sanitize(dto.actor?.ip, 64),
                    actorType = LogSanitizer.sanitize(dto.actor?.type, 32),
                    resourceType = LogSanitizer.sanitize(dto.resource?.type, 64),
                    resourceId = LogSanitizer.sanitize(dto.resource?.id, 96),
                    timestamp = LogSanitizer.sanitize(dto.timestamp, 48),
                    sourceInterface = LogSanitizer.sanitize(dto.sourceInterface, 32),
                    accountId = accountId,
                )
            }

            val r2Missing = r2Res is AppResult.Error && r2Res.error == AppError.Forbidden
            val r2Buckets = (r2Res as? AppResult.Success)?.data?.buckets.orEmpty().map { dto ->
                R2BucketItem(
                    name = LogSanitizer.sanitize(dto.name, 128),
                    location = LogSanitizer.sanitize(dto.location, 32).ifBlank { "auto" },
                    creationDate = dto.creationDate?.let { LogSanitizer.sanitize(it, 48) },
                    storageClass = LogSanitizer.sanitize(dto.storageClass, 32),
                    accountId = accountId,
                )
            }

            val kvMissing = kvRes is AppResult.Error && kvRes.error == AppError.Forbidden
            val kvNamespaces = (kvRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                KvNamespaceItem(
                    id = dto.id,
                    title = LogSanitizer.sanitize(dto.title, 128),
                    supportsUrlEncoding = dto.supportsUrlEncoding,
                    accountId = accountId,
                )
            }

            AppResult.Success(
                AccountInsightsOverview(
                    workers = workers,
                    workersPermissionMissing = workersMissing,
                    pagesProjects = pages,
                    pagesPermissionMissing = pagesMissing,
                    auditLogs = auditLogs,
                    auditLogsPermissionMissing = auditMissing,
                    r2Buckets = r2Buckets,
                    r2PermissionMissing = r2Missing,
                    kvNamespaces = kvNamespaces,
                    kvPermissionMissing = kvMissing,
                    isFromCache = false,
                    fetchedAtEpochMs = now,
                ),
            )
        }

        if (overview is AppResult.Success && !overview.data.isFromCache) {
            val d = overview.data
            val payload = CachedAccountInsights(
                workers = d.workers.map { CachedWorker(it.id, it.usageModel, it.createdOn, it.modifiedOn) },
                workersPermissionMissing = d.workersPermissionMissing,
                pages = d.pagesProjects.map {
                    CachedPagesProject(
                        it.id, it.name, it.subdomain, it.domains, it.productionBranch,
                        it.latestDeploymentStatus, it.latestDeploymentStage, it.latestDeploymentEnv,
                        it.latestDeploymentUrl, it.latestDeploymentCreatedOn,
                    )
                },
                pagesPermissionMissing = d.pagesPermissionMissing,
                auditLogs = d.auditLogs.map {
                    CachedAccountAuditLog(
                        it.id, it.actionType, it.actionResult, it.actorEmail, it.actorIp,
                        it.actorType, it.resourceType, it.resourceId, it.timestamp, it.sourceInterface,
                    )
                },
                auditLogsPermissionMissing = d.auditLogsPermissionMissing,
                r2Buckets = d.r2Buckets.map { CachedR2Bucket(it.name, it.location, it.creationDate, it.storageClass) },
                r2PermissionMissing = d.r2PermissionMissing,
                kvNamespaces = d.kvNamespaces.map { CachedKvNamespace(it.id, it.title, it.supportsUrlEncoding) },
                kvPermissionMissing = d.kvPermissionMissing,
            )
            cacheSnapshotDao.upsert(
                CacheSnapshotEntity(
                    profileId = auth.profileId,
                    cacheKey = cacheKey,
                    payloadJson = json.encodeToString(payload),
                    savedAtEpochMs = now,
                ),
            )
        }

        return overview
    }

    override suspend fun getWorkerSettings(
        accountId: String,
        scriptName: String,
    ): AppResult<WorkerScriptSettings> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.getWorkerSettings(auth.bearerHeader, accountId, scriptName)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(res.data.toDomain(scriptName))
        }
    }

    override suspend fun updateWorkerScriptSettings(
        accountId: String,
        scriptName: String,
        logpush: Boolean?,
        observabilityEnabled: Boolean?,
    ): AppResult<WorkerScriptSettings> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val body = PatchWorkerScriptSettingsRequestDto(
            logpush = logpush,
            observability = observabilityEnabled?.let { WorkerObservabilityDto(enabled = it) },
        )
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchWorkerScriptSettings(auth.bearerHeader, accountId, scriptName, body)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(res.data.toDomain(scriptName))
        }
    }

    private fun WorkerSettingsDto.toDomain(scriptName: String): WorkerScriptSettings =
        WorkerScriptSettings(
            scriptName = scriptName,
            compatibilityDate = compatibilityDate?.let { LogSanitizer.sanitize(it, 32) },
            compatibilityFlags = compatibilityFlags.map { LogSanitizer.sanitize(it, 48) },
            logpush = logpush,
            usageModel = LogSanitizer.sanitize(usageModel, 32),
            placementMode = placement?.mode?.let { LogSanitizer.sanitize(it, 32) }?.takeIf { it.isNotBlank() },
            observabilityEnabled = observability?.enabled ?: false,
            observabilitySamplingRate = observability?.headSamplingRate,
            tags = tags.map { LogSanitizer.sanitize(it, 48) },
            bindings = bindings.map {
                WorkerBindingItem(
                    name = LogSanitizer.sanitize(it.name, 64),
                    type = LogSanitizer.sanitize(it.type, 32),
                )
            },
        )

    override suspend fun getPagesDeployments(
        accountId: String,
        projectName: String,
    ): AppResult<List<PagesDeploymentItem>> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.listPagesDeployments(auth.bearerHeader, accountId, projectName)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(
                res.data.map { dep ->
                    PagesDeploymentItem(
                        id = dep.id,
                        environment = LogSanitizer.sanitize(dep.environment, 32).ifBlank { "production" },
                        status = LogSanitizer.sanitize(dep.latestStage?.status, 32).ifBlank { "unknown" },
                        stageName = LogSanitizer.sanitize(dep.latestStage?.name, 32),
                        url = LogSanitizer.sanitize(dep.url, 160),
                        branch = LogSanitizer.sanitize(dep.deploymentTrigger?.metadata?.branch, 64),
                        commitMessage = LogSanitizer.sanitize(dep.deploymentTrigger?.metadata?.commitMessage, 160),
                        createdOn = dep.createdOn?.let { LogSanitizer.sanitize(it, 48) },
                    )
                },
            )
        }
    }

    override suspend fun retryPagesDeployment(
        accountId: String,
        projectName: String,
        deploymentId: String,
    ): AppResult<Unit> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.retryPagesDeployment(auth.bearerHeader, accountId, projectName, deploymentId)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    override suspend fun listKvKeys(
        accountId: String,
        namespaceId: String,
    ): AppResult<List<KvKeyItem>> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.listKvKeys(auth.bearerHeader, accountId, namespaceId)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(
                res.data.map { key ->
                    KvKeyItem(
                        name = LogSanitizer.sanitize(key.name, 256),
                        expiration = key.expiration,
                    )
                },
            )
        }
    }

    override suspend fun getKvValue(
        accountId: String,
        namespaceId: String,
        keyName: String,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return runCatching {
            val resp = cloudflareApi.getKvValue(auth.bearerHeader, accountId, namespaceId, keyName)
            when (resp.code()) {
                401 -> AppResult.Error(AppError.Unauthorized)
                403 -> AppResult.Error(AppError.Forbidden)
                in 200..299 -> {
                    val raw = resp.body()?.string().orEmpty()
                    AppResult.Success(LogSanitizer.sanitize(raw, 2000))
                }
                else -> AppResult.Error(AppError.ApiError(code = resp.code(), message = "HTTP ${resp.code()}"))
            }
        }.getOrElse { err ->
            AppResult.Error(AppError.Unknown(err.message ?: "Failed to read KV value"))
        }
    }

    private fun decodeCached(raw: String, savedAtEpochMs: Long, accountId: String): AccountInsightsOverview? = runCatching {
        val c = json.decodeFromString<CachedAccountInsights>(raw)
        AccountInsightsOverview(
            workers = c.workers.map { WorkerScriptItem(it.id, it.usageModel, it.createdOn, it.modifiedOn, accountId) },
            workersPermissionMissing = c.workersPermissionMissing,
            pagesProjects = c.pages.map {
                PagesProjectItem(
                    it.id, it.name, it.subdomain, it.domains, it.productionBranch,
                    it.latestDeploymentStatus, it.latestDeploymentStage, it.latestDeploymentEnv,
                    it.latestDeploymentUrl, it.latestDeploymentCreatedOn, accountId,
                )
            },
            pagesPermissionMissing = c.pagesPermissionMissing,
            auditLogs = c.auditLogs.map {
                AccountAuditLogItem(
                    it.id, it.actionType, it.actionResult, it.actorEmail, it.actorIp,
                    it.actorType, it.resourceType, it.resourceId, it.timestamp, it.sourceInterface, accountId,
                )
            },
            auditLogsPermissionMissing = c.auditLogsPermissionMissing,
            r2Buckets = c.r2Buckets.map { R2BucketItem(it.name, it.location, it.creationDate, it.storageClass, accountId) },
            r2PermissionMissing = c.r2PermissionMissing,
            kvNamespaces = c.kvNamespaces.map { KvNamespaceItem(it.id, it.title, it.supportsUrlEncoding, accountId) },
            kvPermissionMissing = c.kvPermissionMissing,
            isFromCache = true,
            fetchedAtEpochMs = savedAtEpochMs,
        )
    }.getOrNull()

    companion object {
        private const val INSIGHTS_TTL_MS = 3L * 60L * 1000L
    }
}
