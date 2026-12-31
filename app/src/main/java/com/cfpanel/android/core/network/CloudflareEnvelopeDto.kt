package com.cfpanel.android.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class CloudflareResponseDto<T>(
    val success: Boolean = false,
    val result: T? = null,
    val errors: List<CloudflareApiErrorDto>? = null,
    @SerialName("result_info")
    val resultInfo: CloudflareResultInfoDto? = null,
)

@Serializable
data class CloudflareResultInfoDto(
    val page: Int = 1,
    @SerialName("per_page")
    val perPage: Int = 20,
    val count: Int = 0,
    @SerialName("total_count")
    val totalCount: Int = 0,
    @SerialName("total_pages")
    val totalPages: Int = 1,
)

@Serializable
data class CloudflareApiErrorDto(
    val code: Int? = null,
    val message: String = "",
)

@Serializable
data class TokenVerifyResultDto(
    val id: String = "",
    val status: String = "",
    @SerialName("not_before")
    val notBefore: String? = null,
    @SerialName("expires_on")
    val expiresOn: String? = null,
)

@Serializable
data class AccountDto(
    val id: String = "",
    val name: String = "",
    val type: String = "standard",
)

@Serializable
data class ZoneDto(
    val id: String = "",
    val name: String = "",
    val status: String = "",
    val paused: Boolean = false,
    @SerialName("name_servers")
    val nameServers: List<String> = emptyList(),
    val account: ZoneAccountRefDto? = null,
    val plan: ZonePlanRefDto? = null,
)

@Serializable
data class ZoneAccountRefDto(
    val id: String = "",
    val name: String = "",
)

@Serializable
data class ZonePlanRefDto(
    val name: String = "",
)

@Serializable
data class ZoneSettingDto(
    val id: String = "",
    val value: String = "",
)

@Serializable
data class DnsRecordDto(
    val id: String = "",
    val type: String = "",
    val name: String = "",
    val content: String = "",
    val proxied: Boolean = false,
    val proxiable: Boolean = false,
    val ttl: Int = 1,
    val priority: Int? = null,
    val comment: String? = null,
    @SerialName("modified_on")
    val modifiedOn: String? = null,
)

@Serializable
data class CertificatePackDto(
    val id: String = "",
    val type: String = "",
    val status: String = "",
    val hosts: List<String> = emptyList(),
    @SerialName("certificate_authority")
    val certificateAuthority: String = "",
    @SerialName("validation_method")
    val validationMethod: String = "",
    val certificates: List<EdgeCertificateDto> = emptyList(),
)

@Serializable
data class EdgeCertificateDto(
    val id: String = "",
    val status: String = "",
    val issuer: String = "",
    @SerialName("expires_on")
    val expiresOn: String? = null,
)

@Serializable
data class WorkerScriptDto(
    val id: String = "",
    val etag: String = "",
    @SerialName("usage_model")
    val usageModel: String = "",
    @SerialName("created_on")
    val createdOn: String? = null,
    @SerialName("modified_on")
    val modifiedOn: String? = null,
)

@Serializable
data class PagesProjectDto(
    val id: String? = null,
    val name: String = "",
    val subdomain: String? = null,
    val domains: List<String>? = null,
    @SerialName("production_branch")
    val productionBranch: String? = null,
    @SerialName("latest_deployment")
    val latestDeployment: PagesDeploymentDto? = null,
)

@Serializable
data class PagesDeploymentDto(
    val id: String = "",
    val environment: String? = null,
    val url: String? = null,
    @SerialName("created_on")
    val createdOn: String? = null,
    @SerialName("latest_stage")
    val latestStage: PagesStageDto? = null,
    @SerialName("deployment_trigger")
    val deploymentTrigger: PagesDeploymentTriggerDto? = null,
)

@Serializable
data class PagesDeploymentTriggerDto(
    val metadata: PagesDeploymentMetadataDto? = null,
)

