package com.cfpanel.android.core.data

import com.cfpanel.android.core.data.local.CacheSnapshotDao
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.network.AccountAuditLogDto
import com.cfpanel.android.core.network.AuditLogActionDto
import com.cfpanel.android.core.network.AuditLogActorDto
import com.cfpanel.android.core.network.AuditLogResourceDto
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.PagesDeploymentDto
import com.cfpanel.android.core.network.PagesProjectDto
import com.cfpanel.android.core.network.PagesStageDto
import com.cfpanel.android.core.network.WorkerScriptDto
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

class DefaultAccountInsightsRepositoryTest {

    private val api = mockk<CloudflareApi>()
    private val authProvider = mockk<ActiveAuthProvider>()
    private val cacheDao = mockk<CacheSnapshotDao>(relaxed = true)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val repository = DefaultAccountInsightsRepository(
        cloudflareApi = api,
        activeAuthProvider = authProvider,
        cacheSnapshotDao = cacheDao,
        json = json,
    )

    private val auth = ActiveAuthContext(profileId = "prof-1", bearerHeader = "Bearer test-token")

    @Test
    fun `loads workers, pages, and audit logs with independent 403 degradation`() = runTest {
        coEvery { authProvider.getActiveAuth() } returns AppResult.Success(auth)
        coEvery { cacheDao.get("prof-1", any()) } returns null
        coEvery { api.listWorkerScripts("Bearer test-token", "acc-1") } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = listOf(WorkerScriptDto(id = "api-edge", usageModel = "bundled")),
            ),
        )
        coEvery { api.listPagesProjects("Bearer test-token", "acc-1") } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = listOf(
                    PagesProjectDto(
                        id = "p-1",
                        name = "docs-site",
                        subdomain = "docs-site.pages.dev",
                        productionBranch = "main",
                        latestDeployment = PagesDeploymentDto(
                            id = "dep-1",
                            environment = "production",
                            latestStage = PagesStageDto(name = "deploy", status = "success"),
                        ),
                    ),
                ),
            ),
        )
        coEvery { api.listAccountAuditLogs("Bearer test-token", "acc-1", any()) } returns Response.error(
            403,
            "{}".toResponseBody("application/json".toMediaType()),
        )
        coEvery { api.listR2Buckets("Bearer test-token", "acc-1") } returns Response.error(
            403,
            "{}".toResponseBody("application/json".toMediaType()),
        )
        coEvery { api.listKvNamespaces("Bearer test-token", "acc-1", any()) } returns Response.error(
            403,
            "{}".toResponseBody("application/json".toMediaType()),
        )

        val res = repository.getOverview("acc-1")

        assertTrue(res is AppResult.Success)
        val data = (res as AppResult.Success).data
        assertEquals(1, data.workers.size)
        assertEquals("api-edge", data.workers.single().id)
        assertEquals(1, data.pagesProjects.size)
        assertEquals("success", data.pagesProjects.single().latestDeploymentStatus)
        assertTrue(data.auditLogsPermissionMissing)
        assertFalse(data.workersPermissionMissing)
        assertFalse(data.pagesPermissionMissing)
    }
}
