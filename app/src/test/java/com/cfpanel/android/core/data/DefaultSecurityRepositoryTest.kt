package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.FirewallEventNodeDto
import com.cfpanel.android.core.network.FirewallGraphQlData
import com.cfpanel.android.core.network.FirewallViewerDto
import com.cfpanel.android.core.network.FirewallZoneNodeDto
import com.cfpanel.android.core.network.GraphQlErrorDto
import com.cfpanel.android.core.network.GraphQlResponseDto
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
