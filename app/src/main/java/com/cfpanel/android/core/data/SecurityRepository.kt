package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.FirewallConfigOverview
import com.cfpanel.android.core.model.FirewallEvent
import com.cfpanel.android.core.model.FirewallRuleItem
import com.cfpanel.android.core.model.FirewallSummary
import com.cfpanel.android.core.model.FirewallTimeBucket
import com.cfpanel.android.core.model.IpAccessRuleItem
import com.cfpanel.android.core.model.OriginMetric
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.WafProtectionHighlights
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareGraphQlQueries
import com.cfpanel.android.core.network.CreateIpAccessRuleConfigDto
import com.cfpanel.android.core.network.CreateIpAccessRuleRequestDto
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.PatchRulesetRuleRequestDto
import com.cfpanel.android.core.network.RulesetDto
import com.cfpanel.android.core.network.safeCloudflareCall
import com.cfpanel.android.core.network.safeGraphQlCall
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

interface SecurityRepository {
    suspend fun getFirewallSummary(
        zones: List<CloudflareZone>,
        selectedZoneId: String?,
        timeRange: TimeRangeWindow,
        forceRefresh: Boolean = false,
    ): AppResult<FirewallSummary>

    suspend fun getZoneFirewallConfig(
        zone: CloudflareZone,
    ): AppResult<FirewallConfigOverview>

    suspend fun setFirewallRuleEnabled(
        zoneId: String,
        rule: FirewallRuleItem,
        enabled: Boolean,
    ): AppResult<Unit>

    suspend fun createIpAccessBlockRule(
        zoneId: String,
        ipAddress: String,
        notes: String = "Blocked from CF Panel",
    ): AppResult<Unit>
}

@Serializable
private data class CachedFirewallSnapshot(
    val events: List<CachedFirewallEvent> = emptyList(),
    val aggregatedActionCounts: Map<String, Long> = emptyMap(),
    val aggregatedCountryCounts: Map<String, Long> = emptyMap(),
)

@Serializable
private data class CachedFirewallEvent(
    val rayId: String,
    val datetime: String,
    val action: String,
    val source: String,
    val ruleId: String,
    val clientIp: String,
    val clientAsn: String,
    val clientAsnDescription: String = "",
    val clientCountryName: String,
    val clientRequestHost: String = "",
    val clientRequestPath: String,
    val clientRequestHttpMethodName: String,
    val userAgent: String,
    val zoneId: String,
    val zoneName: String,
)