@Serializable
data class PagesDeploymentMetadataDto(
    val branch: String = "",
    @SerialName("commit_message")
    val commitMessage: String = "",
    @SerialName("commit_hash")
    val commitHash: String = "",
)

@Serializable
data class PagesStageDto(
    val name: String = "",
    val status: String = "",
)

@Serializable
data class AccountAuditLogDto(
    val id: String = "",
    val action: AuditLogActionDto? = null,
    val actor: AuditLogActorDto? = null,
    val resource: AuditLogResourceDto? = null,
    @SerialName("when")
    val timestamp: String = "",
    @SerialName("interface")
    val sourceInterface: String = "",
)

@Serializable
data class AuditLogActionDto(
    val type: String = "",
    val result: Boolean = true,
)

@Serializable
data class AuditLogActorDto(
    val email: String = "",
    val ip: String = "",
    val type: String = "",
)

@Serializable
data class AuditLogResourceDto(
    val type: String = "",
    val id: String = "",
)

@Serializable
data class R2BucketsResultDto(
    val buckets: List<R2BucketDto> = emptyList(),
)

@Serializable
data class R2BucketDto(
    val name: String = "",
    val location: String = "",
    @SerialName("creation_date")
    val creationDate: String? = null,
    @SerialName("storage_class")
    val storageClass: String = "",
)

@Serializable
data class KvNamespaceDto(
    val id: String = "",
    val title: String = "",
    @SerialName("supports_url_encoding")
    val supportsUrlEncoding: Boolean = false,
)

// v2 opt-in quick-edit request DTOs
@Serializable
data class PatchDnsProxyRequestDto(
    val proxied: Boolean,
)

@Serializable
data class PatchZoneSettingRequestDto(
    val value: String,
)

@Serializable
data class PurgeCacheRequestDto(
    @SerialName("purge_everything")
    val purgeEverything: Boolean? = null,
    val files: List<String>? = null,
)

@Serializable
data class UpsertDnsRecordRequestDto(
    val type: String,
    val name: String,
    val content: String,
    val ttl: Int = 1,
    val proxied: Boolean? = null,
    val priority: Int? = null,
    val comment: String? = null,
)

@Serializable
data class DeleteResultDto(
    val id: String = "",
)

@Serializable
data class KvKeyDto(
    val name: String = "",
    val expiration: Long? = null,
)

@Serializable
data class WorkerRouteDto(
    val id: String = "",
    val pattern: String = "",
    val script: String? = null,
)

@Serializable
data class PurgeCacheResultDto(
    val id: String = "",
)

@Serializable
data class PatchRulesetRuleRequestDto(
    val action: String,
    val expression: String,
    val description: String,
    val enabled: Boolean,
    val ref: String? = null,
    @SerialName("action_parameters")
    val actionParameters: JsonElement? = null,
    val ratelimit: RulesetRateLimitDto? = null,
    val logging: RulesetRuleLoggingDto? = null,
)

@Serializable
data class WorkerSettingsDto(
    @SerialName("compatibility_date")
    val compatibilityDate: String? = null,
    @SerialName("compatibility_flags")
    val compatibilityFlags: List<String> = emptyList(),
    val logpush: Boolean = false,
    @SerialName("usage_model")
    val usageModel: String = "",
    val tags: List<String> = emptyList(),
    val placement: WorkerPlacementDto? = null,
    val observability: WorkerObservabilityDto? = null,
    val bindings: List<WorkerBindingDto> = emptyList(),
)

@Serializable
data class WorkerPlacementDto(
    val mode: String = "",
)

@Serializable
data class WorkerObservabilityDto(
    val enabled: Boolean = false,
    @SerialName("head_sampling_rate")
    val headSamplingRate: Double? = null,
)

@Serializable
data class WorkerBindingDto(
    val name: String = "",
    val type: String = "",
)

@Serializable
data class PatchWorkerScriptSettingsRequestDto(
    val logpush: Boolean? = null,
    val observability: WorkerObservabilityDto? = null,
)

