package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.model.AccessApplication
import com.cfpanel.android.core.model.AccessAuditLog
import com.cfpanel.android.core.model.AccessPolicy
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareTunnel
import com.cfpanel.android.core.model.GatewayBlockSummary
import com.cfpanel.android.core.model.GatewayRule
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.TunnelConfiguration
import com.cfpanel.android.core.model.TunnelConnectorInfo
import com.cfpanel.android.core.model.TunnelIngressRule
import com.cfpanel.android.core.model.TunnelOriginSettings
import com.cfpanel.android.core.model.TunnelPrivateRoute
import com.cfpanel.android.core.model.ZeroTrustDevice
import com.cfpanel.android.core.model.ZeroTrustOverview
import com.cfpanel.android.core.model.ZeroTrustUser
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareGraphQlQueries
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.TunnelOriginRequestDto
import com.cfpanel.android.core.network.safeCloudflareCall
import com.cfpanel.android.core.network.safeGraphQlCall
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

interface ZeroTrustRepository {
    suspend fun getOverview(
        accountId: String,
        timeRange: TimeRangeWindow,
        forceRefresh: Boolean = false,
    ): AppResult<ZeroTrustOverview>

    suspend fun getTunnelConfiguration(
        accountId: String,
        tunnelId: String,
    ): AppResult<TunnelConfiguration>

    suspend fun getAccessAppPolicies(
        accountId: String,
        appId: String,
    ): AppResult<List<AccessPolicy>>
}

@Serializable
private data class CachedZeroTrustOverview(
    val tunnels: List<CachedTunnel> = emptyList(),
    val tunnelsPermissionMissing: Boolean = false,
    val accessApps: List<CachedAccessApp> = emptyList(),
    val accessLogs: List<CachedAccessLog> = emptyList(),
    val accessPermissionMissing: Boolean = false,
    val gatewayDnsBlocked: Long = 0L,
    val gatewayDnsAllowed: Long = 0L,
    val gatewayHttpBlocked: Long = 0L,
    val gatewayHttpAllowed: Long = 0L,
    val gatewayDnsBreakdown: Map<String, Long> = emptyMap(),
    val gatewayHttpBreakdown: Map<String, Long> = emptyMap(),
    val gatewayRules: List<CachedGatewayRule> = emptyList(),
    val gatewayPermissionMissing: Boolean = false,
    val hasGatewayData: Boolean = false,
    val users: List<CachedZeroTrustUser> = emptyList(),
    val usersPermissionMissing: Boolean = false,
    val devices: List<CachedZeroTrustDevice> = emptyList(),
    val devicesPermissionMissing: Boolean = false,
)

@Serializable
private data class CachedTunnelConnector(
    val id: String,
    val coloName: String,
    val clientVersion: String,
    val originIp: String,
)

@Serializable
private data class CachedTunnel(
    val id: String,
    val name: String,
    val status: String,
    val createdAt: String? = null,
    val remoteConfig: Boolean = false,
    val activeConnections: Int = 0,
    val clientVersions: List<String> = emptyList(),
    val connectors: List<CachedTunnelConnector> = emptyList(),
)

@Serializable
private data class CachedAccessApp(
    val id: String,
    val name: String,
    val domain: String,
    val type: String,
    val aud: String? = null,
    val sessionDuration: String? = null,
    val appLauncherVisible: Boolean = true,
    val autoRedirectToIdentity: Boolean = false,
    val selfHostedDomains: List<String> = emptyList(),
)

@Serializable
private data class CachedAccessLog(
    val id: String,
    val appUid: String,
    val action: String,
    val allowed: Boolean,
    val userEmail: String,
    val ipAddress: String,
    val country: String,
    val createdAt: String,
)

