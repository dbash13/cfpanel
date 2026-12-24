package com.cfpanel.android.core.model

data class CloudflareAccount(
    val id: String,
    val name: String,
    val type: String = "standard",
)

data class CloudflareZone(
    val id: String,
    val name: String,
    val status: String,
    val accountId: String,
    val accountName: String,
    val planName: String,
    val nameServers: List<String> = emptyList(),
    val paused: Boolean = false,
    val isPinned: Boolean = false,
)

data class TrafficBucketPoint(
    val label: String,
    val requests: Long,
)

data class ZoneTrafficSummary(
    val totalRequests: Long,
    val cachedRequests: Long,
    val totalBytes: Long,
    val cachedBytes: Long,
    val threats: Long,
    val pageViews: Long,
    val encryptedRequests: Long = 0L,
    val windowLabel: String = "24h",
    val status2xx: Long = 0L,
    val status3xx: Long = 0L,
    val status4xx: Long = 0L,
    val status5xx: Long = 0L,
    val buckets: List<TrafficBucketPoint> = emptyList(),
) {
    val cacheHitRatioPercent: Double
        get() = if (totalRequests <= 0L) 0.0 else (cachedRequests.toDouble() / totalRequests.toDouble()) * 100.0

    val encryptedRatioPercent: Double
        get() = if (totalRequests <= 0L) 0.0 else (encryptedRequests.toDouble() / totalRequests.toDouble()) * 100.0
}

data class DnsRecordItem(
    val id: String,
    val zoneId: String,
    val type: String,
    val name: String,
    val content: String,
    val proxied: Boolean,
    val proxiable: Boolean,
    val ttl: Int,
    val priority: Int? = null,
    val comment: String? = null,
    val modifiedOn: String? = null,
)

data class EdgeCertificatePack(
    val id: String,
    val type: String,
    val status: String,
    val hosts: List<String>,
    val certificateAuthority: String,
    val validationMethod: String,
    val expiresOn: String? = null,
)

data class ZoneRuleItem(
    val id: String,
    val phaseLabel: String,
    val description: String,
    val expression: String,
    val action: String,
    val enabled: Boolean,
)

data class DnsDriftSummary(
    val addedCount: Int = 0,
    val removedCount: Int = 0,
    val modifiedCount: Int = 0,
    val changedDescriptions: List<String> = emptyList(),
) {
    val hasChanges: Boolean get() = addedCount > 0 || removedCount > 0 || modifiedCount > 0
}

data class WorkerRouteItem(
    val id: String,
    val pattern: String,
    val script: String,
)

data class ZoneDetail(
    val zone: CloudflareZone,
    val sslMode: String? = null,
    val securityLevel: String? = null,
    val alwaysUseHttps: String? = null,
    val minTlsVersion: String? = null,
    val developmentMode: String? = null,
    val browserCheck: String? = null,
    val tls13: String? = null,
    val dnssecStatus: String? = null,
    val aiBotsProtection: String? = null,
    val botFightMode: Boolean? = null,
    val rateLimitRulesCount: Int? = null,
    val quickSettings: Map<String, String> = emptyMap(),
    val workerRoutes: List<WorkerRouteItem> = emptyList(),
    val traffic24h: ZoneTrafficSummary? = null,
    val trafficPermissionMissing: Boolean = false,
    val trafficErrorMessage: String? = null,
    val dnsRecords: List<DnsRecordItem> = emptyList(),
    val dnsPermissionMissing: Boolean = false,
    val dnsDrift: DnsDriftSummary? = null,
    val certificatePacks: List<EdgeCertificatePack> = emptyList(),
    val certificatesPermissionMissing: Boolean = false,
    val zoneRules: List<ZoneRuleItem> = emptyList(),
    val fetchedAtEpochMs: Long = System.currentTimeMillis(),
)

data class PaginatedZones(
    val zones: List<CloudflareZone>,
    val page: Int,
    val totalPages: Int,
    val totalCount: Int,
    val isFromCache: Boolean = false,
)
