package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.data.local.CacheSnapshotEntity
import com.cfpanel.android.core.data.local.PinnedZoneDao
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.CloudflareResultInfoDto
import com.cfpanel.android.core.network.ZoneAccountRefDto
import com.cfpanel.android.core.network.ZoneDto
import com.cfpanel.android.core.network.ZonePlanRefDto
import com.cfpanel.android.core.network.ZoneSettingDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class DefaultZonesRepositoryTest {

    private val api = mockk<CloudflareApi>()
    private val authProvider = mockk<ActiveAuthProvider>()
    private val cacheDao = mockk<CacheSnapshotDao>(relaxed = true)
    private val pinnedDao = mockk<PinnedZoneDao>(relaxed = true)
    private val json = Json { ignoreUnknownKeys = true }

    private val repository = DefaultZonesRepository(
        cloudflareApi = api,
        activeAuthProvider = authProvider,
        cacheSnapshotDao = cacheDao,
        pinnedZoneDao = pinnedDao,
        json = json,
    )

    private val auth = ActiveAuthContext(profileId = "prof-1", bearerHeader = "Bearer test-token")

    @Test
    fun `pinned zones are sorted first and cached`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { pinnedDao.getPinnedZoneIds("prof-1") } returns listOf("z-2")
        coEvery { cacheDao.get("prof-1", any()) } returns null
        coEvery {
            api.listZones(
                authorization = "Bearer test-token",
                accountId = null,
                status = null,
                nameContains = null,
                page = 1,
                perPage = 25,
            )
        } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = listOf(
                    ZoneDto(
                        id = "z-1",
                        name = "alpha.example.com",
                        status = "active",
                        account = ZoneAccountRefDto("acc-1", "Main"),
                        plan = ZonePlanRefDto("Pro"),
                    ),
                    ZoneDto(
                        id = "z-2",
                        name = "beta.example.com",
                        status = "active",
                        account = ZoneAccountRefDto("acc-1", "Main"),
                        plan = ZonePlanRefDto("Free"),
                    ),
                ),
                resultInfo = CloudflareResultInfoDto(page = 1, totalPages = 2, totalCount = 30),
            ),
        )

        val result = repository.getZones()

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(2, data.zones.size)
        assertEquals("z-2", data.zones[0].id)
        assertTrue(data.zones[0].isPinned)
        assertFalse(data.zones[1].isPinned)
        assertEquals(2, data.totalPages)
        assertFalse(data.isFromCache)
        coVerify(exactly = 1) { cacheDao.upsert(any()) }
    }

    @Test
    fun `offline falls back to stale cached snapshot`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { pinnedDao.getPinnedZoneIds("prof-1") } returns emptyList()
        val stalePayload = json.encodeToString(
            CloudflareResponseDto(
                success = true,
                result = listOf(
                    ZoneDto(id = "z-cached", name = "cached.example.com", status = "active"),
                ),
            ),
        )
        coEvery { cacheDao.get("prof-1", any()) } returns CacheSnapshotEntity(
            profileId = "prof-1",
            cacheKey = "zones_all_all__p1",
            payloadJson = stalePayload,
            savedAtEpochMs = 0L, // expired TTL
        )
        coEvery { api.listZones(any(), any(), any(), any(), any(), any()) } throws IOException("Offline")

        val result = repository.getZones()

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertTrue(data.isFromCache)
        assertEquals("cached.example.com", data.zones.single().name)
    }

    @Test
    fun `zone detail gracefully flags missing analytics permission on 403`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { api.getZoneSslSetting("Bearer test-token", "z-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = ZoneSettingDto(id = "ssl", value = "strict")),
        )
        coEvery { api.getZoneSecurityLevel("Bearer test-token", "z-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = ZoneSettingDto(id = "security_level", value = "medium")),
        )
        coEvery { api.getZoneAlwaysUseHttps("Bearer test-token", "z-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = ZoneSettingDto(id = "always_use_https", value = "on")),
        )
        coEvery { api.getZoneMinTlsVersion("Bearer test-token", "z-1") } returns Response.success(
            CloudflareResponseDto(success = true, result = ZoneSettingDto(id = "min_tls_version", value = "1.2")),
        )
        coEvery { api.listZoneDnsRecords("Bearer test-token", "z-1", any()) } returns Response.success(
            CloudflareResponseDto(success = true, result = emptyList()),
        )
        coEvery { api.listZoneCertificatePacks("Bearer test-token", "z-1", any()) } returns Response.success(
            CloudflareResponseDto(success = true, result = emptyList()),
        )
        coEvery { api.getZonePhaseRuleset("Bearer test-token", "z-1", any()) } returns Response.error(
            404,
            "{}".toResponseBody("application/json".toMediaType()),
        )
        coEvery { api.queryZoneTraffic("Bearer test-token", any()) } returns Response.error(
            403,
            "{}".toResponseBody("application/json".toMediaType()),
        )

        val zone = com.cfpanel.android.core.model.CloudflareZone(
            id = "z-1",
            name = "example.com",
            status = "active",
            accountId = "acc-1",
            accountName = "Main",
            planName = "Pro",
        )
        val result = repository.getZoneDetail(zone)

        assertTrue(result is AppResult.Success)
        val detail = (result as AppResult.Success).data
        assertEquals("strict", detail.sslMode)
        assertEquals("medium", detail.securityLevel)
        assertEquals("on", detail.alwaysUseHttps)
        assertEquals("1.2", detail.minTlsVersion)
        assertTrue(detail.trafficPermissionMissing)
        assertEquals(null, detail.traffic24h)
    }
}
