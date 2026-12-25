package com.cfpanel.android.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class GraphQlRequestDto(
    val query: String,
    val variables: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class GraphQlResponseDto<T>(
    val data: T? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class GraphQlErrorDto(
    val message: String = "",
)

// Zone traffic analytics (1h groups + 1d fallback for all plans)
@Serializable
data class ZoneTrafficGraphQlData(
    val viewer: ZoneTrafficViewerDto? = null,
)

@Serializable
data class ZoneTrafficViewerDto(
    val zones: List<ZoneTrafficNodeDto> = emptyList(),
)

@Serializable
data class ZoneTrafficNodeDto(
    val httpRequests1hGroups: List<HttpRequestGroupDto> = emptyList(),
    val httpRequests1dGroups: List<HttpRequestGroupDto> = emptyList(),
)

@Serializable
data class HttpRequestDimensionsDto(
    val datetime: String? = null,
    val date: String? = null,
)

@Serializable
data class HttpResponseStatusBucketDto(
    val edgeResponseStatus: Int = 0,
    val requests: Long = 0L,
)

@Serializable
data class HttpRequestGroupDto(
    val dimensions: HttpRequestDimensionsDto? = null,
    val sum: HttpRequestSumDto? = null,
)

@Serializable
data class HttpRequestSumDto(
    val requests: Long = 0L,
    val cachedRequests: Long = 0L,
    val bytes: Long = 0L,
    val cachedBytes: Long = 0L,
    val threats: Long = 0L,
    val pageViews: Long = 0L,
    val encryptedRequests: Long = 0L,
    val responseStatusMap: List<HttpResponseStatusBucketDto> = emptyList(),
)

// Firewall / WAF events analytics
@Serializable
data class FirewallGraphQlData(
    val viewer: FirewallViewerDto? = null,
)

@Serializable
data class FirewallViewerDto(
    val zones: List<FirewallZoneNodeDto> = emptyList(),
)

@Serializable
data class FirewallZoneNodeDto(
    val firewallEventsAdaptive: List<FirewallEventNodeDto> = emptyList(),
    val actionGroups: List<FirewallActionGroupDto> = emptyList(),
    val countryGroups: List<FirewallCountryGroupDto> = emptyList(),
)

@Serializable
data class FirewallActionGroupDto(
    val count: Long = 0L,
    val dimensions: FirewallActionDimensionDto? = null,
)

@Serializable
data class FirewallActionDimensionDto(
    val action: String = "",
)

@Serializable
data class FirewallCountryGroupDto(
    val count: Long = 0L,
    val dimensions: FirewallCountryDimensionDto? = null,
)

@Serializable
data class FirewallCountryDimensionDto(
    val clientCountryName: String = "",
)

@Serializable
data class FirewallEventNodeDto(
    val rayName: String = "",
    val datetime: String = "",
    val action: String = "",
    val source: String = "",
    val ruleId: String = "",
    val clientIP: String = "",
    val clientAsn: String = "",
    val clientASNDescription: String = "",
    val clientCountryName: String = "",
    val clientRequestHTTPHost: String = "",
    val clientRequestPath: String = "",
    val clientRequestHTTPMethodName: String = "",
    val userAgent: String = "",
)

// Zero Trust Gateway analytics
@Serializable
data class GatewayGraphQlData(
    val viewer: GatewayViewerDto? = null,
)

@Serializable
data class GatewayViewerDto(
    val accounts: List<GatewayAccountNodeDto> = emptyList(),
)

@Serializable
data class GatewayAccountNodeDto(
    val gatewayResolverQueriesAdaptiveGroups: List<GatewayResolverGroupDto> = emptyList(),
    val gatewayL7RequestsAdaptiveGroups: List<GatewayL7GroupDto> = emptyList(),
)

@Serializable
data class GatewayResolverGroupDto(
    val count: Long = 0L,
    val dimensions: GatewayResolverDimensionDto? = null,
)

@Serializable
data class GatewayResolverDimensionDto(
    val resolverDecision: String = "",
)

@Serializable
data class GatewayL7GroupDto(
    val count: Long = 0L,
    val dimensions: GatewayL7DimensionDto? = null,
)

@Serializable
data class GatewayL7DimensionDto(
    val action: String = "",
)
