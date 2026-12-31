package com.cfpanel.android.feature.accounts

import com.cfpanel.android.core.data.AccountInsightsRepository
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.model.AccountAuditLogItem
import com.cfpanel.android.core.model.AccountInsightsOverview
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.KvKeyItem
import com.cfpanel.android.core.model.KvNamespaceItem
import com.cfpanel.android.core.model.PagesDeploymentItem
import com.cfpanel.android.core.model.PagesProjectItem
import com.cfpanel.android.core.model.WorkerScriptItem
import com.cfpanel.android.core.model.WorkerScriptSettings
import com.cfpanel.android.core.security.ProfileVaultRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountInsightsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val accountsRepo = mockk<AccountsRepository>()
    private val insightsRepo = mockk<AccountInsightsRepository>()
    private val vaultRepo = mockk<ProfileVaultRepository>()

    private val worker1 = WorkerScriptItem(id = "worker-1", usageModel = "bundled", accountId = "acc-1")
    private val pages1 = PagesProjectItem(
        id = "pages-1",
        name = "docs-site",
        subdomain = "docs.pages.dev",
        domains = listOf("docs.example.com"),
        productionBranch = "main",
        latestDeploymentStatus = "success",
        latestDeploymentStage = "deploy",
        latestDeploymentEnv = "production",
        latestDeploymentUrl = "https://docs.pages.dev",
        accountId = "acc-1",
    )
    private val kvNamespace1 = KvNamespaceItem(id = "ns-1", title = "Sessions", accountId = "acc-1")
    private val auditLog1 = AccountAuditLogItem(
        id = "log-1",
        actionType = "update",
        actionResult = true,
        actorEmail = "admin@example.com",
        actorIp = "203.0.113.10",
        actorType = "user",
        resourceType = "zone",
        resourceId = "z-1",
        timestamp = "2026-12-31T10:00:00Z",
        sourceInterface = "api",
        accountId = "acc-1",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `profile switch and logout reset entire AccountInsightsUiState`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        every { vaultRepo.activeProfileId } returns activeProfileFlow

        val acc1 = CloudflareAccount(id = "acc-1", name = "Alpha")
        val acc2 = CloudflareAccount(id = "acc-2", name = "Beta")
        coEvery { accountsRepo.getAccounts(any()) } answers {
            if (activeProfileFlow.value == "prof-1") {
                AppResult.Success(listOf(acc1))
            } else {
                AppResult.Success(listOf(acc2))
            }
        }
        coEvery { insightsRepo.getOverview("acc-1", any()) } returns AppResult.Success(
            AccountInsightsOverview(
                workers = listOf(worker1),
                pagesProjects = listOf(pages1),
                auditLogs = listOf(auditLog1),
                kvNamespaces = listOf(kvNamespace1),
            ),
        )
        coEvery { insightsRepo.getOverview("acc-2", any()) } returns AppResult.Success(AccountInsightsOverview())
        coEvery { insightsRepo.getWorkerSettings("acc-1", "worker-1") } returns AppResult.Success(
            WorkerScriptSettings(scriptName = "worker-1", logpush = true),
        )

        val vm = AccountInsightsViewModel(accountsRepo, insightsRepo, vaultRepo)
        advanceUntilIdle()

        vm.openAuditLogDetail(auditLog1)
        vm.openWorkerInspection(worker1)
        advanceUntilIdle()
        assertEquals(listOf(acc1), vm.uiState.value.accounts)
        assertEquals(auditLog1, vm.uiState.value.selectedAuditLog)
        assertEquals("worker-1", vm.uiState.value.selectedWorkerInspection?.worker?.id)

        // Switch profile -> stale inspection/audit/accounts cleared and replaced by prof-2
        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        assertEquals(listOf(acc2), vm.uiState.value.accounts)
        assertEquals("acc-2", vm.uiState.value.selectedAccountId)
        assertNull(vm.uiState.value.selectedAuditLog)
        assertNull(vm.uiState.value.selectedWorkerInspection)
        assertNull(vm.uiState.value.selectedPagesInspection)
        assertNull(vm.uiState.value.selectedKvInspection)

        // Logout (null profile) -> full default state
        activeProfileFlow.value = null
        advanceUntilIdle()

        assertEquals(AccountInsightsUiState(), vm.uiState.value)
    }

    @Test
    fun `delayed responses from previous profile are dropped after profile switch`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        every { vaultRepo.activeProfileId } returns activeProfileFlow

        val acc1 = CloudflareAccount(id = "acc-1", name = "Alpha")
        val acc2 = CloudflareAccount(id = "acc-2", name = "Beta")
        val delayedAccounts = CompletableDeferred<AppResult<List<CloudflareAccount>>>()
        val delayedWorkerSettings = CompletableDeferred<AppResult<WorkerScriptSettings>>()
        var initialLoadDone = false

        coEvery { accountsRepo.getAccounts(any()) } coAnswers {
            when {
                activeProfileFlow.value == "prof-2" -> AppResult.Success(listOf(acc2))
                !initialLoadDone -> {
                    initialLoadDone = true
                    AppResult.Success(listOf(acc1))
                }
                else -> delayedAccounts.await()
            }
        }
        coEvery { insightsRepo.getOverview("acc-1", any()) } returns AppResult.Success(
            AccountInsightsOverview(workers = listOf(worker1)),
        )
        coEvery { insightsRepo.getOverview("acc-2", any()) } returns AppResult.Success(AccountInsightsOverview())
        coEvery { insightsRepo.getWorkerSettings("acc-1", "worker-1") } coAnswers { delayedWorkerSettings.await() }

        val vm = AccountInsightsViewModel(accountsRepo, insightsRepo, vaultRepo)
        advanceUntilIdle()

        vm.openWorkerInspection(worker1)
        vm.refresh()
        runCurrent()

        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        delayedWorkerSettings.complete(AppResult.Success(WorkerScriptSettings(scriptName = "worker-1")))
        delayedAccounts.complete(AppResult.Success(listOf(acc1)))
        advanceUntilIdle()

        assertEquals(listOf(acc2), vm.uiState.value.accounts)
        assertNull(vm.uiState.value.selectedWorkerInspection)
    }

    @Test
    fun `rapid KV key inspection discards stale delayed value for earlier key`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        every { vaultRepo.activeProfileId } returns activeProfileFlow

        val acc1 = CloudflareAccount(id = "acc-1", name = "Alpha")
        coEvery { accountsRepo.getAccounts(any()) } returns AppResult.Success(listOf(acc1))
        coEvery { insightsRepo.getOverview("acc-1", any()) } returns AppResult.Success(
            AccountInsightsOverview(kvNamespaces = listOf(kvNamespace1)),
        )
        coEvery { insightsRepo.listKvKeys("acc-1", "ns-1") } returns AppResult.Success(
            listOf(KvKeyItem(name = "keyA"), KvKeyItem(name = "keyB")),
        )

        val keyADeferred = CompletableDeferred<AppResult<String>>()
        val keyBDeferred = CompletableDeferred<AppResult<String>>()
        coEvery { insightsRepo.getKvValue("acc-1", "ns-1", "keyA") } coAnswers { keyADeferred.await() }
        coEvery { insightsRepo.getKvValue("acc-1", "ns-1", "keyB") } coAnswers { keyBDeferred.await() }

        val vm = AccountInsightsViewModel(accountsRepo, insightsRepo, vaultRepo)
        advanceUntilIdle()

        vm.openKvInspection(kvNamespace1)
        advanceUntilIdle()

        vm.inspectKvKeyValue("keyA")
        runCurrent()
        vm.inspectKvKeyValue("keyB")
        runCurrent()

        keyBDeferred.complete(AppResult.Success("value-B"))
        advanceUntilIdle()
        keyADeferred.complete(AppResult.Success("value-A"))
        advanceUntilIdle()

        val kvState = vm.uiState.value.selectedKvInspection
        assertEquals("keyB", kvState?.selectedKey)
        assertEquals("value-B", kvState?.selectedValue)
        assertFalse(kvState?.isLoadingValue ?: true)
    }

    @Test
    fun `mutations abort without calling repository when active profile changes before execution`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        every { vaultRepo.activeProfileId } returns activeProfileFlow

        val acc1 = CloudflareAccount(id = "acc-1", name = "Alpha")
        val acc2 = CloudflareAccount(id = "acc-2", name = "Beta")
        coEvery { accountsRepo.getAccounts(any()) } answers {
            if (activeProfileFlow.value == "prof-1") AppResult.Success(listOf(acc1)) else AppResult.Success(listOf(acc2))
        }
        coEvery { insightsRepo.getOverview("acc-1", any()) } returns AppResult.Success(
            AccountInsightsOverview(workers = listOf(worker1), pagesProjects = listOf(pages1)),
        )
        coEvery { insightsRepo.getOverview("acc-2", any()) } returns AppResult.Success(AccountInsightsOverview())
        coEvery { insightsRepo.getWorkerSettings("acc-1", "worker-1") } returns AppResult.Success(
            WorkerScriptSettings(scriptName = "worker-1"),
        )
        coEvery { insightsRepo.getPagesDeployments("acc-1", "docs-site") } returns AppResult.Success(
            listOf(
                PagesDeploymentItem(
                    id = "dep-1",
                    environment = "production",
                    status = "failure",
                    stageName = "build",
                    url = "https://docs.pages.dev",
                    branch = "main",
                    commitMessage = "test",
                ),
            ),
        )

        val vm = AccountInsightsViewModel(accountsRepo, insightsRepo, vaultRepo)
        advanceUntilIdle()

        vm.openWorkerInspection(worker1)
        vm.openPagesInspection(pages1)
        advanceUntilIdle()

        vm.updateWorkerSetting(logpush = true)
        vm.retryPagesDeployment("dep-1")
        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        coVerify(exactly = 0) { insightsRepo.updateWorkerScriptSettings(any(), any(), any(), any()) }
        coVerify(exactly = 0) { insightsRepo.retryPagesDeployment(any(), any(), any()) }
    }
}