@Serializable
private data class CachedGatewayRule(
    val id: String,
    val name: String,
    val description: String,
    val action: String,
    val enabled: Boolean,
    val precedence: Int,
    val filters: List<String> = emptyList(),
    val trafficExpression: String = "",
    val identityExpression: String = "",
    val devicePostureExpression: String = "",
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
private data class CachedZeroTrustUser(
    val id: String,
    val uid: String,
    val name: String,
    val email: String,
    val accessSeat: Boolean,
    val gatewaySeat: Boolean,
    val activeDeviceCount: Int,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val lastSuccessfulLogin: String? = null,
)

@Serializable
private data class CachedZeroTrustDevice(
    val id: String,
    val name: String,
    val deviceType: String,
    val warpVersion: String,
    val osVersion: String,
    val virtualIp: String,
    val macAddress: String,
    val serialNumber: String,
    val lastSeen: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val revokedAt: String? = null,
    val deleted: Boolean = false,
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
)

@Singleton
class DefaultZeroTrustRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val activeAuthProvider: ActiveAuthProvider,
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val json: Json,
) : ZeroTrustRepository {

    override suspend fun getOverview(
        accountId: String,
        timeRange: TimeRangeWindow,
        forceRefresh: Boolean,
    ): AppResult<ZeroTrustOverview> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        val cacheKey = "zt_${accountId}_${timeRange.name}"
        val cached = cacheSnapshotDao.get(auth.profileId, cacheKey)
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.savedAtEpochMs) < ZT_TTL_MS) {
            decodeCached(cached.payloadJson)?.let { return AppResult.Success(it) }
        }

        val until = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val since = until.minus(timeRange.hours, ChronoUnit.HOURS)

        val overview = coroutineScope {
            val tunnelsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listTunnels(auth.bearerHeader, accountId) }
            }
            val appsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listAccessApps(auth.bearerHeader, accountId) }
            }
            val logsDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listAccessAuditLogs(auth.bearerHeader, accountId) }
            }
            val gatewayDeferred = async {
                val query = CloudflareGraphQlQueries.gatewayAnalyticsQuery(
                    accountId = accountId,
                    sinceIso = since.toString(),
                    untilIso = until.toString(),
                )
                safeGraphQlCall { cloudflareApi.queryGatewayAnalytics(auth.bearerHeader, query) }
            }
            val gatewayRulesDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listGatewayRules(auth.bearerHeader, accountId) }
            }
            val usersDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listZeroTrustUsers(auth.bearerHeader, accountId) }
            }
            val devicesDeferred = async {
                safeCloudflareCall(json) { cloudflareApi.listZeroTrustDevices(auth.bearerHeader, accountId) }
            }

            val tunnelsRes = tunnelsDeferred.await()
            val appsRes = appsDeferred.await()
            val logsRes = logsDeferred.await()
            val gatewayRes = gatewayDeferred.await()
            val gatewayRulesRes = gatewayRulesDeferred.await()
            val usersRes = usersDeferred.await()
            val devicesRes = devicesDeferred.await()

            val allOffline = listOf(tunnelsRes, appsRes, logsRes, gatewayRes, gatewayRulesRes, usersRes, devicesRes)
                .all { it is AppResult.Error && it.error == AppError.NetworkUnavailable }
            if (allOffline) {
                if (cached != null) {
                    decodeCached(cached.payloadJson)?.let { return@coroutineScope AppResult.Success(it) }
                }
                return@coroutineScope AppResult.Error(AppError.NetworkUnavailable)
            }

            val tunnelsMissing = tunnelsRes is AppResult.Error && tunnelsRes.error == AppError.Forbidden
            val tunnels = if (tunnelsRes is AppResult.Success) {
                tunnelsRes.data.map { dto ->
                    CloudflareTunnel(
                        id = dto.id,
                        name = LogSanitizer.sanitize(dto.name),
                        status = LogSanitizer.sanitize(dto.status).ifBlank { "unknown" },
                        createdAt = dto.createdAt,
                        remoteConfig = dto.remoteConfig,
                        activeConnections = dto.connections.size,
                        clientVersions = dto.connections
                            .mapNotNull { it.clientVersion?.let { v -> LogSanitizer.sanitize(v, 32) } }
                            .distinct(),
                        connectors = dto.connections.map { c ->
                            TunnelConnectorInfo(
                                id = c.id,
                                coloName = LogSanitizer.sanitize(c.coloName, 16),
                                clientVersion = LogSanitizer.sanitize(c.clientVersion, 32),
                                originIp = LogSanitizer.sanitize(c.originIp, 64),
                            )
                        },
                    )
                }
            } else {
                emptyList()
            }

            val accessMissing = (appsRes is AppResult.Error && appsRes.error == AppError.Forbidden) &&
                (logsRes is AppResult.Error && logsRes.error == AppError.Forbidden)

            val apps = if (appsRes is AppResult.Success) {
                appsRes.data.map { dto ->
                    AccessApplication(
                        id = dto.id,
                        name = LogSanitizer.sanitize(dto.name),
                        domain = LogSanitizer.sanitize(dto.domain),
                        type = LogSanitizer.sanitize(dto.type),
                        aud = dto.aud?.let { LogSanitizer.sanitize(it, 96) },
                        sessionDuration = dto.sessionDuration?.let { LogSanitizer.sanitize(it, 32) },
                        appLauncherVisible = dto.appLauncherVisible,
                        autoRedirectToIdentity = dto.autoRedirectToIdentity,
                        selfHostedDomains = dto.selfHostedDomains.map { LogSanitizer.sanitize(it, 128) },
                    )
                }
            } else {
                emptyList()
            }

            val logs = if (logsRes is AppResult.Success) {
                logsRes.data.mapIndexed { idx, dto ->
                    AccessAuditLog(
                        id = dto.rayId.ifBlank { "log-$idx-${dto.createdAt}" },
                        appUid = dto.appUid,
                        action = LogSanitizer.sanitize(dto.action, 32),
                        allowed = dto.allowed,
                        userEmail = LogSanitizer.sanitize(dto.userEmail, 128),
                        ipAddress = LogSanitizer.sanitize(dto.ipAddress, 64),
                        country = LogSanitizer.sanitize(dto.country, 16),
                        createdAt = LogSanitizer.sanitize(dto.createdAt, 48),
                    )
                }
            } else {
                emptyList()
            }

            val gatewayRules = if (gatewayRulesRes is AppResult.Success) {
                gatewayRulesRes.data.map { dto ->
                    GatewayRule(
                        id = dto.id,
                        name = LogSanitizer.sanitize(dto.name, 128),
                        description = LogSanitizer.sanitize(dto.description, 160),
                        action = LogSanitizer.sanitize(dto.action, 32),
                        enabled = dto.enabled,
                        precedence = dto.precedence,
                        filters = dto.filters.map { LogSanitizer.sanitize(it, 32) },
                        trafficExpression = LogSanitizer.sanitize(dto.traffic, 256),
                        identityExpression = LogSanitizer.sanitize(dto.identity, 256),
                        devicePostureExpression = LogSanitizer.sanitize(dto.devicePosture, 256),
                        createdAt = dto.createdAt?.let { LogSanitizer.sanitize(it, 48) },
                        updatedAt = dto.updatedAt?.let { LogSanitizer.sanitize(it, 48) },
                    )
                }.sortedBy { it.precedence }
            } else {
                emptyList()
            }

            val usersMissing = usersRes is AppResult.Error && usersRes.error == AppError.Forbidden
            val users = if (usersRes is AppResult.Success) {
                usersRes.data.map { dto ->
                    ZeroTrustUser(
                        id = dto.id.ifBlank { dto.uid },
                        uid = LogSanitizer.sanitize(dto.uid, 64),
                        name = LogSanitizer.sanitize(dto.name, 128).ifBlank { LogSanitizer.sanitize(dto.email, 128) },
                        email = LogSanitizer.sanitize(dto.email, 128),
                        accessSeat = dto.accessSeat,
                        gatewaySeat = dto.gatewaySeat,
                        activeDeviceCount = dto.activeDeviceCount,
                        createdAt = dto.createdAt?.let { LogSanitizer.sanitize(it, 48) },
                        updatedAt = dto.updatedAt?.let { LogSanitizer.sanitize(it, 48) },
                        lastSuccessfulLogin = dto.lastSuccessfulLogin?.let { LogSanitizer.sanitize(it, 48) },
                    )
                }
            } else {
                emptyList()
            }

            val devicesMissing = devicesRes is AppResult.Error && devicesRes.error == AppError.Forbidden
            val devices = if (devicesRes is AppResult.Success) {
                devicesRes.data.filterNot { it.deleted }.map { dto ->
                    ZeroTrustDevice(
                        id = dto.id,
                        name = LogSanitizer.sanitize(dto.name, 128).ifBlank { dto.id },
                        deviceType = LogSanitizer.sanitize(dto.deviceType, 32),
                        warpVersion = LogSanitizer.sanitize(dto.version, 32),
                        osVersion = LogSanitizer.sanitize(dto.osVersion, 64),
                        virtualIp = LogSanitizer.sanitize(dto.ip, 64),
                        macAddress = LogSanitizer.sanitize(dto.macAddress, 32),
                        serialNumber = LogSanitizer.sanitize(dto.serialNumber, 64),
                        lastSeen = dto.lastSeen?.let { LogSanitizer.sanitize(it, 48) },
                        createdAt = dto.created?.let { LogSanitizer.sanitize(it, 48) },
                        updatedAt = dto.updated?.let { LogSanitizer.sanitize(it, 48) },
                        revokedAt = dto.revokedAt?.let { LogSanitizer.sanitize(it, 48) },
                        deleted = dto.deleted,
                        userId = dto.user?.id.orEmpty(),
                        userName = LogSanitizer.sanitize(dto.user?.name, 128),
                        userEmail = LogSanitizer.sanitize(dto.user?.email, 128),
                    )
                }
            } else {
                emptyList()
            }

            val gatewayMissing = (gatewayRes is AppResult.Error && gatewayRes.error == AppError.Forbidden) &&
                (gatewayRulesRes is AppResult.Error && gatewayRulesRes.error == AppError.Forbidden)

            val gatewaySummary = if (gatewayRes is AppResult.Success) {
                val accountNode = gatewayRes.data.viewer?.accounts?.firstOrNull()
                val dnsGroups = accountNode?.gatewayResolverQueriesAdaptiveGroups.orEmpty()
                val httpGroups = accountNode?.gatewayL7RequestsAdaptiveGroups.orEmpty()

                val dnsBreakdown = dnsGroups.associate {
                    LogSanitizer.sanitize(it.dimensions?.resolverDecision, 32).ifBlank { "other" } to it.count
                }
                val httpBreakdown = httpGroups.associate {
                    LogSanitizer.sanitize(it.dimensions?.action, 32).ifBlank { "other" } to it.count
                }

                val dnsBlocked = dnsBreakdown.entries
                    .filter { it.key.contains("block", ignoreCase = true) || it.key.contains("override", ignoreCase = true) }
                    .sumOf { it.value }
                val dnsAllowed = dnsBreakdown.values.sum() - dnsBlocked

                val httpBlocked = httpBreakdown.entries
                    .filter { it.key.contains("block", ignoreCase = true) || it.key.contains("isolate", ignoreCase = true) }
                    .sumOf { it.value }
                val httpAllowed = httpBreakdown.values.sum() - httpBlocked

                GatewayBlockSummary(
                    dnsBlockedCount = dnsBlocked,
                    dnsAllowedCount = dnsAllowed.coerceAtLeast(0L),
                    httpBlockedCount = httpBlocked,
                    httpAllowedCount = httpAllowed.coerceAtLeast(0L),
                    dnsActionBreakdown = dnsBreakdown,
                    httpActionBreakdown = httpBreakdown,
                )
            } else {
                null
            }

            AppResult.Success(
                ZeroTrustOverview(
                    tunnels = tunnels,
                    tunnelsPermissionMissing = tunnelsMissing,
                    accessApps = apps,
                    accessLogs = logs,
                    accessPermissionMissing = accessMissing,
                    gatewaySummary = gatewaySummary,
                    gatewayRules = gatewayRules,
                    gatewayPermissionMissing = gatewayMissing,
                    users = users,
                    usersPermissionMissing = usersMissing,
                    devices = devices,
                    devicesPermissionMissing = devicesMissing,
                    isFromCache = false,
                ),
            )
        }

        if (overview is AppResult.Success && !overview.data.isFromCache) {
            val data = overview.data
            val payload = CachedZeroTrustOverview(
                tunnels = data.tunnels.map { t ->
                    CachedTunnel(
                        id = t.id,
                        name = t.name,
                        status = t.status,
                        createdAt = t.createdAt,
                        remoteConfig = t.remoteConfig,
                        activeConnections = t.activeConnections,
                        clientVersions = t.clientVersions,
                        connectors = t.connectors.map { c ->
                            CachedTunnelConnector(c.id, c.coloName, c.clientVersion, c.originIp)
                        },
                    )
                },
                tunnelsPermissionMissing = data.tunnelsPermissionMissing,
                accessApps = data.accessApps.map { a ->
                    CachedAccessApp(
                        id = a.id,
                        name = a.name,
                        domain = a.domain,
                        type = a.type,
                        aud = a.aud,
                        sessionDuration = a.sessionDuration,
                        appLauncherVisible = a.appLauncherVisible,
                        autoRedirectToIdentity = a.autoRedirectToIdentity,
                        selfHostedDomains = a.selfHostedDomains,
                    )
                },
                accessLogs = data.accessLogs.map {
                    CachedAccessLog(it.id, it.appUid, it.action, it.allowed, it.userEmail, it.ipAddress, it.country, it.createdAt)
                },
                accessPermissionMissing = data.accessPermissionMissing,
                gatewayDnsBlocked = data.gatewaySummary?.dnsBlockedCount ?: 0L,
                gatewayDnsAllowed = data.gatewaySummary?.dnsAllowedCount ?: 0L,
                gatewayHttpBlocked = data.gatewaySummary?.httpBlockedCount ?: 0L,
                gatewayHttpAllowed = data.gatewaySummary?.httpAllowedCount ?: 0L,
                gatewayDnsBreakdown = data.gatewaySummary?.dnsActionBreakdown.orEmpty(),
                gatewayHttpBreakdown = data.gatewaySummary?.httpActionBreakdown.orEmpty(),
                gatewayRules = data.gatewayRules.map { r ->
                    CachedGatewayRule(
                        r.id, r.name, r.description, r.action, r.enabled, r.precedence,
                        r.filters, r.trafficExpression, r.identityExpression, r.devicePostureExpression,
                        r.createdAt, r.updatedAt,
                    )
                },
                gatewayPermissionMissing = data.gatewayPermissionMissing,
                hasGatewayData = data.gatewaySummary != null,
                users = data.users.map { u ->
                    CachedZeroTrustUser(
                        u.id, u.uid, u.name, u.email, u.accessSeat, u.gatewaySeat,
                        u.activeDeviceCount, u.createdAt, u.updatedAt, u.lastSuccessfulLogin,
                    )
                },
                usersPermissionMissing = data.usersPermissionMissing,
                devices = data.devices.map { d ->
                    CachedZeroTrustDevice(
                        d.id, d.name, d.deviceType, d.warpVersion, d.osVersion, d.virtualIp,
                        d.macAddress, d.serialNumber, d.lastSeen, d.createdAt, d.updatedAt,
                        d.revokedAt, d.deleted, d.userId, d.userName, d.userEmail,
                    )
                },
                devicesPermissionMissing = data.devicesPermissionMissing,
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

    override suspend fun getTunnelConfiguration(
        accountId: String,
        tunnelId: String,
    ): AppResult<TunnelConfiguration> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return coroutineScope {
            val configDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getTunnelConfiguration(auth.bearerHeader, accountId, tunnelId)
                }
            }
            val routesDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.listTunnelPrivateRoutes(auth.bearerHeader, accountId, tunnelId)
                }
            }

            val configRes = configDef.await()
            val routesRes = routesDef.await()
            val privateRoutes = (routesRes as? AppResult.Success)?.data.orEmpty().map { r ->
                TunnelPrivateRoute(
                    id = r.id,
                    network = LogSanitizer.sanitize(r.network, 64),
                    comment = LogSanitizer.sanitize(r.comment, 160),
                    virtualNetworkId = LogSanitizer.sanitize(r.virtualNetworkId, 64),
                )
            }

            when (configRes) {
                is AppResult.Error -> {
                    if (privateRoutes.isNotEmpty()) {
                        AppResult.Success(
                            TunnelConfiguration(
                                tunnelId = tunnelId,
                                version = 0,
                                privateRoutes = privateRoutes,
                            ),
                        )
                    } else {
                        configRes
                    }
                }
                is AppResult.Success -> {
                    val dto = configRes.data
                    AppResult.Success(
                        TunnelConfiguration(
                            tunnelId = dto.tunnelId.ifBlank { tunnelId },
                            version = dto.version,
                            createdAt = dto.createdAt?.let { LogSanitizer.sanitize(it, 48) },
                            warpRoutingEnabled = dto.config?.warpRouting?.enabled ?: false,
                            defaultOriginSettings = dto.config?.originRequest?.toDomain(),
                            ingressRules = dto.config?.ingress.orEmpty().map { rule ->
                                TunnelIngressRule(
                                    hostname = rule.hostname?.let { LogSanitizer.sanitize(it, 128) },
                                    path = rule.path?.let { LogSanitizer.sanitize(it, 128) },
                                    service = LogSanitizer.sanitize(rule.service, 160),
                                    originSettings = rule.originRequest?.toDomain(),
                                )
                            },
                            privateRoutes = privateRoutes,
                        ),
                    )
                }
            }
        }
    }

    private fun TunnelOriginRequestDto.toDomain(): TunnelOriginSettings? {
        val settings = TunnelOriginSettings(
            noTlsVerify = noTLSVerify,
            httpHostHeader = httpHostHeader?.let { LogSanitizer.sanitize(it, 128) },
            originServerName = originServerName?.let { LogSanitizer.sanitize(it, 128) },
            http2Origin = http2Origin,
            disableChunkedEncoding = disableChunkedEncoding,
            noHappyEyeballs = noHappyEyeballs,
            connectTimeout = connectTimeout?.toCleanScalar(),
            tlsTimeout = tlsTimeout?.toCleanScalar(),
            tcpKeepAlive = tcpKeepAlive?.toCleanScalar(),
            keepAliveTimeout = keepAliveTimeout?.toCleanScalar(),
            keepAliveConnections = keepAliveConnections,
            proxyType = proxyType?.let { LogSanitizer.sanitize(it, 32) },
            proxyAddress = proxyAddress?.let { LogSanitizer.sanitize(it, 128) },
            proxyPort = proxyPort,
            caPool = caPool?.let { LogSanitizer.sanitize(it, 128) },
            accessRequired = access?.required,
            accessTeamName = access?.teamName?.let { LogSanitizer.sanitize(it, 64) },
            accessAudTags = access?.audTag.orEmpty().map { LogSanitizer.sanitize(it, 96) },
        )
        return settings.takeIf { it.toDisplayPairs().isNotEmpty() }
    }

    private fun JsonElement.toCleanScalar(): String? =
        LogSanitizer.sanitize(toString().replace("\"", ""), 32).takeIf { it.isNotBlank() && it != "null" }

    override suspend fun getAccessAppPolicies(
        accountId: String,
        appId: String,
    ): AppResult<List<AccessPolicy>> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.listAccessAppPolicies(auth.bearerHeader, accountId, appId)
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val policies = res.data.map { dto ->
                    AccessPolicy(
                        id = dto.id,
                        name = LogSanitizer.sanitize(dto.name, 128),
                        decision = LogSanitizer.sanitize(dto.decision, 32),
                        precedence = dto.precedence,
                        includeSummary = dto.include.map(::summarizePolicyRule),
                        excludeSummary = dto.exclude.map(::summarizePolicyRule),
                        requireSummary = dto.require.map(::summarizePolicyRule),
                    )
                }.sortedBy { it.precedence }
                AppResult.Success(policies)
            }
        }
    }

    private fun summarizePolicyRule(element: JsonElement): String {
        if (element is JsonObject && element.isNotEmpty()) {
            val entries = element.entries.map { (key, value) ->
                val cleanVal = LogSanitizer.sanitize(value.toString().replace("\"", ""), 120)
                "$key: $cleanVal"
            }
            return entries.joinToString(", ")
        }
        return LogSanitizer.sanitize(element.toString(), 120)
    }

    private fun decodeCached(raw: String): ZeroTrustOverview? = runCatching {
        val c = json.decodeFromString<CachedZeroTrustOverview>(raw)
        ZeroTrustOverview(
            tunnels = c.tunnels.map { t ->
                CloudflareTunnel(
                    id = t.id,
                    name = t.name,
                    status = t.status,
                    createdAt = t.createdAt,
                    remoteConfig = t.remoteConfig,
                    activeConnections = t.activeConnections,
                    clientVersions = t.clientVersions,
                    connectors = t.connectors.map { cn ->
                        TunnelConnectorInfo(cn.id, cn.coloName, cn.clientVersion, cn.originIp)
                    },
                )
            },
            tunnelsPermissionMissing = c.tunnelsPermissionMissing,
            accessApps = c.accessApps.map { a ->
                AccessApplication(
                    id = a.id,
                    name = a.name,
                    domain = a.domain,
                    type = a.type,
                    aud = a.aud,
                    sessionDuration = a.sessionDuration,
                    appLauncherVisible = a.appLauncherVisible,
                    autoRedirectToIdentity = a.autoRedirectToIdentity,
                    selfHostedDomains = a.selfHostedDomains,
                )
            },
            accessLogs = c.accessLogs.map {
                AccessAuditLog(it.id, it.appUid, it.action, it.allowed, it.userEmail, it.ipAddress, it.country, it.createdAt)
            },
            accessPermissionMissing = c.accessPermissionMissing,
            gatewaySummary = if (c.hasGatewayData) {
                GatewayBlockSummary(
                    dnsBlockedCount = c.gatewayDnsBlocked,
                    dnsAllowedCount = c.gatewayDnsAllowed,
                    httpBlockedCount = c.gatewayHttpBlocked,
                    httpAllowedCount = c.gatewayHttpAllowed,
                    dnsActionBreakdown = c.gatewayDnsBreakdown,
                    httpActionBreakdown = c.gatewayHttpBreakdown,
                )
            } else {
                null
            },
            gatewayRules = c.gatewayRules.map { r ->
                GatewayRule(
                    r.id, r.name, r.description, r.action, r.enabled, r.precedence,
                    r.filters, r.trafficExpression, r.identityExpression, r.devicePostureExpression,
                    r.createdAt, r.updatedAt,
                )
            },
            gatewayPermissionMissing = c.gatewayPermissionMissing,
            users = c.users.map { u ->
                ZeroTrustUser(
                    u.id, u.uid, u.name, u.email, u.accessSeat, u.gatewaySeat,
                    u.activeDeviceCount, u.createdAt, u.updatedAt, u.lastSuccessfulLogin,
                )
            },
            usersPermissionMissing = c.usersPermissionMissing,
            devices = c.devices.map { d ->
                ZeroTrustDevice(
                    d.id, d.name, d.deviceType, d.warpVersion, d.osVersion, d.virtualIp,
                    d.macAddress, d.serialNumber, d.lastSeen, d.createdAt, d.updatedAt,
                    d.revokedAt, d.deleted, d.userId, d.userName, d.userEmail,
                )
            },
            devicesPermissionMissing = c.devicesPermissionMissing,
            isFromCache = true,
        )
    }.getOrNull()

    companion object {
        private const val ZT_TTL_MS = 2L * 60L * 1000L
    }
}