@Singleton
class DefaultSecurityRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val activeAuthProvider: ActiveAuthProvider,
    private val cacheSnapshotDao: CacheSnapshotDao,
    private val json: Json,
) : SecurityRepository {

    override suspend fun getFirewallSummary(
        zones: List<CloudflareZone>,
        selectedZoneId: String?,
        timeRange: TimeRangeWindow,
        forceRefresh: Boolean,
    ): AppResult<FirewallSummary> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        val targetZones = if (!selectedZoneId.isNullOrBlank()) {
            zones.filter { it.id == selectedZoneId }
        } else {
            zones.take(MAX_GLOBAL_ZONES)
        }

        if (targetZones.isEmpty()) {
            return AppResult.Success(
                FirewallSummary(
                    events = emptyList(),
                    buckets = emptyList(),
                    totalCount = 0L,
                    topCountries = emptyList(),
                    actionCounts = emptyMap(),
                ),
            )
        }

        val cacheKey = "waf_${selectedZoneId ?: "global"}_${timeRange.name}"
        val cached = cacheSnapshotDao.get(auth.profileId, cacheKey)
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.savedAtEpochMs) < WAF_TTL_MS) {
            decodeCachedSummary(cached.payloadJson, timeRange = timeRange, isFromCache = true)?.let {
                return AppResult.Success(it)
            }
        }

        val until = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val since = until.minus(timeRange.hours, ChronoUnit.HOURS)
        val perZoneLimit = resolveEventLimit(timeRange, singleZone = targetZones.size == 1)

        val perZoneResults = coroutineScope {
            targetZones.map { zone ->
                async {
                    val request = CloudflareGraphQlQueries.firewallEventsQuery(
                        zoneId = zone.id,
                        sinceIso = since.toString(),
                        untilIso = until.toString(),
                        limit = perZoneLimit,
                    )
                    val eventsResult = safeGraphQlCall {
                        cloudflareApi.queryFirewallEvents(auth.bearerHeader, request)
                    }
                    // firewallEventsAdaptiveGroups requires Pro+ plans; query best-effort only on non-Free zones
                    val groupsResult = if (
                        eventsResult is AppResult.Success &&
                        !zone.planName.contains("free", ignoreCase = true)
                    ) {
                        val groupsReq = CloudflareGraphQlQueries.firewallEventsGroupsQuery(
                            zoneId = zone.id,
                            sinceIso = since.toString(),
                            untilIso = until.toString(),
                        )
                        safeGraphQlCall {
                            cloudflareApi.queryFirewallEvents(auth.bearerHeader, groupsReq)
                        } as? AppResult.Success
                    } else {
                        null
                    }
                    Triple(zone, eventsResult, groupsResult)
                }
            }.awaitAll()
        }

        val firstError = perZoneResults.map { it.second }.filterIsInstance<AppResult.Error>().firstOrNull()
        val collected = mutableListOf<FirewallEvent>()
        val aggregatedActions = linkedMapOf<String, Long>()
        val aggregatedCountries = linkedMapOf<String, Long>()
        var anySuccess = false

        for ((zone, result, groupsResult) in perZoneResults) {
            if (result is AppResult.Success) {
                anySuccess = true
                val zoneNode = result.data.viewer?.zones?.firstOrNull()
                val nodes = zoneNode?.firewallEventsAdaptive.orEmpty()
                nodes.forEach { node ->
                    collected.add(
                        FirewallEvent(
                            rayId = LogSanitizer.sanitize(node.rayName, 64),
                            datetime = LogSanitizer.sanitize(node.datetime, 48),
                            action = LogSanitizer.sanitize(node.action, 32).ifBlank { "unknown" },
                            source = LogSanitizer.sanitize(node.source, 48).ifBlank { "unknown" },
                            ruleId = LogSanitizer.sanitize(node.ruleId, 64),
                            clientIp = LogSanitizer.sanitize(node.clientIP, 64),
                            clientAsn = LogSanitizer.sanitize(node.clientAsn, 32),
                            clientAsnDescription = LogSanitizer.sanitize(node.clientASNDescription, 80),
                            clientCountryName = LogSanitizer.sanitize(node.clientCountryName, 16).ifBlank { "--" },
                            clientRequestHost = LogSanitizer.sanitize(node.clientRequestHTTPHost, 128),
                            clientRequestPath = LogSanitizer.sanitize(node.clientRequestPath, 256),
                            clientRequestHttpMethodName = LogSanitizer.sanitize(node.clientRequestHTTPMethodName, 16),
                            userAgent = LogSanitizer.sanitize(node.userAgent, 256),
                            zoneId = zone.id,
                            zoneName = zone.name,
                        ),
                    )
                }
                val groupsNode = groupsResult?.data?.viewer?.zones?.firstOrNull()
                val zoneActionGroups = groupsNode?.actionGroups.orEmpty()
                if (zoneActionGroups.isNotEmpty()) {
                    zoneActionGroups.forEach { group ->
                        val actionKey = LogSanitizer.sanitize(group.dimensions?.action, 32).ifBlank { "unknown" }
                        if (group.count > 0L) {
                            aggregatedActions[actionKey] = (aggregatedActions[actionKey] ?: 0L) + group.count
                        }
                    }
                } else {
                    nodes.forEach { node ->
                        val actionKey = LogSanitizer.sanitize(node.action, 32).ifBlank { "unknown" }
                        aggregatedActions[actionKey] = (aggregatedActions[actionKey] ?: 0L) + 1L
                    }
                }
                val zoneCountryGroups = groupsNode?.countryGroups.orEmpty()
                if (zoneCountryGroups.isNotEmpty()) {
                    zoneCountryGroups.forEach { group ->
                        val countryKey = LogSanitizer.sanitize(group.dimensions?.clientCountryName, 16).ifBlank { "--" }
                        if (group.count > 0L) {
                            aggregatedCountries[countryKey] = (aggregatedCountries[countryKey] ?: 0L) + group.count
                        }
                    }
                } else {
                    nodes.forEach { node ->
                        val countryKey = LogSanitizer.sanitize(node.clientCountryName, 16).ifBlank { "--" }
                        aggregatedCountries[countryKey] = (aggregatedCountries[countryKey] ?: 0L) + 1L
                    }
                }
            }
        }

        if (!anySuccess && firstError != null) {
            if (firstError.error == AppError.NetworkUnavailable && cached != null) {
                decodeCachedSummary(cached.payloadJson, timeRange = timeRange, isFromCache = true)?.let {
                    return AppResult.Success(it)
                }
            }
            return firstError
        }

        val sortedEvents = collected.sortedByDescending { it.datetime }
        val cachedRecords = sortedEvents.map {
            CachedFirewallEvent(
                rayId = it.rayId,
                datetime = it.datetime,
                action = it.action,
                source = it.source,
                ruleId = it.ruleId,
                clientIp = it.clientIp,
                clientAsn = it.clientAsn,
                clientAsnDescription = it.clientAsnDescription,
                clientCountryName = it.clientCountryName,
                clientRequestHost = it.clientRequestHost,
                clientRequestPath = it.clientRequestPath,
                clientRequestHttpMethodName = it.clientRequestHttpMethodName,
                userAgent = it.userAgent,
                zoneId = it.zoneId,
                zoneName = it.zoneName,
            )
        }
        val snapshot = CachedFirewallSnapshot(
            events = cachedRecords,
            aggregatedActionCounts = aggregatedActions,
            aggregatedCountryCounts = aggregatedCountries,
        )
        cacheSnapshotDao.upsert(
            CacheSnapshotEntity(
                profileId = auth.profileId,
                cacheKey = cacheKey,
                payloadJson = json.encodeToString(snapshot),
                savedAtEpochMs = now,
            ),
        )

        return AppResult.Success(
            buildSummary(
                events = sortedEvents,
                timeRange = timeRange,
                isFromCache = false,
                aggregatedActionCounts = aggregatedActions,
                aggregatedCountryCounts = aggregatedCountries,
            ),
        )
    }

    override suspend fun getZoneFirewallConfig(zone: CloudflareZone): AppResult<FirewallConfigOverview> {
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }

        return coroutineScope {
            val secLevelDef = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneSecurityLevel(auth.bearerHeader, zone.id) }
            }
            val sslDef = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneSslSetting(auth.bearerHeader, zone.id) }
            }
            val httpsDef = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneAlwaysUseHttps(auth.bearerHeader, zone.id) }
            }
            val tlsDef = async {
                safeCloudflareCall(json) { cloudflareApi.getZoneMinTlsVersion(auth.bearerHeader, zone.id) }
            }
            val customWafDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_request_firewall_custom")
                }
            }
            val rateLimitDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_ratelimit")
                }
            }
            val managedDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.getZonePhaseRuleset(auth.bearerHeader, zone.id, "http_request_firewall_managed")
                }
            }
            val ipAccessDef = async {
                safeCloudflareCall(json) {
                    cloudflareApi.listZoneIpAccessRules(auth.bearerHeader, zone.id)
                }
            }

            val customRes = customWafDef.await()
            val rateRes = rateLimitDef.await()
            val managedRes = managedDef.await()
            val ipRes = ipAccessDef.await()

            val allForbidden = listOf(customRes, rateRes, managedRes, ipRes)
                .all { it is AppResult.Error && it.error == AppError.Forbidden }

            AppResult.Success(
                FirewallConfigOverview(
                    zoneId = zone.id,
                    zoneName = zone.name,
                    securityLevel = (secLevelDef.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) },
                    sslMode = (sslDef.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) },
                    alwaysUseHttps = (httpsDef.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) },
                    minTlsVersion = (tlsDef.await() as? AppResult.Success)?.data?.value?.let { LogSanitizer.sanitize(it) },
                    customWafRules = (customRes as? AppResult.Success)?.data.toRuleItems("Custom WAF"),
                    rateLimitRules = (rateRes as? AppResult.Success)?.data.toRuleItems("Rate Limiting"),
                    managedRules = (managedRes as? AppResult.Success)?.data.toRuleItems("Managed Ruleset"),
                    ipAccessRules = (ipRes as? AppResult.Success)?.data.orEmpty().map { dto ->
                        IpAccessRuleItem(
                            id = dto.id,
                            mode = LogSanitizer.sanitize(dto.mode, 32),
                            target = LogSanitizer.sanitize(dto.configuration?.target, 32),
                            value = LogSanitizer.sanitize(dto.configuration?.value, 128),
                            notes = LogSanitizer.sanitize(dto.notes, 160),
                            createdOn = dto.createdOn?.let { LogSanitizer.sanitize(it, 48) },
                            modifiedOn = dto.modifiedOn?.let { LogSanitizer.sanitize(it, 48) },
                        )
                    },
                    permissionMissing = allForbidden,
                ),
            )
        }
    }

    override suspend fun setFirewallRuleEnabled(
        zoneId: String,
        rule: FirewallRuleItem,
        enabled: Boolean,
    ): AppResult<Unit> {
        if (rule.rulesetId.isBlank()) {
            return AppResult.Error(AppError.Unknown("Ruleset ID unavailable for this rule."))
        }
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val rulesetRes = safeCloudflareCall(json) {
            cloudflareApi.getZoneRuleset(
                authorization = auth.bearerHeader,
                zoneId = zoneId,
                rulesetId = rule.rulesetId,
            )
        }
        if (rulesetRes is AppResult.Error) {
            return rulesetRes
        }
        val rawRule = (rulesetRes as AppResult.Success).data.rules.firstOrNull { it.id == rule.id }
            ?: return AppResult.Error(AppError.Unknown("Firewall rule not found in ruleset."))

        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.patchRulesetRule(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    rulesetId = rule.rulesetId,
                    ruleId = rawRule.id,
                    request = PatchRulesetRuleRequestDto(
                        action = rawRule.action,
                        expression = rawRule.expression,
                        description = rawRule.description,
                        enabled = enabled,
                        ref = rawRule.ref.takeIf { it.isNotBlank() },
                        actionParameters = rawRule.actionParameters,
                        ratelimit = rawRule.ratelimit,
                        logging = rawRule.logging,
                    ),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    override suspend fun createIpAccessBlockRule(
        zoneId: String,
        ipAddress: String,
        notes: String,
    ): AppResult<Unit> {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) {
            return AppResult.Error(AppError.Unknown("IP address is blank."))
        }
        val auth = when (val authResult = activeAuthProvider.getActiveAuth()) {
            is AppResult.Error -> return authResult
            is AppResult.Success -> authResult.data
        }
        val target = if (cleanIp.contains(':')) "ip6" else "ip"
        return when (
            val res = safeCloudflareCall(json) {
                cloudflareApi.createZoneIpAccessRule(
                    authorization = auth.bearerHeader,
                    zoneId = zoneId,
                    request = CreateIpAccessRuleRequestDto(
                        mode = "block",
                        configuration = CreateIpAccessRuleConfigDto(
                            target = target,
                            value = cleanIp,
                        ),
                        notes = LogSanitizer.sanitize(notes, 120),
                    ),
                )
            }
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(Unit)
        }
    }

    private fun RulesetDto?.toRuleItems(phaseLabel: String): List<FirewallRuleItem> {
        val rsId = this?.id.orEmpty()
        return this?.rules.orEmpty().map { r ->
            FirewallRuleItem(
                id = r.id,
                rulesetId = rsId,
                ref = LogSanitizer.sanitize(r.ref, 64),
                phaseLabel = phaseLabel,
                description = LogSanitizer.sanitize(r.description, 128).ifBlank { r.id },
                expression = LogSanitizer.sanitize(r.expression, 256),
                action = LogSanitizer.sanitize(r.action, 32),
                enabled = r.enabled,
                lastUpdated = r.lastUpdated?.let { LogSanitizer.sanitize(it, 48) },
                loggingEnabled = r.logging?.enabled,
                rateLimitRequests = r.ratelimit?.requestsPerPeriod?.takeIf { it > 0 },
                rateLimitPeriodSeconds = r.ratelimit?.period?.takeIf { it > 0 },
                rateLimitMitigationTimeoutSeconds = r.ratelimit?.mitigationTimeout?.takeIf { it > 0 },
                rateLimitCharacteristics = r.ratelimit?.characteristics.orEmpty().map { LogSanitizer.sanitize(it, 64) },
            )
        }
    }

    private fun resolveEventLimit(timeRange: TimeRangeWindow, singleZone: Boolean): Int = when (timeRange) {
        TimeRangeWindow.ONE_HOUR -> if (singleZone) 150 else 60
        TimeRangeWindow.SIX_HOURS -> if (singleZone) 250 else 90
        TimeRangeWindow.TWENTY_FOUR_HOURS -> if (singleZone) 400 else 150
        TimeRangeWindow.SEVEN_DAYS -> if (singleZone) 800 else 250
    }

    private fun decodeCachedSummary(
        raw: String,
        timeRange: TimeRangeWindow,
        isFromCache: Boolean,
    ): FirewallSummary? = runCatching {
        val snapshot = runCatching { json.decodeFromString<CachedFirewallSnapshot>(raw) }.getOrNull()
            ?: CachedFirewallSnapshot(events = json.decodeFromString<List<CachedFirewallEvent>>(raw))
        val events = snapshot.events.map {
            FirewallEvent(
                rayId = it.rayId,
                datetime = it.datetime,
                action = it.action,
                source = it.source,
                ruleId = it.ruleId,
                clientIp = it.clientIp,
                clientAsn = it.clientAsn,
                clientAsnDescription = it.clientAsnDescription,
                clientCountryName = it.clientCountryName,
                clientRequestHost = it.clientRequestHost,
                clientRequestPath = it.clientRequestPath,
                clientRequestHttpMethodName = it.clientRequestHttpMethodName,
                userAgent = it.userAgent,
                zoneId = it.zoneId,
                zoneName = it.zoneName,
            )
        }
        buildSummary(
            events = events,
            timeRange = timeRange,
            isFromCache = isFromCache,
            aggregatedActionCounts = snapshot.aggregatedActionCounts,
            aggregatedCountryCounts = snapshot.aggregatedCountryCounts,
        )
    }.getOrNull()

    private fun buildSummary(
        events: List<FirewallEvent>,
        timeRange: TimeRangeWindow,
        isFromCache: Boolean,
        aggregatedActionCounts: Map<String, Long> = emptyMap(),
        aggregatedCountryCounts: Map<String, Long> = emptyMap(),
    ): FirewallSummary {
        val actionCounts = if (aggregatedActionCounts.isNotEmpty()) {
            aggregatedActionCounts
        } else {
            events.groupingBy { it.action }.eachCount().mapValues { it.value.toLong() }
        }
        val topCountries = if (aggregatedCountryCounts.isNotEmpty()) {
            aggregatedCountryCounts
                .entries
                .sortedByDescending { it.value }
                .take(15)
                .map { it.key to it.value }
        } else {
            events
                .groupingBy { it.clientCountryName }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(15)
                .map { it.key to it.value.toLong() }
        }

        val buckets = events
            .groupingBy { event ->
                if (timeRange == TimeRangeWindow.SEVEN_DAYS && event.datetime.length >= 10) {
                    event.datetime.substring(5, 10)
                } else if (event.datetime.length >= 13) {
                    event.datetime.substring(11, 13) + "h"
                } else {
                    "now"
                }
            }
            .eachCount()
            .entries
            .take(8)
            .map { FirewallTimeBucket(label = it.key, count = it.value.toLong()) }
            .reversed()

        // Origin analysis focused on mitigated / blocked traffic (falls back to all events if none are explicit blocks)
        val mitigatedEvents = events.filter {
            it.action.equals("block", ignoreCase = true) ||
                it.action.contains("challenge", ignoreCase = true)
        }.ifEmpty { events }

        val topBlockedIps = mitigatedEvents
            .groupBy { it.clientIp }
            .entries
            .sortedByDescending { it.value.size }
            .take(8)
            .map { (ip, list) ->
                val sample = list.first()
                val asnLabel = if (sample.clientAsnDescription.isNotBlank()) {
                    "AS${sample.clientAsn} ${sample.clientAsnDescription}"
                } else {
                    "AS${sample.clientAsn}"
                }
                OriginMetric(
                    label = ip.ifBlank { "unknown" },
                    subtitle = "${sample.clientCountryName} • $asnLabel",
                    count = list.size.toLong(),
                )
            }

        val topBlockedAsns = mitigatedEvents
            .filter { it.clientAsn.isNotBlank() }
            .groupBy { it.clientAsn }
            .entries
            .sortedByDescending { it.value.size }
            .take(6)
            .map { (asn, list) ->
                val desc = list.first().clientAsnDescription
                OriginMetric(
                    label = "AS$asn",
                    subtitle = desc.ifBlank { list.first().clientCountryName },
                    count = list.size.toLong(),
                )
            }

        val topTargetedPaths = mitigatedEvents
            .groupBy { event ->
                val hostPrefix = event.clientRequestHost.ifBlank { event.zoneName }
                "$hostPrefix${event.clientRequestPath}"
            }
            .entries
            .sortedByDescending { it.value.size }
            .take(6)
            .map { (target, list) ->
                OriginMetric(
                    label = target,
                    subtitle = list.first().clientRequestHttpMethodName,
                    count = list.size.toLong(),
                )
            }

        val topSources = mitigatedEvents
            .groupBy { it.source }
            .entries
            .sortedByDescending { it.value.size }
            .take(6)
            .map { (source, list) ->
                OriginMetric(
                    label = source,
                    subtitle = list.first().action,
                    count = list.size.toLong(),
                )
            }

        val nowInstant = Instant.now()
        val oneHourAgo = nowInstant.minus(1, ChronoUnit.HOURS)
        val lastHourCount = mitigatedEvents.count { ev ->
            runCatching { Instant.parse(ev.datetime).isAfter(oneHourAgo) }.getOrDefault(false)
        }.toLong()
        val bucketCount = buckets.size.coerceAtLeast(1)
        val hourlyAverage = mitigatedEvents.size.toDouble() / bucketCount.toDouble()
        val spikeMultiplier = if (hourlyAverage > 0.0) lastHourCount.toDouble() / hourlyAverage else 0.0
        val isSpikeDetected = lastHourCount >= 10L && spikeMultiplier >= 2.0

        val totalCount = if (aggregatedActionCounts.isNotEmpty()) {
            aggregatedActionCounts.values.sum()
        } else {
            events.size.toLong()
        }
        val aggregatedNeutralized = if (aggregatedActionCounts.isNotEmpty()) {
            aggregatedActionCounts.entries
                .filter { (action, _) ->
                    action.equals("block", ignoreCase = true) || action.contains("challenge", ignoreCase = true)
                }
                .sumOf { it.value }
        } else {
            mitigatedEvents.size.toLong()
        }
        val uniqueCountriesCount = if (aggregatedCountryCounts.isNotEmpty()) {
            aggregatedCountryCounts.keys.count { it.isNotBlank() && it != "--" }
        } else {
            mitigatedEvents.mapNotNull { it.clientCountryName.takeIf { c -> c.isNotBlank() && c != "--" } }.distinct().size
        }

        val highlights = WafProtectionHighlights(
            neutralizedCount = aggregatedNeutralized,
            uniqueBlockedIps = mitigatedEvents.mapNotNull { it.clientIp.takeIf { ip -> ip.isNotBlank() } }.distinct().size,
            uniqueCountries = uniqueCountriesCount,
            managedWafCount = mitigatedEvents.count { it.source.contains("managed", ignoreCase = true) }.toLong(),
            customWafCount = mitigatedEvents.count { it.source.contains("custom", ignoreCase = true) || it.source.contains("firewall", ignoreCase = true) && !it.source.contains("managed", ignoreCase = true) }.toLong(),
            botMitigationCount = mitigatedEvents.count { it.source.contains("bot", ignoreCase = true) || it.source.contains("bic", ignoreCase = true) }.toLong(),
            ddosAndRateLimitCount = mitigatedEvents.count { it.source.contains("ddos", ignoreCase = true) || it.source.contains("rate", ignoreCase = true) }.toLong(),
            lastHourCount = lastHourCount,
            hourlyAverage = hourlyAverage,
            spikeMultiplier = spikeMultiplier,
            isSpikeDetected = isSpikeDetected,
        )

        return FirewallSummary(
            events = events,
            buckets = buckets,
            totalCount = totalCount,
            topCountries = topCountries,
            actionCounts = actionCounts,
            topBlockedIps = topBlockedIps,
            topBlockedAsns = topBlockedAsns,
            topTargetedPaths = topTargetedPaths,
            topSources = topSources,
            highlights = highlights,
            isFromCache = isFromCache,
        )
    }

    companion object {
        private const val MAX_GLOBAL_ZONES = 10
        private const val WAF_TTL_MS = 2L * 60L * 1000L
    }
}
