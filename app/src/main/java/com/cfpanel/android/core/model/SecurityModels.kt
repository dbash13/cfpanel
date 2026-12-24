package com.cfpanel.android.core.model

enum class TimeRangeWindow(val label: String, val hours: Long) {
    ONE_HOUR("1h", 1L),
    SIX_HOURS("6h", 6L),
    TWENTY_FOUR_HOURS("24h", 24L),
    SEVEN_DAYS("7d", 24L * 7L),
}

data class FirewallEvent(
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

data class FirewallTimeBucket(
    val label: String,
    val count: Long,
)

data class OriginMetric(
    val label: String,
    val subtitle: String = "",
    val count: Long,
)

data class WafProtectionHighlights(
    val neutralizedCount: Long,
    val uniqueBlockedIps: Int,
    val uniqueCountries: Int,
    val managedWafCount: Long,
    val customWafCount: Long,
    val botMitigationCount: Long,
    val ddosAndRateLimitCount: Long,
    val lastHourCount: Long,
    val hourlyAverage: Double,
    val spikeMultiplier: Double,
    val isSpikeDetected: Boolean,
)

data class FirewallSummary(
    val events: List<FirewallEvent>,
    val buckets: List<FirewallTimeBucket>,
    val totalCount: Long,
    val topCountries: List<Pair<String, Long>>,
    val actionCounts: Map<String, Long>,
    val topBlockedIps: List<OriginMetric> = emptyList(),
    val topBlockedAsns: List<OriginMetric> = emptyList(),
    val topTargetedPaths: List<OriginMetric> = emptyList(),
    val topSources: List<OriginMetric> = emptyList(),
    val highlights: WafProtectionHighlights? = null,
    val isFromCache: Boolean = false,
)

data class FirewallRuleItem(
    val id: String,
    val rulesetId: String = "",
    val ref: String = "",
    val phaseLabel: String = "",
    val description: String,
    val expression: String,
    val action: String,
    val enabled: Boolean,
    val lastUpdated: String? = null,
    val loggingEnabled: Boolean? = null,
    val rateLimitRequests: Int? = null,
    val rateLimitPeriodSeconds: Int? = null,
    val rateLimitMitigationTimeoutSeconds: Int? = null,
    val rateLimitCharacteristics: List<String> = emptyList(),
)

data class IpAccessRuleItem(
    val id: String,
    val mode: String,
    val target: String,
    val value: String,
    val notes: String,
    val createdOn: String? = null,
    val modifiedOn: String? = null,
)

data class FirewallConfigOverview(
    val zoneId: String,
    val zoneName: String,
    val securityLevel: String? = null,
    val sslMode: String? = null,
    val alwaysUseHttps: String? = null,
    val minTlsVersion: String? = null,
    val customWafRules: List<FirewallRuleItem> = emptyList(),
    val rateLimitRules: List<FirewallRuleItem> = emptyList(),
    val managedRules: List<FirewallRuleItem> = emptyList(),
    val ipAccessRules: List<IpAccessRuleItem> = emptyList(),
    val permissionMissing: Boolean = false,
)
