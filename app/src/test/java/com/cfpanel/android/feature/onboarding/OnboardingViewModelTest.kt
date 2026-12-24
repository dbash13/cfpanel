package com.cfpanel.android.feature.onboarding

import com.cfpanel.android.core.data.TokenVerificationRepository
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.TokenVerification
import com.cfpanel.android.core.model.UserProfile
import com.cfpanel.android.core.security.ProfileVaultRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val verifyRepo = mockk<TokenVerificationRepository>()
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
    fun `toggling optional scopes updates generated read-only url`() {
        val vm = OnboardingViewModel(verifyRepo, vaultRepo)

        vm.onToggleWafScope(false)
        vm.onToggleZeroTrustScope(false)

        val decoded = URLDecoder.decode(vm.uiState.value.tokenCreationUrl, StandardCharsets.UTF_8.name())
        assertTrue(decoded.contains(""""key":"zone","type":"read""""))
        assertFalse(decoded.contains(""""key":"firewall_services""""))
        assertFalse(decoded.contains(""""key":"zero_trust""""))
        assertFalse(decoded.contains(""""type":"edit""""))
    }

    @Test
    fun `verify and save profile succeeds and clears token input`() = runTest {
        val verification = TokenVerification(tokenId = "tok-1", status = "active")
        val savedProfile = UserProfile(
            id = "prof-1",
            name = "Personal",
            tokenId = "tok-1",
            tokenStatus = "active",
            createdAtEpochMs = 1L,
        )
        coEvery { verifyRepo.verifyToken("fake-valid-token") } returns AppResult.Success(verification)
        coEvery { vaultRepo.saveProfile("Personal", "fake-valid-token", verification) } returns AppResult.Success(savedProfile)

        val vm = OnboardingViewModel(verifyRepo, vaultRepo)
        vm.onProfileNameChange("Personal")
        vm.onTokenInputChange("fake-valid-token")
        vm.verifyAndSaveProfile()
        advanceUntilIdle()

        assertEquals("", vm.uiState.value.tokenInput)
        assertEquals("prof-1", vm.uiState.value.completedProfileId)
        assertNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isVerifying)
    }

    @Test
    fun `unauthorized token displays error and does not save profile`() = runTest {
        coEvery { verifyRepo.verifyToken("fake-invalid-token") } returns AppResult.Error(AppError.Unauthorized)

        val vm = OnboardingViewModel(verifyRepo, vaultRepo)
        vm.onProfileNameChange("Personal")
        vm.onTokenInputChange("fake-invalid-token")
        vm.verifyAndSaveProfile()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.completedProfileId)
        coVerify(exactly = 0) { vaultRepo.saveProfile(any(), any(), any()) }
    }
}