// Firewall configuration DTOs (read-only)
@Serializable
data class RulesetDto(
    val id: String = "",
    val name: String = "",
    val phase: String = "",
    val rules: List<RulesetRuleDto> = emptyList(),
)

@Serializable
data class RulesetRuleDto(
    val id: String = "",
    val ref: String = "",
    val description: String = "",
    val expression: String = "",
    val action: String = "",
    val enabled: Boolean = true,
    @SerialName("last_updated")
    val lastUpdated: String? = null,
    @SerialName("action_parameters")
    val actionParameters: JsonElement? = null,
    val logging: RulesetRuleLoggingDto? = null,
    val ratelimit: RulesetRateLimitDto? = null,
)

@Serializable
data class RulesetRuleLoggingDto(
    val enabled: Boolean = false,
)

@Serializable
data class RulesetRateLimitDto(
    val characteristics: List<String> = emptyList(),
    val period: Int = 0,
    @SerialName("requests_per_period")
    val requestsPerPeriod: Int = 0,
    @SerialName("mitigation_timeout")
    val mitigationTimeout: Int = 0,
)

@Serializable
data class IpAccessRuleDto(
    val id: String = "",
    val mode: String = "",
    val notes: String = "",
    val configuration: IpAccessRuleConfigDto? = null,
    @SerialName("created_on")
    val createdOn: String? = null,
    @SerialName("modified_on")
    val modifiedOn: String? = null,
)

@Serializable
data class IpAccessRuleConfigDto(
    val target: String = "",
    val value: String = "",
)

// Zero Trust DTOs (read-only)
@Serializable
data class TunnelDto(
    val id: String = "",
    val name: String = "",
    val status: String = "unknown",
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("remote_config")
    val remoteConfig: Boolean = false,
    val connections: List<TunnelConnectionDto> = emptyList(),
)

@Serializable
data class TunnelConnectionDto(
    val id: String = "",
    @SerialName("client_version")
    val clientVersion: String? = null,
    @SerialName("colo_name")
    val coloName: String? = null,
    @SerialName("origin_ip")
    val originIp: String? = null,
)

@Serializable
data class TunnelConfigurationResultDto(
    @SerialName("tunnel_id")
    val tunnelId: String = "",
    val version: Int = 0,
    @SerialName("created_at")
    val createdAt: String? = null,
    val config: TunnelConfigBodyDto? = null,
)

@Serializable
data class TunnelConfigBodyDto(
    val ingress: List<TunnelIngressRuleDto> = emptyList(),
    @SerialName("warp-routing")
    val warpRouting: TunnelWarpRoutingDto? = null,
    val originRequest: TunnelOriginRequestDto? = null,
)

@Serializable
data class TunnelIngressRuleDto(
    val hostname: String? = null,
    val path: String? = null,
    val service: String = "",
    val originRequest: TunnelOriginRequestDto? = null,
)

@Serializable
data class TunnelOriginRequestDto(
    val noTLSVerify: Boolean? = null,
    val httpHostHeader: String? = null,
    val originServerName: String? = null,
    val http2Origin: Boolean? = null,
    val disableChunkedEncoding: Boolean? = null,
    val noHappyEyeballs: Boolean? = null,
    val connectTimeout: JsonElement? = null,
    val tlsTimeout: JsonElement? = null,
    val tcpKeepAlive: JsonElement? = null,
    val keepAliveTimeout: JsonElement? = null,
    val keepAliveConnections: Int? = null,
    val proxyType: String? = null,
    val proxyAddress: String? = null,
    val proxyPort: Int? = null,
    val caPool: String? = null,
    val access: TunnelOriginAccessDto? = null,
)

@Serializable
data class TunnelOriginAccessDto(
    val required: Boolean = false,
    val teamName: String = "",
    val audTag: List<String> = emptyList(),
)

