package com.cfpanel.android.feature.onboarding

import com.cfpanel.android.core.data.CloudflareDiagnosticsRepository
import com.cfpanel.android.core.data.TokenVerificationRepository
import com.cfpanel.android.core.data.local.ProfileCacheCleaner
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import com.cfpanel.android.core.model.UserProfile
import com.cfpanel.android.core.security.ProfileSessionSideEffects
import com.cfpanel.android.core.security.ProfileVaultRepository
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesSessionViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val vaultRepo = mockk<ProfileVaultRepository>()
    private val cacheCleaner = mockk<ProfileCacheCleaner>()
    private val sideEffects = mockk<ProfileSessionSideEffects>()
    private val tokenRepo = mockk<TokenVerificationRepository>()
    private val diagnosticsRepo = mockk<CloudflareDiagnosticsRepository>()

    private val profile1 = UserProfile(
        id = "prof-1",
        name = "Primary",
        tokenId = "tok-1",
        tokenStatus = "active",
        createdAtEpochMs = 1L,
    )
    private val profile2 = UserProfile(
        id = "prof-2",
        name = "Secondary",
        tokenId = "tok-2",
        tokenStatus = "active",
        createdAtEpochMs = 2L,
    )

    private lateinit var profilesFlow: MutableStateFlow<List<UserProfile>>
    private lateinit var activeProfileFlow: MutableStateFlow<UserProfile?>

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        profilesFlow = MutableStateFlow(listOf(profile1, profile2))
        activeProfileFlow = MutableStateFlow(profile1)

        every { vaultRepo.profiles } returns profilesFlow
        every { vaultRepo.activeProfile } returns activeProfileFlow
        every { vaultRepo.biometricLockEnabled } returns MutableStateFlow(false)
        every { vaultRepo.backgroundAlertsEnabled } returns MutableStateFlow(false)
        every { vaultRepo.attackAlertConfig } returns MutableStateFlow(AttackAlertConfig())
        every { vaultRepo.editCapabilities } returns MutableStateFlow(EditCapabilities())
        every { vaultRepo.themeMode } returns MutableStateFlow(ThemeMode.SYSTEM)
        every { vaultRepo.customAlertRules } returns MutableStateFlow(emptyList<CustomAlertRule>())

        coEvery { vaultRepo.setActiveProfile(any()) } just Runs
        coEvery { vaultRepo.deleteProfile(any()) } coAnswers {
            val id = firstArg<String>()
            val remaining = profilesFlow.value.filterNot { it.id == id }
            profilesFlow.value = remaining
            if (activeProfileFlow.value?.id == id) {
                activeProfileFlow.value = remaining.firstOrNull()
            }
        }
        coEvery { cacheCleaner.clearAllForProfile(any()) } just Runs
        every { sideEffects.onProfileSelected(any()) } just Runs
        every { sideEffects.onProfileDeleted(any(), any()) } just Runs
        coEvery { diagnosticsRepo.getCloudflareStatus(any()) } returns AppResult.Error(AppError.NetworkUnavailable)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): ProfilesSessionViewModel = ProfilesSessionViewModel(
        profileVaultRepository = vaultRepo,
        profileCacheCleaner = cacheCleaner,
        profileSessionSideEffects = sideEffects,
        tokenVerificationRepository = tokenRepo,
        diagnosticsRepository = diagnosticsRepo,
    )

    @Test
    fun `selectProfile updates active profile and triggers selection side effects`() = runTest(dispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.selectProfile("prof-2")
        advanceUntilIdle()

        coVerify(exactly = 1) { vaultRepo.setActiveProfile("prof-2") }
        verify(exactly = 1) { sideEffects.onProfileSelected("prof-2") }
    }

    @Test
    fun `deleteProfile with remaining profiles clears cache and reports hasRemainingProfiles true`() = runTest(dispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.openTokenDetails("prof-1")
        vm.deleteProfile("prof-1")
        advanceUntilIdle()

        assertNull(vm.uiState.value.tokenInspection)
        coVerify(exactly = 1) { vaultRepo.deleteProfile("prof-1") }
        coVerify(exactly = 1) { cacheCleaner.clearAllForProfile("prof-1") }
        verify(exactly = 1) { sideEffects.onProfileDeleted("prof-1", true) }
    }

    @Test
    fun `deleteProfile when last profile is removed reports hasRemainingProfiles false`() = runTest(dispatcher) {
        profilesFlow.value = listOf(profile1)
        val vm = createViewModel()
        advanceUntilIdle()

        vm.deleteProfile("prof-1")
        advanceUntilIdle()

        coVerify(exactly = 1) { vaultRepo.deleteProfile("prof-1") }
        coVerify(exactly = 1) { cacheCleaner.clearAllForProfile("prof-1") }
        verify(exactly = 1) { sideEffects.onProfileDeleted("prof-1", false) }
    }
}
