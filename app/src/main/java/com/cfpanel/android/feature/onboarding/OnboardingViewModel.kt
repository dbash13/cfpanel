package com.cfpanel.android.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.R
import com.cfpanel.android.core.data.TokenVerificationRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.security.CloudflareTokenUrlBuilder
import com.cfpanel.android.core.security.CloudflareTokenUrlBuilder.MonitoringScope
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val profileName: String = "Primary",
    val tokenInput: String = "",
    val includeWafScope: Boolean = true,
    val includeZeroTrustScope: Boolean = true,
    val includeDeveloperScope: Boolean = true,
    val includeQuickEditScopes: Boolean = false,
    val editDnsScope: Boolean = true,
    val editZoneSecurityScope: Boolean = true,
    val editWafScope: Boolean = true,
    val editWorkersScope: Boolean = true,
    val isVerifying: Boolean = false,
    val errorMessage: UiText? = null,
    val completedProfileId: String? = null,
) {
    val selectedScopes: Set<MonitoringScope>
        get() = buildSet {
            addAll(CloudflareTokenUrlBuilder.coreReadOnlyScopes)
            if (includeWafScope) {
                addAll(CloudflareTokenUrlBuilder.wafReadOnlyScopes)
            }
            if (includeZeroTrustScope) {
                addAll(CloudflareTokenUrlBuilder.zeroTrustReadOnlyScopes)
            }
            if (includeDeveloperScope) {
                addAll(CloudflareTokenUrlBuilder.developerReadOnlyScopes)
            }
        }

    val tokenCreationUrl: String
        get() {
            val name = buildString {
                append("CF Panel")
                val trimmed = profileName.trim()
                if (trimmed.isNotEmpty()) {
                    append(" - ")
                    append(trimmed)
                }
                append(if (includeQuickEditScopes) " (Quick Edit)" else " (Read-Only)")
            }
            return if (includeQuickEditScopes) {
                val chosenEdits = buildSet {
                    if (editDnsScope) add(CloudflareTokenUrlBuilder.OptionalEditScope.ZONE_DNS)
                    if (editZoneSecurityScope) {
                        add(CloudflareTokenUrlBuilder.OptionalEditScope.ZONE_SETTINGS)
                        add(CloudflareTokenUrlBuilder.OptionalEditScope.CACHE_PURGE)
                    }
                    if (editWafScope) add(CloudflareTokenUrlBuilder.OptionalEditScope.ZONE_WAF)
                    if (editWorkersScope) add(CloudflareTokenUrlBuilder.OptionalEditScope.WORKERS_SCRIPTS)
                }
                CloudflareTokenUrlBuilder.buildTokenUrlWithOptionalEdits(
                    readScopes = selectedScopes,
                    editScopes = chosenEdits,
                    tokenName = name,
                )
            } else {
                CloudflareTokenUrlBuilder.buildReadOnlyTokenUrl(
                    scopes = selectedScopes,
                    tokenName = name,
                )
            }
        }
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val tokenVerificationRepository: TokenVerificationRepository,
    private val profileVaultRepository: ProfileVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun onProfileNameChange(value: String) {
        _uiState.update { it.copy(profileName = value, errorMessage = null) }
    }

    fun onTokenInputChange(value: String) {
        _uiState.update { it.copy(tokenInput = value, errorMessage = null) }
    }

    fun onToggleWafScope(enabled: Boolean) {
        _uiState.update { it.copy(includeWafScope = enabled) }
    }

    fun onToggleZeroTrustScope(enabled: Boolean) {
        _uiState.update { it.copy(includeZeroTrustScope = enabled) }
    }

    fun onToggleDeveloperScope(enabled: Boolean) {
        _uiState.update { it.copy(includeDeveloperScope = enabled) }
    }

    fun onToggleQuickEditScopes(enabled: Boolean) {
        _uiState.update { it.copy(includeQuickEditScopes = enabled) }
    }

    fun onToggleEditDnsScope(enabled: Boolean) {
        _uiState.update { it.copy(editDnsScope = enabled) }
    }

    fun onToggleEditZoneSecurityScope(enabled: Boolean) {
        _uiState.update { it.copy(editZoneSecurityScope = enabled) }
    }

    fun onToggleEditWafScope(enabled: Boolean) {
        _uiState.update { it.copy(editWafScope = enabled) }
    }

    fun onToggleEditWorkersScope(enabled: Boolean) {
        _uiState.update { it.copy(editWorkersScope = enabled) }
    }

    fun verifyAndSaveProfile() {
        val snapshot = _uiState.value
        val cleanName = snapshot.profileName.trim()
        val cleanToken = snapshot.tokenInput.trim()

        if (cleanName.isBlank()) {
            _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.onboarding_error_empty_name)) }
            return
        }
        if (cleanToken.isBlank()) {
            _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.onboarding_error_empty_token)) }
            return
        }
        if (snapshot.isVerifying) return

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifying = true, errorMessage = null) }
            when (val verifyResult = tokenVerificationRepository.verifyToken(cleanToken)) {
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isVerifying = false,
                            errorMessage = verifyResult.error.toUiText(),
                        )
                    }
                }
                is AppResult.Success -> {
                    when (
                        val saveResult = profileVaultRepository.saveProfile(
                            name = cleanName,
                            rawToken = cleanToken,
                            verification = verifyResult.data,
                        )
                    ) {
                        is AppResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isVerifying = false,
                                    errorMessage = saveResult.error.toUiText(),
                                )
                            }
                        }
                        is AppResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isVerifying = false,
                                    tokenInput = "",
                                    errorMessage = null,
                                    completedProfileId = saveResult.data.id,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun consumeCompletedNavigation() {
        _uiState.update { it.copy(completedProfileId = null) }
    }
}
