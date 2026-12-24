package com.cfpanel.android.feature.zerotrust

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.ZeroTrustRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AccessApplication
import com.cfpanel.android.core.model.AccessPolicy
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.CloudflareTunnel
import com.cfpanel.android.core.model.GatewayRule
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.TunnelConfiguration
import com.cfpanel.android.core.model.ZeroTrustDevice
import com.cfpanel.android.core.model.ZeroTrustOverview
import com.cfpanel.android.core.model.ZeroTrustUser
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ZeroTrustSection(val label: String) {
    TUNNELS("Tunnels"),
    ACCESS("Access"),
    GATEWAY("Gateway"),
    USERS("Users"),
    DEVICES("Devices"),
}

data class TunnelInspectionState(
    val tunnel: CloudflareTunnel,
    val isLoading: Boolean = true,
    val configuration: TunnelConfiguration? = null,
    val error: UiText? = null,
)

data class AccessAppInspectionState(
    val app: AccessApplication,
    val isLoading: Boolean = true,
    val policies: List<AccessPolicy> = emptyList(),
    val error: UiText? = null,
)

data class ZeroTrustUiState(
    val isLoading: Boolean = false,
    val accounts: List<CloudflareAccount> = emptyList(),
    val selectedAccountId: String? = null,
    val selectedSection: ZeroTrustSection = ZeroTrustSection.TUNNELS,
    val timeRange: TimeRangeWindow = TimeRangeWindow.TWENTY_FOUR_HOURS,
    val accessFilterAllowed: Boolean? = null,
    val gatewayActionFilter: String = "all",
    val overview: ZeroTrustOverview? = null,
    val errorMessage: UiText? = null,
    val selectedTunnelInspection: TunnelInspectionState? = null,
    val selectedAppInspection: AccessAppInspectionState? = null,
    val selectedGatewayRule: GatewayRule? = null,
    val selectedUser: ZeroTrustUser? = null,
    val selectedDevice: ZeroTrustDevice? = null,
)

@HiltViewModel
class ZeroTrustViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository,
    private val zeroTrustRepository: ZeroTrustRepository,
    private val profileVaultRepository: ProfileVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ZeroTrustUiState())
    val uiState: StateFlow<ZeroTrustUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            profileVaultRepository.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    if (profileId != null) {
                        _uiState.update {
                            it.copy(
                                selectedAccountId = null,
                                overview = null,
                                selectedTunnelInspection = null,
                                selectedAppInspection = null,
                            )
                        }
                        loadAccountsAndOverview(forceRefresh = false)
                    }
                }
        }
    }

    fun refresh() {
        loadAccountsAndOverview(forceRefresh = true)
    }

    fun onSelectAccount(accountId: String?) {
        if (accountId == null || accountId == _uiState.value.selectedAccountId) return
        _uiState.update {
            it.copy(
                selectedAccountId = accountId,
                selectedTunnelInspection = null,
                selectedAppInspection = null,
            )
        }
        loadOverview(accountId, forceRefresh = false)
    }

    fun onSelectSection(section: ZeroTrustSection) {
        _uiState.update { it.copy(selectedSection = section) }
    }

    fun onSelectTimeRange(range: TimeRangeWindow) {
        if (_uiState.value.timeRange == range) return
        _uiState.update { it.copy(timeRange = range) }
        _uiState.value.selectedAccountId?.let { loadOverview(it, forceRefresh = false) }
    }

    fun onSelectAccessFilter(allowed: Boolean?) {
        _uiState.update { it.copy(accessFilterAllowed = allowed) }
    }

    fun onSelectGatewayActionFilter(action: String) {
        _uiState.update { it.copy(gatewayActionFilter = action) }
    }

    fun openTunnelInspection(tunnel: CloudflareTunnel) {
        val accountId = _uiState.value.selectedAccountId ?: return
        _uiState.update {
            it.copy(selectedTunnelInspection = TunnelInspectionState(tunnel = tunnel, isLoading = true))
        }
        viewModelScope.launch {
            when (val res = zeroTrustRepository.getTunnelConfiguration(accountId, tunnel.id)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedTunnelInspection = TunnelInspectionState(
                                tunnel = tunnel,
                                isLoading = false,
                                configuration = res.data,
                            ),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            selectedTunnelInspection = TunnelInspectionState(
                                tunnel = tunnel,
                                isLoading = false,
                                error = res.error.toUiText(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun closeTunnelInspection() {
        _uiState.update { it.copy(selectedTunnelInspection = null) }
    }

    fun openAppInspection(app: AccessApplication) {
        val accountId = _uiState.value.selectedAccountId ?: return
        _uiState.update {
            it.copy(selectedAppInspection = AccessAppInspectionState(app = app, isLoading = true))
        }
        viewModelScope.launch {
            when (val res = zeroTrustRepository.getAccessAppPolicies(accountId, app.id)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedAppInspection = AccessAppInspectionState(
                                app = app,
                                isLoading = false,
                                policies = res.data,
                            ),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            selectedAppInspection = AccessAppInspectionState(
                                app = app,
                                isLoading = false,
                                error = res.error.toUiText(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun closeAppInspection() {
        _uiState.update { it.copy(selectedAppInspection = null) }
    }

    fun openGatewayRuleDetail(rule: GatewayRule) {
        _uiState.update { it.copy(selectedGatewayRule = rule) }
    }

    fun closeGatewayRuleDetail() {
        _uiState.update { it.copy(selectedGatewayRule = null) }
    }

    fun openUserDetail(user: ZeroTrustUser) {
        _uiState.update { it.copy(selectedUser = user) }
    }

    fun closeUserDetail() {
        _uiState.update { it.copy(selectedUser = null) }
    }

    fun openDeviceDetail(device: ZeroTrustDevice) {
        _uiState.update { it.copy(selectedDevice = device) }
    }

    fun closeDeviceDetail() {
        _uiState.update { it.copy(selectedDevice = null) }
    }

    private fun loadAccountsAndOverview(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val accResult = accountsRepository.getAccounts(forceRefresh = forceRefresh)) {
                is AppResult.Success -> {
                    val accounts = accResult.data
                    val accountId = _uiState.value.selectedAccountId
                        ?.takeIf { id -> accounts.any { it.id == id } }
                        ?: accounts.firstOrNull()?.id
                    _uiState.update { it.copy(accounts = accounts, selectedAccountId = accountId) }
                    if (accountId != null) {
                        fetchOverview(accountId, forceRefresh)
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = accResult.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    private fun loadOverview(accountId: String, forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            fetchOverview(accountId, forceRefresh)
        }
    }

    private suspend fun fetchOverview(accountId: String, forceRefresh: Boolean) {
        when (
            val result = zeroTrustRepository.getOverview(
                accountId = accountId,
                timeRange = _uiState.value.timeRange,
                forceRefresh = forceRefresh,
            )
        ) {
            is AppResult.Success -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        overview = result.data,
                        errorMessage = null,
                    )
                }
            }
            is AppResult.Error -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.error.toUiText(),
                    )
                }
            }
        }
    }
}
