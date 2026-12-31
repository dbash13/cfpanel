package com.cfpanel.android.feature.accounts

import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.SecurityRepository
import com.cfpanel.android.core.data.ZeroTrustRepository
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.CloudflareTunnel
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.FirewallSummary
import com.cfpanel.android.core.model.OriginMetric
import com.cfpanel.android.core.model.PaginatedZones
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.ZeroTrustOverview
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickToolsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val accountsRepo = mockk<AccountsRepository>()
    private val zonesRepo = mockk<ZonesRepository>()
    private val securityRepo = mockk<SecurityRepository>()
    private val zeroTrustRepo = mockk<ZeroTrustRepository>()
    private val vaultRepo = mockk<ProfileVaultRepository>()

    private val zone1 = CloudflareZone(
        id = "z-1",
        name = "alpha.example.com",
        status = "active",
        accountId = "acc-1",
        accountName = "Alpha",
        planName = "Pro",
        isPinned = true,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun stubHappyProfileData() {
        coEvery { accountsRepo.getAccounts(any()) } returns AppResult.Success(
            listOf(CloudflareAccount(id = "acc-1", name = "Alpha")),
        )
        coEvery { zonesRepo.getZones(any(), any(), any(), any(), any()) } returns AppResult.Success(
            PaginatedZones(zones = listOf(zone1), page = 1, totalPages = 1, totalCount = 1),
        )
        coEvery { securityRepo.getFirewallSummary(any(), any(), any(), any()) } returns AppResult.Success(
            FirewallSummary(
                events = emptyList(),
                buckets = emptyList(),
                totalCount = 12L,
                topCountries = emptyList(),
                actionCounts = mapOf("block" to 12L),
                topBlockedIps = listOf(OriginMetric(label = "203.0.113.5", count = 8L)),
            ),
        )
        coEvery { zeroTrustRepo.getOverview(any(), any(), any()) } returns AppResult.Success(
            ZeroTrustOverview(
                tunnels = listOf(CloudflareTunnel(id = "t-1", name = "edge-tunnel", status = "down")),
            ),
        )
    }

    private fun createViewModel(activeProfileFlow: MutableStateFlow<String?>): QuickToolsViewModel {
        every { vaultRepo.activeProfileId } returns activeProfileFlow
        return QuickToolsViewModel(
            accountsRepository = accountsRepo,
            zonesRepository = zonesRepo,
            securityRepository = securityRepo,
            zeroTrustRepository = zeroTrustRepo,
            profileVaultRepository = vaultRepo,
        )
    }

    @Test
    fun `switching profile or logging out resets incidentState and searchState`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        stubHappyProfileData()

        val vm = createViewModel(activeProfileFlow)
        advanceUntilIdle()

        vm.loadIncidentSnapshot()
        vm.openGlobalSearch()
        vm.onSearchQueryChange("alpha")
        advanceUntilIdle()

        assertEquals(listOf(zone1), vm.incidentState.value.pinnedZones)
        assertEquals(12L, vm.incidentState.value.blockedLastHour)
        assertTrue(vm.searchState.value.allItems.isNotEmpty())
        assertEquals("alpha", vm.searchState.value.query)

        // Switching profile resets both states
        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        assertEquals(IncidentSnapshotUiState(), vm.incidentState.value)
        assertEquals(GlobalSearchUiState(), vm.searchState.value)

        // Reload on prof-2 then emit null (logout) -> resets again
        vm.loadIncidentSnapshot()
        vm.openGlobalSearch()
        advanceUntilIdle()
        assertEquals(listOf(zone1), vm.incidentState.value.pinnedZones)

        activeProfileFlow.value = null
        advanceUntilIdle()

        assertEquals(IncidentSnapshotUiState(), vm.incidentState.value)
        assertEquals(GlobalSearchUiState(), vm.searchState.value)
    }

    @Test
    fun `cold start read succeeds for initial profile and delayed responses drop after switch`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        stubHappyProfileData()

        // Cold-start read invoked immediately before init collector runs
        val coldStartVm = createViewModel(activeProfileFlow)
        coldStartVm.loadIncidentSnapshot()
        advanceUntilIdle()

        assertEquals(listOf(zone1), coldStartVm.incidentState.value.pinnedZones)
        assertEquals(12L, coldStartVm.incidentState.value.blockedLastHour)

        // Delayed response drop when activeProfileId changes mid-flight
        val delayedWaf = CompletableDeferred<AppResult<FirewallSummary>>()
        coEvery {
            securityRepo.getFirewallSummary(any(), any(), TimeRangeWindow.ONE_HOUR, any())
        } coAnswers { delayedWaf.await() }
        val delayedSearchWaf = CompletableDeferred<AppResult<FirewallSummary>>()
        coEvery {
            securityRepo.getFirewallSummary(any(), any(), TimeRangeWindow.TWENTY_FOUR_HOURS, any())
        } coAnswers { delayedSearchWaf.await() }

        coldStartVm.loadIncidentSnapshot()
        coldStartVm.openGlobalSearch()
        runCurrent()

        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        delayedWaf.complete(
            AppResult.Success(
                FirewallSummary(
                    events = emptyList(),
                    buckets = emptyList(),
                    totalCount = 99L,
                    topCountries = emptyList(),
                    actionCounts = emptyMap(),
                ),
            ),
        )
        delayedSearchWaf.complete(
            AppResult.Success(
                FirewallSummary(
                    events = emptyList(),
                    buckets = emptyList(),
                    totalCount = 50L,
                    topCountries = emptyList(),
                    actionCounts = emptyMap(),
                    topBlockedIps = listOf(OriginMetric(label = "203.0.113.99", count = 50L)),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(IncidentSnapshotUiState(), coldStartVm.incidentState.value)
        assertEquals(GlobalSearchUiState(), coldStartVm.searchState.value)
    }

    @Test
    fun `single-zone defense mutations abort when active profile is null or switches before execution`() = runTest(dispatcher) {
        val nullProfileFlow = MutableStateFlow<String?>(null)
        val nullVm = createViewModel(nullProfileFlow)
        advanceUntilIdle()

        nullVm.enableUnderAttackOnZone("z-1")
        nullVm.purgeCacheOnZone("z-1")
        advanceUntilIdle()

        coVerify(exactly = 0) { zonesRepo.setZoneSecurityLevel(any(), any()) }
        coVerify(exactly = 0) { zonesRepo.purgeZoneCache(any()) }

        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        stubHappyProfileData()
        val vm = createViewModel(activeProfileFlow)
        advanceUntilIdle()

        vm.enableUnderAttackOnZone("z-1")
        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        vm.purgeCacheOnZone("z-1")
        activeProfileFlow.value = "prof-3"
        advanceUntilIdle()

        coVerify(exactly = 0) { zonesRepo.setZoneSecurityLevel(any(), any()) }
        coVerify(exactly = 0) { zonesRepo.purgeZoneCache(any()) }
    }

    @Test
    fun `bulk pinned defense mutations abort when active profile switches before execution`() = runTest(dispatcher) {
        val activeProfileFlow = MutableStateFlow<String?>("prof-1")
        stubHappyProfileData()

        val vm = createViewModel(activeProfileFlow)
        advanceUntilIdle()
        vm.loadIncidentSnapshot()
        advanceUntilIdle()

        vm.enableUnderAttackOnAllPinned()
        activeProfileFlow.value = "prof-2"
        advanceUntilIdle()

        vm.loadIncidentSnapshot()
        advanceUntilIdle()
        vm.purgeCacheOnAllPinned()
        activeProfileFlow.value = "prof-3"
        advanceUntilIdle()

        vm.loadIncidentSnapshot()
        advanceUntilIdle()
        vm.blockIpOnAllPinned("203.0.113.5")
        activeProfileFlow.value = null
        advanceUntilIdle()

        coVerify(exactly = 0) { zonesRepo.setZoneSecurityLevel(any(), any()) }
        coVerify(exactly = 0) { zonesRepo.purgeZoneCache(any()) }
        coVerify(exactly = 0) { securityRepo.createIpAccessBlockRule(any(), any(), any()) }
    }
}
