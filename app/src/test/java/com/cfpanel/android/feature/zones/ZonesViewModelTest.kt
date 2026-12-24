package com.cfpanel.android.feature.zones

import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.CloudflareDiagnosticsRepository
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.PaginatedZones
import com.cfpanel.android.core.security.ProfileVaultRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ZonesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val accountsRepo = mockk<AccountsRepository>()
    private val zonesRepo = mockk<ZonesRepository>()
    private val vaultRepo = mockk<ProfileVaultRepository>()
    private val diagnosticsRepo = mockk<CloudflareDiagnosticsRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads accounts and zones and filters pinned only`() = runTest(dispatcher) {
        every { vaultRepo.activeProfileId } returns MutableStateFlow("prof-1")
        coEvery { accountsRepo.getAccounts(any()) } returns AppResult.Success(
            listOf(CloudflareAccount(id = "acc-1", name = "Main")),
        )
        val z1 = CloudflareZone("z1", "a.example.com", "active", "acc-1", "Main", "Free", isPinned = true)
        val z2 = CloudflareZone("z2", "b.example.com", "active", "acc-1", "Main", "Free", isPinned = false)
        coEvery { zonesRepo.getZones(any(), any(), any(), any(), any()) } answers {
            AppResult.Success(
                PaginatedZones(zones = listOf(z1, z2), page = arg<Int>(3), totalPages = 3, totalCount = 60),
            )
        }

        val vm = ZonesViewModel(accountsRepo, zonesRepo, vaultRepo, diagnosticsRepo)
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.visibleZones.size)
        vm.onTogglePinnedOnly()
        assertEquals(listOf("z1"), vm.uiState.value.visibleZones.map { it.id })

        vm.goToPage(99)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.page)
    }
}