@Serializable
data class TunnelPrivateRouteDto(
    val id: String = "",
    val network: String = "",
    @SerialName("tunnel_id")
    val tunnelId: String = "",
    val comment: String = "",
    @SerialName("virtual_network_id")
    val virtualNetworkId: String = "",
)

@Serializable
data class TunnelWarpRoutingDto(
    val enabled: Boolean = false,
)

@Serializable
data class AccessAppDto(
    val id: String = "",
    val name: String = "",
    val domain: String = "",
    val type: String = "self_hosted",
    val aud: String? = null,
    @SerialName("session_duration")
    val sessionDuration: String? = null,
    @SerialName("app_launcher_visible")
    val appLauncherVisible: Boolean = true,
    @SerialName("auto_redirect_to_identity")
    val autoRedirectToIdentity: Boolean = false,
    @SerialName("self_hosted_domains")
    val selfHostedDomains: List<String> = emptyList(),
)

@Serializable
data class AccessPolicyDto(
    val id: String = "",
    val name: String = "",
    val decision: String = "",
    val precedence: Int = 0,
    val include: List<JsonElement> = emptyList(),
    val exclude: List<JsonElement> = emptyList(),
    val require: List<JsonElement> = emptyList(),
)

@Serializable
data class AccessAuditLogDto(
    @SerialName("ray_id")
    val rayId: String = "",
    @SerialName("app_uid")
    val appUid: String = "",
    val action: String = "",
    val allowed: Boolean = false,
    @SerialName("user_email")
    val userEmail: String = "",
    @SerialName("ip_address")
    val ipAddress: String = "",
    val country: String = "",
    @SerialName("created_at")
    val createdAt: String = "",
)

@Serializable
data class GatewayRuleDto(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val action: String = "",
    val enabled: Boolean = true,
    val precedence: Int = 0,
    val filters: List<String> = emptyList(),
    val traffic: String = "",
    val identity: String = "",
    @SerialName("device_posture")
    val devicePosture: String = "",
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
)

@Serializable
data class ZeroTrustUserDto(
    val id: String = "",
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    @SerialName("access_seat")
    val accessSeat: Boolean = false,
    @SerialName("gateway_seat")
    val gatewaySeat: Boolean = false,
    @SerialName("active_device_count")
    val activeDeviceCount: Int = 0,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    @SerialName("last_successful_login")
    val lastSuccessfulLogin: String? = null,
)

@Serializable
data class ZeroTrustDeviceDto(
    val id: String = "",
    val name: String = "",
    @SerialName("device_type")
    val deviceType: String = "",
    val version: String = "",
    @SerialName("os_version")
    val osVersion: String = "",
    val ip: String = "",
    @SerialName("mac_address")
    val macAddress: String = "",
    @SerialName("serial_number")
    val serialNumber: String = "",
    @SerialName("last_seen")
    val lastSeen: String? = null,
    val created: String? = null,
    val updated: String? = null,
    @SerialName("revoked_at")
    val revokedAt: String? = null,
    val deleted: Boolean = false,
    val user: ZeroTrustDeviceUserDto? = null,
)

@Serializable
data class ZeroTrustDeviceUserDto(
    val id: String = "",
    val name: String = "",
    val email: String = "",
)

@Serializable
data class CreateIpAccessRuleConfigDto(
    val target: String = "ip",
    val value: String,
)

@Serializable
data class CreateIpAccessRuleRequestDto(
    val mode: String = "block",
    val configuration: CreateIpAccessRuleConfigDto,
    val notes: String = "Blocked from CF Panel",
)

@Serializable
data class ZoneDnssecDto(
    val status: String = "",
)

@Serializable
data class ZoneBotManagementDto(
    @SerialName("fight_mode")
    val fightMode: Boolean? = null,
    @SerialName("ai_bots_protection")
    val aiBotsProtection: String? = null,
    @SerialName("crawler_protection")
    val crawlerProtection: String? = null,
)
