package com.cfpanel.android.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.R
import com.cfpanel.android.core.data.CloudflareDiagnosticsRepository
import com.cfpanel.android.core.data.CloudflareGlobalStatus
import com.cfpanel.android.core.data.TokenVerificationRepository
import com.cfpanel.android.core.data.local.ProfileCacheCleaner
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import com.cfpanel.android.core.model.UserProfile
import com.cfpanel.android.core.security.ProfileSessionSideEffects
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TokenInspectionUiState(
    val profileId: String,
    val isReverifying: Boolean = false,
    val statusMessage: UiText? = null,
    val isError: Boolean = false,
)

data class ProfilesSessionUiState(
    val isLoaded: Boolean = false,
    val profiles: List<UserProfile> = emptyList(),
    val activeProfile: UserProfile? = null,
    val biometricLockEnabled: Boolean = false,
    val backgroundAlertsEnabled: Boolean = false,
    val attackAlertsEnabled: Boolean = false,
    val attackAlertThreshold: Int = 25,
    val attackAlertConfig: AttackAlertConfig = AttackAlertConfig(),
    val editModeEnabled: Boolean = false,
    val editCapabilities: EditCapabilities = EditCapabilities(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val customAlertRules: List<CustomAlertRule> = emptyList(),
    val tokenInspection: TokenInspectionUiState? = null,
    val cloudflareStatus: CloudflareGlobalStatus? = null,
    val statusBannerDismissed: Boolean = false,
) {
    val inspectedProfile: UserProfile?
        get() = tokenInspection?.let { insp -> profiles.firstOrNull { it.id == insp.profileId } }
}

@HiltViewModel
class ProfilesSessionViewModel @Inject constructor(
    private val profileVaultRepository: ProfileVaultRepository,
    private val profileCacheCleaner: ProfileCacheCleaner,
    private val profileSessionSideEffects: ProfileSessionSideEffects,
    private val tokenVerificationRepository: TokenVerificationRepository,
    private val diagnosticsRepository: CloudflareDiagnosticsRepository,
) : ViewModel() {

    private val _tokenInspection = MutableStateFlow<TokenInspectionUiState?>(null)
    private val _cloudflareStatus = MutableStateFlow<CloudflareGlobalStatus?>(null)
    private val _statusBannerDismissed = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            val statusRes = diagnosticsRepository.getCloudflareStatus(forceRefresh = false)
            if (statusRes is AppResult.Success) {
                _cloudflareStatus.value = statusRes.data
            }
        }
    }

    fun dismissStatusBanner() {
        _statusBannerDismissed.value = true
    }

    private data class SecurityPrefsSnapshot(
        val biometric: Boolean,
        val alerts: Boolean,
        val attackConfig: AttackAlertConfig,
        val editCapabilities: EditCapabilities,
        val themeMode: ThemeMode,
        val customRules: List<CustomAlertRule>,
    )

    private val securityPrefs = combine(
        combine(
            profileVaultRepository.biometricLockEnabled,
            profileVaultRepository.backgroundAlertsEnabled,
            profileVaultRepository.attackAlertConfig,
        ) { biometric, alerts, attackCfg -> Triple(biometric, alerts, attackCfg) },
        combine(
            profileVaultRepository.editCapabilities,
            profileVaultRepository.themeMode,
            profileVaultRepository.customAlertRules,
        ) { editCaps, themeMode, customRules -> Triple(editCaps, themeMode, customRules) },
    ) { (biometric, alerts, attackCfg), (editCaps, themeMode, customRules) ->
        SecurityPrefsSnapshot(biometric, alerts, attackCfg, editCaps, themeMode, customRules)
    }

    private val statusFlow = combine(_cloudflareStatus, _statusBannerDismissed) { status, dismissed ->
        status to dismissed
    }

    val uiState: StateFlow<ProfilesSessionUiState> = combine(
        profileVaultRepository.profiles,
        profileVaultRepository.activeProfile,
        securityPrefs,
        _tokenInspection,
        statusFlow,
    ) { profiles, activeProfile, prefs, inspection, (cfStatus, dismissed) ->
        ProfilesSessionUiState(
            isLoaded = true,
            profiles = profiles,
            activeProfile = activeProfile,
            biometricLockEnabled = prefs.biometric,
            backgroundAlertsEnabled = prefs.alerts,
            attackAlertsEnabled = prefs.attackConfig.enabled,
            attackAlertThreshold = prefs.attackConfig.thresholdPerHour,
            attackAlertConfig = prefs.attackConfig,
            editModeEnabled = prefs.editCapabilities.masterEnabled,
            editCapabilities = prefs.editCapabilities,
            themeMode = prefs.themeMode,
            customAlertRules = prefs.customRules,
            tokenInspection = inspection,
            cloudflareStatus = cfStatus,
            statusBannerDismissed = dismissed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfilesSessionUiState(),
    )

    fun selectProfile(profileId: String) {
        viewModelScope.launch {
            profileVaultRepository.setActiveProfile(profileId)
            profileSessionSideEffects.onProfileSelected(profileId)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            if (_tokenInspection.value?.profileId == profileId) {
                _tokenInspection.value = null
            }
            profileVaultRepository.deleteProfile(profileId)
            profileCacheCleaner.clearAllForProfile(profileId)
            val hasRemaining = profileVaultRepository.profiles.first().isNotEmpty()
            profileSessionSideEffects.onProfileDeleted(profileId, hasRemaining)
        }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            profileVaultRepository.setBiometricLockEnabled(enabled)
        }
    }

    fun setBackgroundAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            profileVaultRepository.setBackgroundAlertsEnabled(enabled)
        }
    }

    fun setAttackAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            profileVaultRepository.setAttackAlertsEnabled(enabled)
        }
    }

    fun setAttackAlertThreshold(threshold: Int) {
        viewModelScope.launch {
            profileVaultRepository.setAttackAlertThreshold(threshold)
        }
    }

    fun updateAttackAlertConfig(transform: (AttackAlertConfig) -> AttackAlertConfig) {
        viewModelScope.launch {
            profileVaultRepository.updateAttackAlertConfig(transform)
        }
    }

    fun setEditModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            profileVaultRepository.setEditModeEnabled(enabled)
        }
    }

    fun updateEditCapabilities(transform: (EditCapabilities) -> EditCapabilities) {
        viewModelScope.launch {
            profileVaultRepository.updateEditCapabilities(transform)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            profileVaultRepository.setThemeMode(mode)
        }
    }

    fun upsertCustomAlertRule(rule: CustomAlertRule) {
        viewModelScope.launch {
            val current = uiState.value.customAlertRules.toMutableList()
            val idx = current.indexOfFirst { it.id == rule.id }
            if (idx >= 0) current[idx] = rule else current.add(0, rule)
            profileVaultRepository.saveCustomAlertRules(current)
        }
    }

    fun toggleCustomAlertRule(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = uiState.value.customAlertRules.map {
                if (it.id == ruleId) it.copy(enabled = enabled) else it
            }
            profileVaultRepository.saveCustomAlertRules(updated)
        }
    }

    fun deleteCustomAlertRule(ruleId: String) {
        viewModelScope.launch {
            val updated = uiState.value.customAlertRules.filterNot { it.id == ruleId }
            profileVaultRepository.saveCustomAlertRules(updated)
        }
    }

    fun applyNonSensitiveBackup(payload: com.cfpanel.android.core.security.NonSensitivePrefsBackupPayload) {
        viewModelScope.launch {
            profileVaultRepository.setBackgroundAlertsEnabled(payload.backgroundAlertsEnabled)
            profileVaultRepository.updateAttackAlertConfig { payload.toAttackAlertConfig() }
            profileVaultRepository.updateEditCapabilities { payload.toEditCapabilities() }
            profileVaultRepository.setThemeMode(payload.toThemeMode())
            profileVaultRepository.saveCustomAlertRules(payload.customAlertRules)
        }
    }

    fun openTokenDetails(profileId: String) {
        _tokenInspection.value = TokenInspectionUiState(profileId = profileId)
    }

    fun closeTokenDetails() {
        _tokenInspection.value = null
    }

    fun reverifyProfileToken(profileId: String) {
        viewModelScope.launch {
            _tokenInspection.update {
                TokenInspectionUiState(profileId = profileId, isReverifying = true)
            }
            when (val tokenRes = profileVaultRepository.getTokenForProfile(profileId)) {
                is AppResult.Error -> {
                    _tokenInspection.value = TokenInspectionUiState(
                        profileId = profileId,
                        isReverifying = false,
                        statusMessage = tokenRes.error.toUiText(),
                        isError = true,
                    )
                }
                is AppResult.Success -> {
                    when (val verifyRes = tokenVerificationRepository.verifyToken(tokenRes.data)) {
                        is AppResult.Error -> {
                            _tokenInspection.value = TokenInspectionUiState(
                                profileId = profileId,
                                isReverifying = false,
                                statusMessage = verifyRes.error.toUiText(),
                                isError = true,
                            )
                        }
                        is AppResult.Success -> {
                            profileVaultRepository.updateProfileVerification(profileId, verifyRes.data)
                            _tokenInspection.value = TokenInspectionUiState(
                                profileId = profileId,
                                isReverifying = false,
                                statusMessage = UiText.Resource(R.string.profiles_token_reverified_ok),
                                isError = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
