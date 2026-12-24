package com.cfpanel.android.feature.zerotrust

import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.ZeroTrustRepository
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.ZeroTrustOverview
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ZeroTrustViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val accountsRepo = mockk<AccountsRepository>()
    private val zeroTrustRepo = mockk<ZeroTrustRepository>()
    private val vaultRepo = mockk<ProfileVaultRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `auto selects first account and handles allPermissionsMissing overview`() = runTest {
        every { vaultRepo.activeProfileId } returns MutableStateFlow("prof-1")
        coEvery { accountsRepo.getAccounts(any()) } returns AppResult.Success(
            listOf(CloudflareAccount(id = "acc-1", name = "Main")),
        )
        coEvery { zeroTrustRepo.getOverview("acc-1", any(), any()) } returns AppResult.Success(
            ZeroTrustOverview(
                tunnelsPermissionMissing = true,
                accessPermissionMissing = true,
                gatewayPermissionMissing = true,
                usersPermissionMissing = true,
                devicesPermissionMissing = true,
            ),
        )

        val vm = ZeroTrustViewModel(accountsRepo, zeroTrustRepo, vaultRepo)
        advanceUntilIdle()

        assertEquals("acc-1", vm.uiState.value.selectedAccountId)
        assertTrue(vm.uiState.value.overview?.allPermissionsMissing == true)

        vm.onSelectSection(ZeroTrustSection.GATEWAY)
        assertEquals(ZeroTrustSection.GATEWAY, vm.uiState.value.selectedSection)
    }
}
