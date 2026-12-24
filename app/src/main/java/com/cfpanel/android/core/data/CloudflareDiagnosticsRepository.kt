package com.cfpanel.android.core.data

import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.PostQuantumTlsPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class DohAnswerDto(
    val name: String = "",
    val type: Int = 0,
    val TTL: Int = 0,
    val data: String = "",
)

@Serializable
private data class DohResponseDto(
    @SerialName("Status")
    val status: Int = 0,
    @SerialName("Answer")
    val answer: List<DohAnswerDto> = emptyList(),
)

@Serializable
private data class CfStatusSummaryDto(
    val status: CfStatusIndicatorDto? = null,
    val incidents: List<CfStatusIncidentDto> = emptyList(),
    @SerialName("scheduled_maintenances")
    val scheduledMaintenances: List<CfStatusIncidentDto> = emptyList(),
)

@Serializable
private data class CfStatusIndicatorDto(
    val indicator: String = "none",
    val description: String = "",
)

@Serializable
private data class CfStatusIncidentDto(
    val id: String = "",
    val name: String = "",
    val status: String = "",
    val impact: String = "",
    val shortlink: String? = null,
)

data class LiveDnsAnswer(
    val data: String,
    val ttl: Int,
)

data class LiveDnsLookupResult(
    val name: String,
    val type: String,
    val rcode: Int,
    val answers: List<LiveDnsAnswer>,
    val flattenedViaProxy: Boolean = false,
)

data class CloudflareGlobalStatus(
    val indicator: String, // none, minor, major, critical, maintenance
    val description: String,
    val activeIncidents: List<String>,
    val activeMaintenances: List<String>,
) {
    val hasActiveAlert: Boolean
        get() = indicator != "none" || activeIncidents.isNotEmpty()
}

data class EdgeProbeResult(
    val domain: String,
    val statusCode: Int,
    val latencyMs: Long,
    val tlsVersion: String,
    val cfPop: String?,
    val cfCacheStatus: String?,
    val contentEncoding: String?,
    val hasHsts: Boolean,
    val hasCsp: Boolean,
    val hasXFrameOptions: Boolean,
    val hasXContentTypeOptions: Boolean,
)

interface CloudflareDiagnosticsRepository {
    suspend fun queryLiveDns(name: String, type: String, proxied: Boolean = false): AppResult<LiveDnsLookupResult>
    suspend fun getCloudflareStatus(forceRefresh: Boolean = false): AppResult<CloudflareGlobalStatus>
    suspend fun probeZoneEdge(domain: String): AppResult<EdgeProbeResult>
}

@Singleton
class DefaultCloudflareDiagnosticsRepository @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : CloudflareDiagnosticsRepository {

    @Volatile
    private var cachedStatus: CloudflareGlobalStatus? = null

    @Volatile
    private var cachedStatusAtMs: Long = 0L

    private val edgeProbeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionSpecs(PostQuantumTlsPolicy.buildConnectionSpecs())
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun probeZoneEdge(domain: String): AppResult<EdgeProbeResult> =
        withContext(Dispatchers.IO) {
            val clean = domain.trim().lowercase()
            if (!VALID_DOMAIN_REGEX.matches(clean)) {
                return@withContext AppResult.Error(AppError.Unknown("Invalid domain for edge probe."))
            }
            runCatching {
                val url = "https://$clean/".toHttpUrl()
                val req = Request.Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", "CFPanel-Android-EdgeProbe/1.0")
                    .build()
                val startNs = System.nanoTime()
                edgeProbeClient.newCall(req).execute().use { resp ->
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val cfRay = resp.header("cf-ray").orEmpty()
                    val pop = cfRay.substringAfterLast('-', "").takeIf { it.length in 3..4 }
                    AppResult.Success(
                        EdgeProbeResult(
                            domain = LogSanitizer.sanitize(clean, 160),
                            statusCode = resp.code,
                            latencyMs = latencyMs,
                            tlsVersion = resp.handshake?.tlsVersion?.javaName ?: "TLS",
                            cfPop = pop?.let { LogSanitizer.sanitize(it, 8) },
                            cfCacheStatus = resp.header("cf-cache-status")?.let { LogSanitizer.sanitize(it, 32) },
                            contentEncoding = resp.header("content-encoding")?.let { LogSanitizer.sanitize(it, 32) },
                            hasHsts = !resp.header("strict-transport-security").isNullOrBlank(),
                            hasCsp = !resp.header("content-security-policy").isNullOrBlank(),
                            hasXFrameOptions = !resp.header("x-frame-options").isNullOrBlank(),
                            hasXContentTypeOptions = !resp.header("x-content-type-options").isNullOrBlank(),
                        ),
                    )
                }
            }.getOrElse { err ->
                AppResult.Error(AppError.Unknown(err.message ?: "Edge probe failed"))
            }
        }

