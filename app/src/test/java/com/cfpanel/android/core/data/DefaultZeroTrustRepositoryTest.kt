package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.TunnelConnectionDto
import com.cfpanel.android.core.network.TunnelDto
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class DefaultZeroTrustRepositoryTest {

    private val api = mockk<CloudflareApi>()
    private val authProvider = mockk<ActiveAuthProvider>()
    private val cacheDao = mockk<CacheSnapshotDao>(relaxed = true)
    private val json = Json { ignoreUnknownKeys = true }

    private val repository = DefaultZeroTrustRepository(
        cloudflareApi = api,
        activeAuthProvider = authProvider,
        cacheSnapshotDao = cacheDao,
        json = json,
    )

    private val auth = ActiveAuthContext(profileId = "prof-1", bearerHeader = "Bearer test-token")

    @Test
    fun `partial 403 permissions degrade gracefully without breaking tunnels`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { cacheDao.get("prof-1", any()) } returns null
        coEvery { api.listTunnels("Bearer test-token", "acc-1", any(), any()) } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = listOf(
                    TunnelDto(
                        id = "tun-1",
                        name = "prod-edge",
                        status = "healthy",
                        connections = listOf(
                            TunnelConnectionDto(id = "c1", clientVersion = "2026.10.0"),
                            TunnelConnectionDto(id = "c2", clientVersion = "2026.10.0"),
                        ),
                    ),
                ),
            ),
        )
        val forbiddenBody = "{}".toResponseBody("application/json".toMediaType())
        coEvery { api.listAccessApps("Bearer test-token", "acc-1", any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listAccessAuditLogs("Bearer test-token", "acc-1", any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.queryGatewayAnalytics("Bearer test-token", any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listGatewayRules("Bearer test-token", "acc-1") } returns Response.error(403, forbiddenBody)
        coEvery { api.listZeroTrustUsers("Bearer test-token", "acc-1", any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listZeroTrustDevices("Bearer test-token", "acc-1") } returns Response.error(403, forbiddenBody)

        val result = repository.getOverview("acc-1", TimeRangeWindow.TWENTY_FOUR_HOURS)

        assertTrue(result is AppResult.Success)
        val overview = (result as AppResult.Success).data
        assertFalse(overview.allPermissionsMissing)
        assertFalse(overview.tunnelsPermissionMissing)
        assertTrue(overview.accessPermissionMissing)
        assertTrue(overview.gatewayPermissionMissing)
        assertEquals(1, overview.tunnels.size)
        assertEquals(2, overview.tunnels.single().activeConnections)
        assertEquals(listOf("2026.10.0"), overview.tunnels.single().clientVersions)
    }

    @Test
    fun `all 403 responses flag allPermissionsMissing`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { cacheDao.get("prof-1", any()) } returns null
        val forbiddenBody = "{}".toResponseBody("application/json".toMediaType())
        coEvery { api.listTunnels(any(), any(), any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listAccessApps(any(), any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listAccessAuditLogs(any(), any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.queryGatewayAnalytics(any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listGatewayRules(any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listZeroTrustUsers(any(), any(), any()) } returns Response.error(403, forbiddenBody)
        coEvery { api.listZeroTrustDevices(any(), any()) } returns Response.error(403, forbiddenBody)

        val result = repository.getOverview("acc-1", TimeRangeWindow.TWENTY_FOUR_HOURS)

        assertTrue(result is AppResult.Success)
        assertTrue((result as AppResult.Success).data.allPermissionsMissing)
    }
}
