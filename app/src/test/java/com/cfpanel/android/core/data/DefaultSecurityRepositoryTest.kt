package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.FirewallRuleItem
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.FirewallEventNodeDto
import com.cfpanel.android.core.network.FirewallGraphQlData
import com.cfpanel.android.core.network.FirewallViewerDto
import com.cfpanel.android.core.network.FirewallZoneNodeDto
import com.cfpanel.android.core.network.GraphQlErrorDto
import com.cfpanel.android.core.network.GraphQlResponseDto
import com.cfpanel.android.core.network.LogSanitizer
import com.cfpanel.android.core.network.PatchRulesetRuleRequestDto
import com.cfpanel.android.core.network.RulesetDto
import com.cfpanel.android.core.network.RulesetRateLimitDto
import com.cfpanel.android.core.network.RulesetRuleDto
import com.cfpanel.android.core.network.RulesetRuleLoggingDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class DefaultSecurityRepositoryTest {

    private val api = mockk<CloudflareApi>()
    private val authProvider = mockk<ActiveAuthProvider>()
    private val cacheDao = mockk<CacheSnapshotDao>(relaxed = true)
    private val json = Json { ignoreUnknownKeys = true }

    private val repository = DefaultSecurityRepository(
        cloudflareApi = api,
        activeAuthProvider = authProvider,
        cacheSnapshotDao = cacheDao,
        json = json,
    )

    private val auth = ActiveAuthContext(profileId = "prof-1", bearerHeader = "Bearer test-token")
    private val sampleZone = CloudflareZone(
        id = "z-1",
        name = "example.com",
        status = "active",
        accountId = "acc-1",
        accountName = "Main",
        planName = "Pro",
    )

    @Test
    fun `sanitizes external fields and aggregates action and country counts`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { cacheDao.get("prof-1", any()) } returns null
        coEvery { api.queryFirewallEvents("Bearer test-token", any()) } returns Response.success(
            GraphQlResponseDto(
                data = FirewallGraphQlData(
                    viewer = FirewallViewerDto(
                        zones = listOf(
                            FirewallZoneNodeDto(
                                firewallEventsAdaptive = listOf(
                                    FirewallEventNodeDto(
                                        rayName = "ray-1",
                                        datetime = "2026-12-23T12:15:00Z",
                                        action = "block",
                                        source = "firewallManaged",
                                        ruleId = "rule-1",
                                        clientIP = "203.0.113.10",
                                        clientAsn = "64512",
                                        clientCountryName = "US",
                                        clientRequestPath = "/wp-login.php\r\nInjected",
                                        clientRequestHTTPMethodName = "POST",
                                        userAgent = "BadBot\nLineBreak",
                                    ),
                                    FirewallEventNodeDto(
                                        rayName = "ray-2",
                                        datetime = "2026-12-23T12:10:00Z",
                                        action = "managed_challenge",
                                        source = "botFight",
                                        ruleId = "rule-2",
                                        clientIP = "203.0.113.11",
                                        clientAsn = "64512",
                                        clientCountryName = "US",
                                        clientRequestPath = "/api/v1",
                                        clientRequestHTTPMethodName = "GET",
                                        userAgent = "Scanner/1.0",
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val result = repository.getFirewallSummary(
            zones = listOf(sampleZone),
            selectedZoneId = "z-1",
            timeRange = TimeRangeWindow.TWENTY_FOUR_HOURS,
        )

        assertTrue(result is AppResult.Success)
        val summary = (result as AppResult.Success).data
        assertEquals(2L, summary.totalCount)
        assertEquals(1L, summary.actionCounts["block"])
        assertEquals(1L, summary.actionCounts["managed_challenge"])
        assertEquals("US", summary.topCountries.first().first)
        assertEquals(2L, summary.topCountries.first().second)
        assertFalse(summary.events.first().userAgent.contains("\n"))
        assertFalse(summary.events.first().clientRequestPath.contains("\r"))
    }

    @Test
    fun `graphql permission error maps to forbidden`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { cacheDao.get("prof-1", any()) } returns null
        coEvery { api.queryFirewallEvents("Bearer test-token", any()) } returns Response.success(
            GraphQlResponseDto(
                data = null,
                errors = listOf(GraphQlErrorDto("does not have permission to access this resource")),
            ),
        )

        val result = repository.getFirewallSummary(
            zones = listOf(sampleZone),
            selectedZoneId = "z-1",
            timeRange = TimeRangeWindow.ONE_HOUR,
        )

        assertEquals(AppResult.Error(AppError.Forbidden), result)
    }

    @Test
    fun `setFirewallRuleEnabled fetches raw ruleset and preserves full expression description actionParameters ratelimit and logging`() = runTest {
        val rawExpression = "(http.request.uri.path contains \"admin   panel\" and " +
            "cf.threat_score gt 10 and ".repeat(12) +
            "not ip.src in {203.0.113.0/24})"
        val rawDescription = "Block   automated admin probes " +
            "and credential stuffing attempts ".repeat(5)
        val rawActionParameters = buildJsonObject {
            put("id", JsonPrimitive("34b1963943d04d66b647292f426f9063"))
        }
        val rawRateLimit = RulesetRateLimitDto(
            characteristics = listOf("cf.colo.id", "ip.src"),
            period = 60,
            requestsPerPeriod = 100,
            mitigationTimeout = 600,
        )
        val rawLogging = RulesetRuleLoggingDto(enabled = true)
        val rawRule = RulesetRuleDto(
            id = "rule-1",
            ref = "ref-rate-1",
            description = rawDescription,
            expression = rawExpression,
            action = "block",
            enabled = true,
            lastUpdated = "2026-12-31T00:00:00Z",
            actionParameters = rawActionParameters,
            logging = rawLogging,
            ratelimit = rawRateLimit,
        )
        val rulesetDto = RulesetDto(
            id = "rs-1",
            name = "default",
            phase = "http_ratelimit",
            rules = listOf(rawRule),
        )
        val sanitizedUiRule = FirewallRuleItem(
            id = "rule-1",
            rulesetId = "rs-1",
            ref = "ref-rate-1",
            phaseLabel = "Rate Limiting",
            description = LogSanitizer.sanitize(rawDescription, 128),
            expression = LogSanitizer.sanitize(rawExpression, 256),
            action = "block",
            enabled = true,
        )
        assertNotEquals(rawExpression, sanitizedUiRule.expression)
        assertNotEquals(rawDescription, sanitizedUiRule.description)

        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { api.getZoneRuleset("Bearer test-token", "z-1", "rs-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = rulesetDto),
        )
        val patchSlot = slot<PatchRulesetRuleRequestDto>()
        coEvery {
            api.patchRulesetRule("Bearer test-token", "z-1", "rs-1", "rule-1", capture(patchSlot))
        } returns Response.success(CloudflareResponseDto(success = true, result = rulesetDto))

        val res = repository.setFirewallRuleEnabled("z-1", sanitizedUiRule, false)

        assertEquals(AppResult.Success(Unit), res)
        assertEquals("block", patchSlot.captured.action)
        assertEquals(rawExpression, patchSlot.captured.expression)
        assertEquals(rawDescription, patchSlot.captured.description)
        assertFalse(patchSlot.captured.enabled)
        assertEquals("ref-rate-1", patchSlot.captured.ref)
        assertEquals(rawActionParameters, patchSlot.captured.actionParameters)
        assertEquals(rawRateLimit, patchSlot.captured.ratelimit)
        assertEquals(rawLogging, patchSlot.captured.logging)
    }

    @Test
    fun `setFirewallRuleEnabled fails closed when ruleset refetch fails`() = runTest {
        val uiRule = FirewallRuleItem(
            id = "rule-1",
            rulesetId = "rs-1",
            description = "Block rule",
            expression = "ip.src eq 203.0.113.10",
            action = "block",
            enabled = true,
        )
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { api.getZoneRuleset("Bearer test-token", "z-1", "rs-1") } returns Response.error(
            500,
            "{}".toResponseBody("application/json".toMediaType()),
        )

        val res = repository.setFirewallRuleEnabled("z-1", uiRule, false)

        assertTrue(res is AppResult.Error)
        coVerify(exactly = 0) { api.patchRulesetRule(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `setFirewallRuleEnabled fails closed when rule is missing from refetched ruleset`() = runTest {
        val uiRule = FirewallRuleItem(
            id = "rule-missing",
            rulesetId = "rs-1",
            description = "Block rule",
            expression = "ip.src eq 203.0.113.10",
            action = "block",
            enabled = true,
        )
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { api.getZoneRuleset("Bearer test-token", "z-1", "rs-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = RulesetDto(id = "rs-1", rules = emptyList())),
        )

        val res = repository.setFirewallRuleEnabled("z-1", uiRule, false)

        assertTrue(res is AppResult.Error)
        coVerify(exactly = 0) { api.patchRulesetRule(any(), any(), any(), any(), any()) }
    }
}