    override suspend fun queryLiveDns(name: String, type: String, proxied: Boolean): AppResult<LiveDnsLookupResult> =
        withContext(Dispatchers.IO) {
            val normalizedType = type.trim().uppercase()
            if (normalizedType == "CNAME" && proxied) {
                return@withContext queryFlattenedAddressRecords(name)
            }
            val primary = executeDohQuery(name, normalizedType)
            if (
                normalizedType == "CNAME" &&
                primary is AppResult.Success &&
                primary.data.rcode == 0 &&
                primary.data.answers.isEmpty()
            ) {
                val flattened = queryFlattenedAddressRecords(name)
                if (flattened is AppResult.Success && flattened.data.answers.isNotEmpty()) {
                    return@withContext flattened
                }
            }
            primary
        }

    private fun queryFlattenedAddressRecords(name: String): AppResult<LiveDnsLookupResult> {
        val aResult = executeDohQuery(name, "A")
        val aaaaResult = executeDohQuery(name, "AAAA")
        val aAnswers = (aResult as? AppResult.Success)?.data?.answers.orEmpty()
        val aaaaAnswers = (aaaaResult as? AppResult.Success)?.data?.answers.orEmpty()
        val combined = aAnswers + aaaaAnswers
        return when {
            combined.isNotEmpty() -> {
                val rcode = (aResult as? AppResult.Success)?.data?.rcode
                    ?: (aaaaResult as? AppResult.Success)?.data?.rcode
                    ?: 0
                AppResult.Success(
                    LiveDnsLookupResult(
                        name = LogSanitizer.sanitize(name, 160),
                        type = "A/AAAA",
                        rcode = rcode,
                        answers = combined,
                        flattenedViaProxy = true,
                    ),
                )
            }
            aResult is AppResult.Success -> AppResult.Success(
                aResult.data.copy(type = "A/AAAA", flattenedViaProxy = true),
            )
            aaaaResult is AppResult.Success -> AppResult.Success(
                aaaaResult.data.copy(type = "A/AAAA", flattenedViaProxy = true),
            )
            else -> aResult
        }
    }

    private fun executeDohQuery(name: String, queryType: String): AppResult<LiveDnsLookupResult> =
        runCatching {
            val url = "https://cloudflare-dns.com/dns-query".toHttpUrl().newBuilder()
                .addQueryParameter("name", name.trim())
                .addQueryParameter("type", queryType)
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return AppResult.Error(AppError.ApiError(code = resp.code, message = "DoH HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<DohResponseDto>(body)
                AppResult.Success(
                    LiveDnsLookupResult(
                        name = LogSanitizer.sanitize(name, 160),
                        type = LogSanitizer.sanitize(queryType, 16),
                        rcode = parsed.status,
                        answers = parsed.answer.map {
                            LiveDnsAnswer(
                                data = LogSanitizer.sanitize(it.data, 256),
                                ttl = it.TTL,
                            )
                        },
                    ),
                )
            }
        }.getOrElse { err ->
            AppResult.Error(AppError.Unknown(err.message ?: "Live DNS lookup failed"))
        }

    override suspend fun getCloudflareStatus(forceRefresh: Boolean): AppResult<CloudflareGlobalStatus> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = cachedStatus
            if (!forceRefresh && cached != null && (now - cachedStatusAtMs) < STATUS_TTL_MS) {
                return@withContext AppResult.Success(cached)
            }
            runCatching {
                val req = Request.Builder()
                    .url("https://www.cloudflarestatus.com/api/v2/summary.json")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext AppResult.Error(AppError.ApiError(code = resp.code, message = "Status HTTP ${resp.code}"))
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = json.decodeFromString<CfStatusSummaryDto>(body)
                    val result = CloudflareGlobalStatus(
                        indicator = LogSanitizer.sanitize(parsed.status?.indicator, 32).ifBlank { "none" },
                        description = LogSanitizer.sanitize(parsed.status?.description, 160),
                        activeIncidents = parsed.incidents.map { LogSanitizer.sanitize(it.name, 160) }.filter { it.isNotBlank() },
                        activeMaintenances = parsed.scheduledMaintenances
                            .filter { it.status.equals("in_progress", ignoreCase = true) }
                            .map { LogSanitizer.sanitize(it.name, 160) }
                            .filter { it.isNotBlank() },
                    )
                    cachedStatus = result
                    cachedStatusAtMs = now
                    AppResult.Success(result)
                }
            }.getOrElse { err ->
                AppResult.Error(AppError.Unknown(err.message ?: "Cloudflare status check failed"))
            }
        }

    companion object {
        private const val STATUS_TTL_MS = 5L * 60L * 1000L
        private val VALID_DOMAIN_REGEX = Regex("^(?!localhost$)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
    }
}
