package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.data.local.PinnedZoneDao
import com.cfpanel.android.core.data.local.PinnedZoneEntity
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.DnsDriftSummary
import com.cfpanel.android.core.model.DnsRecordItem
import com.cfpanel.android.core.model.EdgeCertificatePack
import com.cfpanel.android.core.model.PaginatedZones
import com.cfpanel.android.core.model.TrafficBucketPoint
import com.cfpanel.android.core.model.WorkerRouteItem
import com.cfpanel.android.core.model.ZoneDetail
import com.cfpanel.android.core.model.ZoneRuleItem
import com.cfpanel.android.core.model.ZoneTrafficSummary
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareGraphQlQueries
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.HttpRequestGroupDto
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.PatchDnsProxyRequestDto
import com.cfpanel.android.core.network.PatchZoneSettingRequestDto
import com.cfpanel.android.core.network.PurgeCacheRequestDto
import com.cfpanel.android.core.network.RulesetDto
import com.cfpanel.android.core.network.UpsertDnsRecordRequestDto
import com.cfpanel.android.core.network.ZoneDto
import com.cfpanel.android.core.network.safeCloudflareCall
import com.cfpanel.android.core.network.safeCloudflareEnvelopeCall
import com.cfpanel.android.core.network.safeGraphQlCall
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

interface ZonesRepository {
    suspend fun getZones(
        accountId: String? = null,
        status: String? = null,
        searchQuery: String? = null,
        page: Int = 1,
        forceRefresh: Boolean = false,
    ): AppResult<PaginatedZones>

    suspend fun togglePinZone(zoneId: String): AppResult<Boolean>

    suspend fun getZoneDetail(
        zone: CloudflareZone,
        forceRefresh: Boolean = false,
    ): AppResult<ZoneDetail>

    suspend fun toggleDnsRecordProxy(
        zoneId: String,
        recordId: String,
        proxied: Boolean,
    ): AppResult<DnsRecordItem>

    suspend fun setZoneSecurityLevel(
        zoneId: String,
        level: String,
    ): AppResult<String>

    suspend fun setZoneAlwaysUseHttps(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String>

    suspend fun setZoneMinTlsVersion(
        zoneId: String,
        minTlsVersion: String,
    ): AppResult<String>

    suspend fun setZoneDevelopmentMode(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String>

    suspend fun setZoneBrowserCheck(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String>

    suspend fun setZoneTls13(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String>

    suspend fun purgeZoneCache(
        zoneId: String,
    ): AppResult<Unit>

    suspend fun purgeZoneCacheUrls(
        zoneId: String,
        urls: List<String>,
    ): AppResult<Unit>

    suspend fun setZoneToggleSetting(
        zoneId: String,
        settingId: String,
        enabled: Boolean,
    ): AppResult<String>

    suspend fun createDnsRecord(
        zoneId: String,
        type: String,
        name: String,
        content: String,
        ttl: Int,
        proxied: Boolean?,
        comment: String?,
    ): AppResult<DnsRecordItem>

    suspend fun updateDnsRecord(
        zoneId: String,
        recordId: String,
        type: String,
        name: String,
        content: String,
        ttl: Int,
        proxied: Boolean?,
        comment: String?,
    ): AppResult<DnsRecordItem>

    suspend fun deleteDnsRecord(
        zoneId: String,
        recordId: String,
    ): AppResult<Unit>
}

@Singleton
class DefaultZonesRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val activeAuthProvider: ActiveAuthProvider,
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val pinnedZoneDao: PinnedZoneDao,
    private val json: Json,
) : ZonesRepository {

    override suspend fun getZones(
        accountId: String?,
        status: String?,
        searchQuery: String?,
        page: Int,
        forceRefresh: Boolean,
    ): AppResult<PaginatedZones> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        val cleanQuery = searchQuery?.trim()?.takeIf { it.isNotEmpty() }
        val cleanStatus = status?.trim()?.takeIf { it.isNotEmpty() && it != "all" }
        val cleanAccountId = accountId?.trim()?.takeIf { it.isNotEmpty() }
        val cacheKey = "zones_${cleanAccountId ?: "all"}_${cleanStatus ?: "all"}_${cleanQuery ?: ""}_p$page"
        val pinnedIds = pinnedZoneDao.getPinnedZoneIds(auth.profileId).toSet()

        val cached = cacheSnapshotDao.get(auth.profileId, cacheKey)
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.savedAtEpochMs) < ZONES_TTL_MS) {
            decodePaginatedZones(cached.payloadJson, pinnedIds, isFromCache = true)?.let {
                return AppResult.Success(it)
            }
        }

        val remote = safeCloudflareEnvelopeCall(json) {
            cloudflareApi.listZones(
                authorization = auth.bearerHeader,
                accountId = cleanAccountId,
                status = cleanStatus,
                nameContains = cleanQuery?.let { "contains:$it" },
                page = page,
                perPage = 25,
            )
        }

        return when (remote) {
            is AppResult.Success -> {
                cacheSnapshotDao.upsert(
                    CacheSnapshotEntity(
                        profileId = auth.profileId,
                        cacheKey = cacheKey,
                        payloadJson = json.encodeToString(remote.data),
                        savedAtEpochMs = now,
                    ),
                )
                AppResult.Success(remote.data.toPaginatedZones(pinnedIds, isFromCache = false))
            }
            is AppResult.Error -> {
                if (remote.error == AppError.NetworkUnavailable && cached != null) {
                    decodePaginatedZones(cached.payloadJson, pinnedIds, isFromCache = true)?.let {
                        return AppResult.Success(it)
                    }
                }
                remote
            }
        }
    }

