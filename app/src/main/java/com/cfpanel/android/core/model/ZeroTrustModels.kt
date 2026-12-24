package com.cfpanel.android.core.model

data class TunnelConnectorInfo(
    val id: String,
    val coloName: String,
    val clientVersion: String,
    val originIp: String,
)

data class CloudflareTunnel(
    val id: String,
    val name: String,
    val status: String,
    val createdAt: String? = null,
    val remoteConfig: Boolean = false,
    val activeConnections: Int = 0,
    val clientVersions: List<String> = emptyList(),
    val connectors: List<TunnelConnectorInfo> = emptyList(),
)

data class TunnelOriginSettings(
    val noTlsVerify: Boolean? = null,
    val httpHostHeader: String? = null,
    val originServerName: String? = null,
    val http2Origin: Boolean? = null,
    val disableChunkedEncoding: Boolean? = null,
    val noHappyEyeballs: Boolean? = null,
    val connectTimeout: String? = null,
    val tlsTimeout: String? = null,
    val tcpKeepAlive: String? = null,
    val keepAliveTimeout: String? = null,
    val keepAliveConnections: Int? = null,
    val proxyType: String? = null,
    val proxyAddress: String? = null,
    val proxyPort: Int? = null,
    val caPool: String? = null,
    val accessRequired: Boolean? = null,
    val accessTeamName: String? = null,
    val accessAudTags: List<String> = emptyList(),
) {
    fun toDisplayPairs(): List<Pair<String, String>> = buildList {
        noTlsVerify?.let { add("No TLS Verify" to it.toString()) }
        http2Origin?.let { add("HTTP/2 Origin" to it.toString()) }
        httpHostHeader?.takeIf { it.isNotBlank() }?.let { add("HTTP Host Header" to it) }
        originServerName?.takeIf { it.isNotBlank() }?.let { add("TLS Origin Server Name (SNI)" to it) }
        caPool?.takeIf { it.isNotBlank() }?.let { add("CA Pool" to it) }
        connectTimeout?.takeIf { it.isNotBlank() }?.let { add("Connect Timeout" to it) }
        tlsTimeout?.takeIf { it.isNotBlank() }?.let { add("TLS Timeout" to it) }
        tcpKeepAlive?.takeIf { it.isNotBlank() }?.let { add("TCP Keep-Alive" to it) }
        keepAliveTimeout?.takeIf { it.isNotBlank() }?.let { add("Keep-Alive Timeout" to it) }
        keepAliveConnections?.let { add("Keep-Alive Connections" to it.toString()) }
        disableChunkedEncoding?.let { add("Disable Chunked Encoding" to it.toString()) }
        noHappyEyeballs?.let { add("No Happy Eyeballs" to it.toString()) }
        proxyType?.takeIf { it.isNotBlank() }?.let { add("Proxy Type" to it) }
        proxyAddress?.takeIf { it.isNotBlank() }?.let { addr ->
            add("Proxy Address" to if (proxyPort != null) "$addr:$proxyPort" else addr)
        }
        if (accessRequired == true) {
            val team = accessTeamName?.takeIf { it.isNotBlank() } ?: "Access"
            add("Zero Trust Access" to "$team (${accessAudTags.size} AUD)")
        }
    }
}

data class TunnelIngressRule(
    val hostname: String?,
    val path: String?,
    val service: String,
    val originSettings: TunnelOriginSettings? = null,
)

data class TunnelPrivateRoute(
    val id: String,
    val network: String,
    val comment: String = "",
    val virtualNetworkId: String = "",
)

data class TunnelConfiguration(
    val tunnelId: String,
    val version: Int,
    val createdAt: String? = null,
    val warpRoutingEnabled: Boolean = false,
    val defaultOriginSettings: TunnelOriginSettings? = null,
    val ingressRules: List<TunnelIngressRule> = emptyList(),
    val privateRoutes: List<TunnelPrivateRoute> = emptyList(),
)

data class AccessApplication(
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

data class AccessPolicy(
    val id: String,
    val name: String,
    val decision: String,
    val precedence: Int,
    val includeSummary: List<String> = emptyList(),
    val excludeSummary: List<String> = emptyList(),
    val requireSummary: List<String> = emptyList(),
)

data class AccessAuditLog(
    val id: String,
    val appUid: String,
    val action: String,
    val allowed: Boolean,
    val userEmail: String,
    val ipAddress: String,
    val country: String,
    val createdAt: String,
)

data class GatewayRule(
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

data class ZeroTrustUser(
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

data class ZeroTrustDevice(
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

data class GatewayBlockSummary(
    val dnsBlockedCount: Long,
    val dnsAllowedCount: Long,
    val httpBlockedCount: Long,
    val httpAllowedCount: Long,
    val dnsActionBreakdown: Map<String, Long>,
    val httpActionBreakdown: Map<String, Long>,
)

data class ZeroTrustOverview(
    val tunnels: List<CloudflareTunnel> = emptyList(),
    val tunnelsPermissionMissing: Boolean = false,
    val accessApps: List<AccessApplication> = emptyList(),
    val accessLogs: List<AccessAuditLog> = emptyList(),
    val accessPermissionMissing: Boolean = false,
    val gatewaySummary: GatewayBlockSummary? = null,
    val gatewayRules: List<GatewayRule> = emptyList(),
    val gatewayPermissionMissing: Boolean = false,
    val users: List<ZeroTrustUser> = emptyList(),
    val usersPermissionMissing: Boolean = false,
    val devices: List<ZeroTrustDevice> = emptyList(),
    val devicesPermissionMissing: Boolean = false,
    val isFromCache: Boolean = false,
) {
    val allPermissionsMissing: Boolean
        get() = tunnelsPermissionMissing &&
            accessPermissionMissing &&
            gatewayPermissionMissing &&
            usersPermissionMissing &&
            devicesPermissionMissing
}
