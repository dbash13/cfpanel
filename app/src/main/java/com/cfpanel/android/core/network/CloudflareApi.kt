package com.cfpanel.android.core.network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Strictly read-only Cloudflare API v4 & GraphQL Analytics interface for v1.
 */
interface CloudflareApi {

    @GET("user/tokens/verify")
    suspend fun verifyToken(
        @Header("Authorization") authorization: String,
    ): Response<CloudflareResponseDto<TokenVerifyResultDto>>

    @GET("accounts")
    suspend fun listAccounts(
        @Header("Authorization") authorization: String,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<AccountDto>>>

    @GET("zones")
    suspend fun listZones(
        @Header("Authorization") authorization: String,
        @Query("account.id") accountId: String? = null,
        @Query("status") status: String? = null,
        @Query("name") nameContains: String? = null,
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 25,
    ): Response<CloudflareResponseDto<List<ZoneDto>>>

    @GET("zones/{zoneId}/settings/ssl")
    suspend fun getZoneSslSetting(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/security_level")
    suspend fun getZoneSecurityLevel(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/always_use_https")
    suspend fun getZoneAlwaysUseHttps(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/min_tls_version")
    suspend fun getZoneMinTlsVersion(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/development_mode")
    suspend fun getZoneDevelopmentMode(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/browser_check")
    suspend fun getZoneBrowserCheck(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/settings/tls_1_3")
    suspend fun getZoneTls13(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/dnssec")
    suspend fun getZoneDnssec(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneDnssecDto>>

    @GET("zones/{zoneId}/bot_management")
    suspend fun getZoneBotManagement(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<ZoneBotManagementDto>>

    @GET("zones/{zoneId}/settings/{settingId}")
    suspend fun getZoneSetting(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("settingId") settingId: String,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/{settingId}")
    suspend fun patchZoneSetting(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("settingId") settingId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @GET("zones/{zoneId}/workers/routes")
    suspend fun listZoneWorkerRoutes(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
    ): Response<CloudflareResponseDto<List<WorkerRouteDto>>>

    @POST("zones/{zoneId}/dns_records")
    suspend fun createDnsRecord(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: UpsertDnsRecordRequestDto,
    ): Response<CloudflareResponseDto<DnsRecordDto>>

    @PATCH("zones/{zoneId}/dns_records/{recordId}")
    suspend fun updateDnsRecord(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("recordId") recordId: String,
        @Body request: UpsertDnsRecordRequestDto,
    ): Response<CloudflareResponseDto<DnsRecordDto>>

    @DELETE("zones/{zoneId}/dns_records/{recordId}")
    suspend fun deleteDnsRecord(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("recordId") recordId: String,
    ): Response<CloudflareResponseDto<DeleteResultDto>>

    @GET("accounts/{accountId}/storage/kv/namespaces/{namespaceId}/keys")
    suspend fun listKvKeys(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("namespaceId") namespaceId: String,
        @Query("limit") limit: Int = 50,
    ): Response<CloudflareResponseDto<List<KvKeyDto>>>

    @GET("accounts/{accountId}/storage/kv/namespaces/{namespaceId}/values/{keyName}")
    suspend fun getKvValue(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("namespaceId") namespaceId: String,
        @Path("keyName") keyName: String,
    ): Response<ResponseBody>

    @POST("accounts/{accountId}/pages/projects/{projectName}/deployments/{deploymentId}/retry")
    suspend fun retryPagesDeployment(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("projectName") projectName: String,
        @Path("deploymentId") deploymentId: String,
    ): Response<CloudflareResponseDto<PagesDeploymentDto>>

    @GET("zones/{zoneId}/dns_records")
    suspend fun listZoneDnsRecords(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Query("per_page") perPage: Int = 100,
    ): Response<CloudflareResponseDto<List<DnsRecordDto>>>

    @GET("zones/{zoneId}/ssl/certificate_packs")
    suspend fun listZoneCertificatePacks(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Query("status") status: String = "all",
    ): Response<CloudflareResponseDto<List<CertificatePackDto>>>

    // Account developer & audit endpoints (read-only)
    @GET("accounts/{accountId}/workers/scripts")
    suspend fun listWorkerScripts(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
    ): Response<CloudflareResponseDto<List<WorkerScriptDto>>>

    @GET("accounts/{accountId}/workers/scripts/{scriptName}/settings")
    suspend fun getWorkerSettings(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("scriptName") scriptName: String,
    ): Response<CloudflareResponseDto<WorkerSettingsDto>>

    @PATCH("accounts/{accountId}/workers/scripts/{scriptName}/script-settings")
    suspend fun patchWorkerScriptSettings(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("scriptName") scriptName: String,
        @Body request: PatchWorkerScriptSettingsRequestDto,
    ): Response<CloudflareResponseDto<WorkerSettingsDto>>

    @GET("accounts/{accountId}/pages/projects")
    suspend fun listPagesProjects(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
    ): Response<CloudflareResponseDto<List<PagesProjectDto>>>

    @GET("accounts/{accountId}/pages/projects/{projectName}/deployments")
    suspend fun listPagesDeployments(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("projectName") projectName: String,
        @Query("per_page") perPage: Int = 10,
    ): Response<CloudflareResponseDto<List<PagesDeploymentDto>>>

    @GET("accounts/{accountId}/audit_logs")
    suspend fun listAccountAuditLogs(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<AccountAuditLogDto>>>

    @GET("accounts/{accountId}/r2/buckets")
    suspend fun listR2Buckets(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
    ): Response<CloudflareResponseDto<R2BucketsResultDto>>

    @GET("accounts/{accountId}/storage/kv/namespaces")
    suspend fun listKvNamespaces(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<KvNamespaceDto>>>

    // v2 opt-in quick-edit endpoints (strictly allowlisted in CloudflareHostAllowlistInterceptor)
    @PATCH("zones/{zoneId}/dns_records/{recordId}")
    suspend fun patchDnsRecordProxy(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("recordId") recordId: String,
        @Body request: PatchDnsProxyRequestDto,
    ): Response<CloudflareResponseDto<DnsRecordDto>>

    @PATCH("zones/{zoneId}/settings/security_level")
    suspend fun patchZoneSecurityLevel(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/development_mode")
    suspend fun patchZoneDevelopmentMode(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/always_use_https")
    suspend fun patchZoneAlwaysUseHttps(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/min_tls_version")
    suspend fun patchZoneMinTlsVersion(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/browser_check")
    suspend fun patchZoneBrowserCheck(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @PATCH("zones/{zoneId}/settings/tls_1_3")
    suspend fun patchZoneTls13(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PatchZoneSettingRequestDto,
    ): Response<CloudflareResponseDto<ZoneSettingDto>>

    @POST("zones/{zoneId}/firewall/access_rules/rules")
    suspend fun createZoneIpAccessRule(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: CreateIpAccessRuleRequestDto,
    ): Response<CloudflareResponseDto<IpAccessRuleDto>>

    @POST("zones/{zoneId}/purge_cache")
    suspend fun purgeZoneCache(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Body request: PurgeCacheRequestDto = PurgeCacheRequestDto(purgeEverything = true),
    ): Response<CloudflareResponseDto<PurgeCacheResultDto>>

    @PATCH("zones/{zoneId}/rulesets/{rulesetId}/rules/{ruleId}")
    suspend fun patchRulesetRule(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("rulesetId") rulesetId: String,
        @Path("ruleId") ruleId: String,
        @Body request: PatchRulesetRuleRequestDto,
    ): Response<CloudflareResponseDto<RulesetDto>>

    // Firewall / WAF read-only configuration
    @GET("zones/{zoneId}/rulesets/phases/{phase}/entrypoint")
    suspend fun getZonePhaseRuleset(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("phase") phase: String,
    ): Response<CloudflareResponseDto<RulesetDto>>

    @GET("zones/{zoneId}/rulesets/{rulesetId}")
    suspend fun getZoneRuleset(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Path("rulesetId") rulesetId: String,
    ): Response<CloudflareResponseDto<RulesetDto>>

    @GET("zones/{zoneId}/firewall/access_rules/rules")
    suspend fun listZoneIpAccessRules(
        @Header("Authorization") authorization: String,
        @Path("zoneId") zoneId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<IpAccessRuleDto>>>

    // Zero Trust read-only endpoints
    @GET("accounts/{accountId}/cfd_tunnel")
    suspend fun listTunnels(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("is_deleted") isDeleted: Boolean = false,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<TunnelDto>>>

    @GET("accounts/{accountId}/cfd_tunnel/{tunnelId}/configurations")
    suspend fun getTunnelConfiguration(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("tunnelId") tunnelId: String,
    ): Response<CloudflareResponseDto<TunnelConfigurationResultDto>>

    @GET("accounts/{accountId}/teamnet/routes")
    suspend fun listTunnelPrivateRoutes(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("tunnel_id") tunnelId: String,
        @Query("is_deleted") isDeleted: Boolean = false,
        @Query("per_page") perPage: Int = 100,
    ): Response<CloudflareResponseDto<List<TunnelPrivateRouteDto>>>

    @GET("accounts/{accountId}/access/apps")
    suspend fun listAccessApps(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<AccessAppDto>>>

    @GET("accounts/{accountId}/access/apps/{appId}/policies")
    suspend fun listAccessAppPolicies(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Path("appId") appId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<AccessPolicyDto>>>

    @GET("accounts/{accountId}/access/logs/access_requests")
    suspend fun listAccessAuditLogs(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("limit") limit: Int = 50,
    ): Response<CloudflareResponseDto<List<AccessAuditLogDto>>>

    @GET("accounts/{accountId}/gateway/rules")
    suspend fun listGatewayRules(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
    ): Response<CloudflareResponseDto<List<GatewayRuleDto>>>

    @GET("accounts/{accountId}/access/users")
    suspend fun listZeroTrustUsers(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
        @Query("per_page") perPage: Int = 50,
    ): Response<CloudflareResponseDto<List<ZeroTrustUserDto>>>

    @GET("accounts/{accountId}/devices")
    suspend fun listZeroTrustDevices(
        @Header("Authorization") authorization: String,
        @Path("accountId") accountId: String,
    ): Response<CloudflareResponseDto<List<ZeroTrustDeviceDto>>>

    // GraphQL Analytics API (read-only query endpoint)
    @POST("graphql")
    suspend fun queryZoneTraffic(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlRequestDto,
    ): Response<GraphQlResponseDto<ZoneTrafficGraphQlData>>

    @POST("graphql")
    suspend fun queryFirewallEvents(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlRequestDto,
    ): Response<GraphQlResponseDto<FirewallGraphQlData>>

    @POST("graphql")
    suspend fun queryGatewayAnalytics(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlRequestDto,
    ): Response<GraphQlResponseDto<GatewayGraphQlData>>
}