    override suspend fun togglePinZone(zoneId: String): AppResult<Boolean> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val currentPinned = pinnedZoneDao.getPinnedZoneIds(auth.profileId)
        return if (zoneId in currentPinned) {
            pinnedZoneDao.unpin(auth.profileId, zoneId)
            AppResult.Success(false)
        } else {
            pinnedZoneDao.pin(
                PinnedZoneEntity(
                    profileId = auth.profileId,
                    zoneId = zoneId,
                    pinnedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            AppResult.Success(true)
        }
    }

    override suspend fun getZoneDetail(
        zone: CloudflareZone,
        forceRefresh: Boolean,
    ): AppResult<ZoneDetail> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        return coroutineScope {
            val sslDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneSslSetting(auth.bearerHeader, zone.id) }
            }
            val secLevelDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneSecurityLevel(auth.bearerHeader, zone.id) }
            }
            val httpsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneAlwaysUseHttps(auth.bearerHeader, zone.id) }
            }
            val minTlsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneMinTlsVersion(auth.bearerHeader, zone.id) }
            }
            val devModeDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneDevelopmentMode(auth.bearerHeader, zone.id) }
            }
            val browserCheckDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneBrowserCheck(auth.bearerHeader, zone.id) }
            }
            val tls13Deferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneTls13(auth.bearerHeader, zone.id) }
            }
            val dnssecDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneDnssec(auth.bearerHeader, zone.id) }
            }
            val botMgmtDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneBotManagement(auth.bearerHeader, zone.id) }
            }
            val rateLimitDeferred = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_ratelimit")
                }
            }
            val workerRoutesDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listZoneWorkerRoutes(auth.bearerHeader, zone.id) }
            }
            val quickSettingDefs = QUICK_TOGGLE_SETTINGS.associateWith { settingId ->
                async {
                    safeCloudflareCall(json) { cloudflareApi.getZoneSetting(auth.bearerHeader, zone.id, settingId) }
                }
            }
            val dnsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listZoneDnsRecords(auth.bearerHeader, zone.id) }
            }
            val certsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listZoneCertificatePacks(auth.bearerHeader, zone.id) }
            }
            val cacheRulesDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_request_cache_settings")
                }
            }
            val redirectRulesDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_request_dynamic_redirect")
                }
            }
            val transformRulesDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_request_transform")
                }
            }

            val trafficDeferred = async {
                val until = Instant.now().truncatedTo(ChronoUnit.SECONDS)
                val since = until.minus(24, ChronoUnit.HOURS)
                val hourlyQuery = CloudflareGraphQlQueries.zoneTrafficHourlyQuery(
                    zoneId = zone.id,
                    sinceIso = since.toString(),
                    untilIso = until.toString(),
                )
                val hourlyRes = safeGraphQlCall {
                    cloudflareApi.queryZoneTraffic(auth.bearerHeader, hourlyQuery)
                }
                if (hourlyRes is AppResult.Success) {
                    val groups = hourlyRes.data.viewer?.zones?.firstOrNull()?.httpRequests1hGroups.orEmpty()
                    if (groups.isNotEmpty()) {
                        return@async AppResult.Success(aggregateTraffic(groups, windowLabel = "24h"))
                    }
                } else if (hourlyRes is AppResult.Error && hourlyRes.error == AppError.Forbidden) {
                    return@async hourlyRes
                }

                // Fallback to daily groups (last 7 days) which are supported on all Cloudflare plans
                val untilDate = LocalDate.now(ZoneOffset.UTC)
                val sinceDate = untilDate.minusDays(7)
                val dailyQuery = CloudflareGraphQlQueries.zoneTrafficDailyQuery(
                    zoneId = zone.id,
                    sinceDate = sinceDate.toString(),
                    untilDate = untilDate.toString(),
                )
                when (val dailyRes = safeGraphQlCall { cloudflareApi.queryZoneTraffic(auth.bearerHeader, dailyQuery) }) {
                    is AppResult.Success -> {
                        val groups = dailyRes.data.viewer?.zones?.firstOrNull()?.httpRequests1dGroups.orEmpty()
                        AppResult.Success(aggregateTraffic(groups, windowLabel = "7d"))
                    }
                    is AppResult.Error -> dailyRes
                }
            }

            val sslMode = (sslDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val securityLevel = (secLevelDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val alwaysUseHttps = (httpsDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val minTlsVersion = (minTlsDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val developmentMode = (devModeDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val browserCheck = (browserCheckDeferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val tls13 = (tls13Deferred.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) }
            val dnssecStatus = (dnssecDeferred.await() as? AppResult.Success)?.data?.status?.let { LogSanitizer.sanitize(it, 32) }
            val botMgmt = (botMgmtDeferred.await() as? AppResult.Success)?.data
            val rateLimitRes = rateLimitDeferred.await()
            val rateLimitRulesCount = when (rateLimitRes) {
                is AppResult.Success -> rateLimitRes.data.rules.count { it.enabled }
                is AppResult.Error -> if (rateLimitRes.error is AppError.ApiError && rateLimitRes.error.code == 404) 0 else null
            }
            val workerRoutes = (workerRoutesDeferred.await() as? AppResult.Success)?.data.orEmpty().map { route ->
                WorkerRouteItem(
                    id = route.id,
                    pattern = LogSanitizer.sanitize(route.pattern, 160),
                    script = LogSanitizer.sanitize(route.script, 128).ifBlank { "(none)" },
                )
            }
            val quickSettings = quickSettingDefs.mapNotNull { (key, def) ->
                val v = (def.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it, 32) }
                if (!v.isNullOrBlank()) key to v else null
            }.toMap()

            val dnsRes = dnsDeferred.await()
            val dnsPermissionMissing = dnsRes is AppResult.Error && dnsRes.error == AppError.Forbidden
            val dnsRecords = (dnsRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                DnsRecordItem(
                    id = dto.id,
                    zoneId = zone.id,
                    type = LogSanitizer.sanitize(dto.type, 16),
                    name = LogSanitizer.sanitize(dto.name, 160),
                    content = LogSanitizer.sanitize(dto.content, 256),
                    proxied = dto.proxied,
                    proxiable = dto.proxiable,
                    ttl = dto.ttl,
                    priority = dto.priority,
                    comment = dto.comment?.let { LogSanitizer.sanitize(it, 160) },
                    modifiedOn = dto.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                )
            }

            val certsRes = certsDeferred.await()
            val certsPermissionMissing = certsRes is AppResult.Error && certsRes.error == AppError.Forbidden
            val certificatePacks = (certsRes as? AppResult.Success)?.data.orEmpty().map { pack ->
                val earliestExpiry = pack.certificates.mapNotNull { it.expiresOn }.minOrNull()
                EdgeCertificatePack(
                    id = pack.id,
                    type = LogSanitizer.sanitize(pack.type, 32),
                    status = LogSanitizer.sanitize(pack.status, 32),
                    hosts = pack.hosts.map { LogSanitizer.sanitize(it, 128) },
                    certificateAuthority = LogSanitizer.sanitize(pack.certificateAuthority, 48),
                    validationMethod = LogSanitizer.sanitize(pack.validationMethod, 32),
                    expiresOn = earliestExpiry?.let { LogSanitizer.sanitize(it, 48) },
                )
            }

            var trafficPermissionMissing = false
            var trafficErrorMessage: String? = null
            val trafficSummary = when (val trafficResult = trafficDeferred.await()) {
                is AppResult.Success -> trafficResult.data
                is AppResult.Error -> {
                    when (val err = trafficResult.error) {
                        AppError.Forbidden -> trafficPermissionMissing = true
                        is AppError.ApiError -> trafficErrorMessage = err.message
                        is AppError.Unknown -> trafficErrorMessage = err.message
                        else -> Unit
                    }
                    null
                }
            }

            val zoneRules = buildList {
                addAll((cacheRulesDef.await() as? AppResult.Success)?.data.toZoneRuleItems("Cache"))
                addAll((redirectRulesDef.await() as? AppResult.Success)?.data.toZoneRuleItems("Redirect"))
                addAll((transformRulesDef.await() as? AppResult.Success)?.data.toZoneRuleItems("Transform"))
            }

            val dnsDrift = if (!dnsPermissionMissing && dnsRecords.isNotEmpty()) {
                computeAndPersistDnsDrift(auth.profileId, zone.id, dnsRecords)
            } else {
                null
            }

            AppResult.Success(
                ZoneDetail(
                    zone = zone,
                    sslMode = sslMode,
                    securityLevel = securityLevel,
                    alwaysUseHttps = alwaysUseHttps,
                    minTlsVersion = minTlsVersion,
                    developmentMode = developmentMode,
                    browserCheck = browserCheck,
                    tls13 = tls13,
                    dnssecStatus = dnssecStatus,
                    aiBotsProtection = botMgmt?.aiBotsProtection?.let { LogSanitizer.sanitize(it, 32) },
                    botFightMode = botMgmt?.fightMode,
                    rateLimitRulesCount = rateLimitRulesCount,
                    quickSettings = quickSettings,
                    workerRoutes = workerRoutes,
                    traffic24h = trafficSummary,
                    trafficPermissionMissing = trafficPermissionMissing,
                    trafficErrorMessage = trafficErrorMessage,
                    dnsRecords = dnsRecords,
                    dnsPermissionMissing = dnsPermissionMissing,
                    dnsDrift = dnsDrift,
                    certificatePacks = certificatePacks,
                    certificatesPermissionMissing = certsPermissionMissing,
                    zoneRules = zoneRules,
                    fetchedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun toggleDnsRecordProxy(
        zoneId: String,
        recordId: String,
        proxied: Boolean,
    ): AppResult<DnsRecordItem> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchDnsRecordProxy(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    recordId = recordId,
                    request = PatchDnsProxyRequestDto(proxied = proxied),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val dto = res.data
                AppResult.Success(
                    DnsRecordItem(
                        id = dto.id,
                        zoneId = zoneId,
                        type = LogSanitizer.sanitize(dto.type, 16),
                        name = LogSanitizer.sanitize(dto.name, 160),
                        content = LogSanitizer.sanitize(dto.content, 256),
                        proxied = dto.proxied,
                        proxiable = dto.proxiable,
                        ttl = dto.ttl,
                        priority = dto.priority,
                        comment = dto.comment?.let { LogSanitizer.sanitize(it, 160) },
                        modifiedOn = dto.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                    ),
                )
            }
        }
    }

    override suspend fun setZoneSecurityLevel(
        zoneId: String,
        level: String,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneSecurityLevel(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = level),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun setZoneAlwaysUseHttps(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val targetValue = if (enabled) "on" else "off"
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneAlwaysUseHttps(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = targetValue),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun setZoneMinTlsVersion(
        zoneId: String,
        minTlsVersion: String,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneMinTlsVersion(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = minTlsVersion),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun setZoneDevelopmentMode(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val targetValue = if (enabled) "on" else "off"
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneDevelopmentMode(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = targetValue),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun setZoneBrowserCheck(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneBrowserCheck(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = if (enabled) "on" else "off"),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun setZoneTls13(
        zoneId: String,
        enabled: Boolean,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneTls13(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PatchZoneSettingRequestDto(value = if (enabled) "on" else "off"),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun purgeZoneCache(zoneId: String): AppResult<Unit> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.purgeZoneCache(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PurgeCacheRequestDto(purgeEverything = true),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    override suspend fun purgeZoneCacheUrls(
        zoneId: String,
        urls: List<String>,
    ): AppResult<Unit> {
        val cleanUrls = urls.map { it.trim() }.filter { it.startsWith("https://", ignoreCase = true) }.take(30)
        if (cleanUrls.isEmpty()) {
            return AppResult.Error(AppError.Unknown("Provide at least one valid https:// URL."))
        }
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.purgeZoneCache(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = PurgeCacheRequestDto(purgeEverything = null, files = cleanUrls),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    override suspend fun setZoneToggleSetting(
        zoneId: String,
        settingId: String,
        enabled: Boolean,
    ): AppResult<String> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchZoneSetting(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    settingId = settingId,
                    request = PatchZoneSettingRequestDto(value = if (enabled) "on" else "off"),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(LogSanitizer.sanitize(res.data.value, 32))
        }
    }

    override suspend fun createDnsRecord(
        zoneId: String,
        type: String,
        name: String,
        content: String,
        ttl: Int,
        proxied: Boolean?,
        comment: String?,
    ): AppResult<DnsRecordItem> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.createDnsRecord(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = UpsertDnsRecordRequestDto(
                        type = type.trim().uppercase(),
                        name = name.trim(),
                        content = content.trim(),
                        ttl = ttl.coerceAtLeast(1),
                        proxied = proxied,
                        comment = comment?.trim()?.takeIf { it.isNotBlank() },
                    ),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(
                DnsRecordItem(
                    id = res.data.id,
                    zoneId = zoneId,
                    type = LogSanitizer.sanitize(res.data.type, 16),
                    name = LogSanitizer.sanitize(res.data.name, 160),
                    content = LogSanitizer.sanitize(res.data.content, 256),
                    proxied = res.data.proxied,
                    proxiable = res.data.proxiable,
                    ttl = res.data.ttl,
                    priority = res.data.priority,
                    comment = res.data.comment?.let { LogSanitizer.sanitize(it, 160) },
                    modifiedOn = res.data.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                ),
            )
        }
    }

    override suspend fun updateDnsRecord(
        zoneId: String,
        recordId: String,
        type: String,
        name: String,
        content: String,
        ttl: Int,
        proxied: Boolean?,
        comment: String?,
    ): AppResult<DnsRecordItem> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.updateDnsRecord(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    recordId = recordId,
                    request = UpsertDnsRecordRequestDto(
                        type = type.trim().uppercase(),
                        name = name.trim(),
                        content = content.trim(),
                        ttl = ttl.coerceAtLeast(1),
                        proxied = proxied,
                        comment = comment?.trim()?.takeIf { it.isNotBlank() },
                    ),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(
                DnsRecordItem(
                    id = res.data.id,
                    zoneId = zoneId,
                    type = LogSanitizer.sanitize(res.data.type, 16),
                    name = LogSanitizer.sanitize(res.data.name, 160),
                    content = LogSanitizer.sanitize(res.data.content, 256),
                    proxied = res.data.proxied,
                    proxiable = res.data.proxiable,
                    ttl = res.data.ttl,
                    priority = res.data.priority,
                    comment = res.data.comment?.let { LogSanitizer.sanitize(it, 160) },
                    modifiedOn = res.data.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                ),
            )
        }
    }

    override suspend fun deleteDnsRecord(
        zoneId: String,
        recordId: String,
    ): AppResult<Unit> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.deleteDnsRecord(auth.bearerHeader, zoneId, recordId)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    private suspend fun computeAndPersistDnsDrift(
        profileId: String,
        zoneId: String,
        records: List<DnsRecordItem>,
    ): DnsDriftSummary? {
        val driftKey = "dns_drift_$zoneId"
        val currentMap = records.associate { rec ->
            rec.id to "${rec.type}|${rec.name}|${rec.content}|${rec.proxied}|${rec.ttl}"
        }
        val previousJson = cacheSnapshotDao.get(profileId, driftKey)?.payloadJson
        cacheSnapshotDao.upsert(
            CacheSnapshotEntity(
                profileId = profileId,
                cacheKey = driftKey,
                payloadJson = json.encodeToString(currentMap),
                savedAtEpochMs = System.currentTimeMillis(),
            ),
        )
        if (previousJson.isNullOrBlank()) return null
        val prevMap = runCatching { json.decodeFromString<Map<String, String>>(previousJson) }.getOrNull()
            ?: return null

        val added = currentMap.keys - prevMap.keys
        val removed = prevMap.keys - currentMap.keys
        val modified = currentMap.keys.intersect(prevMap.keys).filter { currentMap[it] != prevMap[it] }
        if (added.isEmpty() && removed.isEmpty() && modified.isEmpty()) return null

        val descriptions = buildList {
            added.take(3).forEach { id ->
                val parts = currentMap[id].orEmpty().split('|')
                if (parts.size >= 2) add("+ ${parts[0]} ${parts[1]}")
            }
            modified.take(3).forEach { id ->
                val parts = currentMap[id].orEmpty().split('|')
                if (parts.size >= 2) add("~ ${parts[0]} ${parts[1]}")
            }
            removed.take(3).forEach { id ->
                val parts = prevMap[id].orEmpty().split('|')
                if (parts.size >= 2) add("- ${parts[0]} ${parts[1]}")
            }
        }
        return DnsDriftSummary(
            addedCount = added.size,
            removedCount = removed.size,
            modifiedCount = modified.size,
            changedDescriptions = descriptions,
        )
    }

    private fun RulesetDto?.toZoneRuleItems(phaseLabel: String): List<ZoneRuleItem> =
        this?.rules.orEmpty().map { r ->
            ZoneRuleItem(
                id = r.id,
                phaseLabel = phaseLabel,
                description = LogSanitizer.sanitize(r.description, 128).ifBlank { r.id },
                expression = LogSanitizer.sanitize(r.expression, 256),
                action = LogSanitizer.sanitize(r.action, 32),
                enabled = r.enabled,
            )
        }

    private fun aggregateTraffic(
        groups: List<HttpRequestGroupDto>,
        windowLabel: String,
    ): ZoneTrafficSummary {
        var s2xx = 0L
        var s3xx = 0L
        var s4xx = 0L
        var s5xx = 0L
        groups.forEach { g ->
            g.sum?.responseStatusMap.orEmpty().forEach { entry ->
                when (entry.edgeResponseStatus) {
                    in 200..299 -> s2xx += entry.requests
                    in 300..399 -> s3xx += entry.requests
                    in 400..499 -> s4xx += entry.requests
                    in 500..599 -> s5xx += entry.requests
                }
            }
        }
        val buckets = groups.reversed().takeLast(12).map { g ->
            val rawDim = g.dimensions?.datetime ?: g.dimensions?.date.orEmpty()
            val shortLabel = when {
                rawDim.length >= 13 && rawDim.contains('T') -> "${rawDim.substring(11, 13)}h"
                rawDim.length >= 10 -> rawDim.substring(5, 10)
                else -> rawDim
            }
            TrafficBucketPoint(
                label = shortLabel,
                requests = g.sum?.requests ?: 0L,
            )
        }
        return ZoneTrafficSummary(
            totalRequests = groups.sumOf { it.sum?.requests ?: 0L },
            cachedRequests = groups.sumOf { it.sum?.cachedRequests ?: 0L },
            totalBytes = groups.sumOf { it.sum?.bytes ?: 0L },
            cachedBytes = groups.sumOf { it.sum?.cachedBytes ?: 0L },
            threats = groups.sumOf { it.sum?.threats ?: 0L },
            pageViews = groups.sumOf { it.sum?.pageViews ?: 0L },
            encryptedRequests = groups.sumOf { it.sum?.encryptedRequests ?: 0L },
            windowLabel = windowLabel,
            status2xx = s2xx,
            status3xx = s3xx,
            status4xx = s4xx,
            status5xx = s5xx,
            buckets = buckets,
        )
    }

    private fun decodePaginatedZones(
        raw: String,
        pinnedIds: Set<String>,
        isFromCache: Boolean,
    ): PaginatedZones? = runCatching {
        json.decodeFromString<CloudflareResponseDto<List<ZoneDto>>>(raw)
            .toPaginatedZones(pinnedIds, isFromCache)
    }.getOrNull()

    private fun CloudflareResponseDto<List<ZoneDto>>.toPaginatedZones(
        pinnedIds: Set<String>,
        isFromCache: Boolean,
    ): PaginatedZones {
        val mapped = result.orEmpty()
            .map { dto ->
                CloudflareZone(
                    id = dto.id,
                    name = LogSanitizer.sanitize(dto.name),
                    status = LogSanitizer.sanitize(dto.status),
                    accountId = dto.account?.id.orEmpty(),
                    accountName = LogSanitizer.sanitize(dto.account?.name),
                    planName = LogSanitizer.sanitize(dto.plan?.name).ifBlank { "Free" },
                    nameServers = dto.nameServers.map { LogSanitizer.sanitize(it) },
                    paused = dto.paused,
                    isPinned = dto.id in pinnedIds,
                )
            }
            .sortedByDescending { it.isPinned }

        val info = resultInfo
        return PaginatedZones(
            zones = mapped,
            page = info?.page ?: 1,
            totalPages = (info?.totalPages ?: 1).coerceAtLeast(1),
            totalCount = info?.totalCount ?: mapped.size,
            isFromCache = isFromCache,
        )
    }

    companion object {
        private const val ZONES_TTL_MS = 3L * 60L * 1000L
        private val QUICK_TOGGLE_SETTINGS = listOf(
            "always_online",
            "brotli",
            "http3",
            "automatic_https_rewrites",
            "ipv6",
            "websockets",
        )
    }
}
