package com.cfpanel.android.feature.zones

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.CloudflareDiagnosticsRepository
import com.cfpanel.android.core.data.EdgeProbeResult
import com.cfpanel.android.core.data.LiveDnsLookupResult
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.AuditQuickFixAction
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.DnsRecordItem
import com.cfpanel.android.core.model.ZoneDetail
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EdgeProbeUiState(
    val isLoading: Boolean = false,
    val result: EdgeProbeResult? = null,
    val error: UiText? = null,
)

data class LiveDnsCheckState(
    val isLoading: Boolean = false,
    val result: LiveDnsLookupResult? = null,
    val error: UiText? = null,
)

data class ZonesUiState(
    val isLoading: Boolean = false,
    val accounts: List<CloudflareAccount> = emptyList(),
    val zones: List<CloudflareZone> = emptyList(),
    val selectedAccountId: String? = null,
    val selectedStatus: String = "all",
    val searchQuery: String = "",
    val showPinnedOnly: Boolean = false,
    val page: Int = 1,
    val totalPages: Int = 1,
    val totalCount: Int = 0,
    val isFromCache: Boolean = false,
    val errorMessage: UiText? = null,
    val selectedZoneDetail: ZoneDetail? = null,
    val isLoadingDetail: Boolean = false,
    val isPerformingAction: Boolean = false,
    val actionFeedback: UiText? = null,
    val liveDnsChecks: Map<String, LiveDnsCheckState> = emptyMap(),
    val edgeProbe: EdgeProbeUiState = EdgeProbeUiState(),
) {
    val visibleZones: List<CloudflareZone>
        get() = if (showPinnedOnly) zones.filter { it.isPinned } else zones
}

@HiltViewModel
class ZonesViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository,
    private val zonesRepository: ZonesRepository,
    private val profileVaultRepository: ProfileVaultRepository,
    private val diagnosticsRepository: CloudflareDiagnosticsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ZonesUiState())
    val uiState: StateFlow<ZonesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            profileVaultRepository.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    if (profileId != null) {
                        _uiState.update {
                            it.copy(
                                selectedAccountId = null,
                                page = 1,
                                selectedZoneDetail = null,
                            )
                        }
                        loadAccountsAndZones(forceRefresh = false)
                    }
                }
        }
    }

    fun refresh() {
        loadAccountsAndZones(forceRefresh = true)
    }

    fun onSelectAccount(accountId: String?) {
        _uiState.update { it.copy(selectedAccountId = accountId, page = 1) }
        loadZones(forceRefresh = false)
    }

    fun onSelectStatus(status: String) {
        _uiState.update { it.copy(selectedStatus = status, page = 1) }
        loadZones(forceRefresh = false)
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query, page = 1) }
        loadZones(forceRefresh = false)
    }

    fun onTogglePinnedOnly() {
        _uiState.update { it.copy(showPinnedOnly = !it.showPinnedOnly) }
    }

    fun goToPage(targetPage: Int) {
        val bounded = targetPage.coerceIn(1, _uiState.value.totalPages)
        if (bounded == _uiState.value.page) return
        _uiState.update { it.copy(page = bounded) }
        loadZones(forceRefresh = false)
    }

    fun togglePinZone(zoneId: String) {
        viewModelScope.launch {
            val result = zonesRepository.togglePinZone(zoneId)
            if (result is AppResult.Success) {
                val isPinned = result.data
                _uiState.update { state ->
                    val updated = state.zones
                        .map { if (it.id == zoneId) it.copy(isPinned = isPinned) else it }
                        .sortedByDescending { it.isPinned }
                    state.copy(zones = updated)
                }
            }
        }
    }

    fun openZoneDetail(zone: CloudflareZone) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedZoneDetail = ZoneDetail(zone = zone),
                    isLoadingDetail = true,
                )
            }
            when (val detailResult = zonesRepository.getZoneDetail(zone)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedZoneDetail = detailResult.data,
                            isLoadingDetail = false,
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoadingDetail = false) }
                }
            }
        }
    }

    fun closeZoneDetail() {
        _uiState.update {
            it.copy(
                selectedZoneDetail = null,
                isLoadingDetail = false,
                actionFeedback = null,
                liveDnsChecks = emptyMap(),
                edgeProbe = EdgeProbeUiState(),
            )
        }
    }

    fun probeZoneEdge(domain: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(edgeProbe = EdgeProbeUiState(isLoading = true)) }
            when (val res = diagnosticsRepository.probeZoneEdge(domain)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(edgeProbe = EdgeProbeUiState(result = res.data)) }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(edgeProbe = EdgeProbeUiState(error = res.error.toUiText())) }
                }
            }
        }
    }

    fun checkLiveDns(record: DnsRecordItem) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(liveDnsChecks = state.liveDnsChecks + (record.id to LiveDnsCheckState(isLoading = true)))
            }
            when (val res = diagnosticsRepository.queryLiveDns(record.name, record.type, record.proxied)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            liveDnsChecks = state.liveDnsChecks + (record.id to LiveDnsCheckState(result = res.data)),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { state ->
                        state.copy(
                            liveDnsChecks = state.liveDnsChecks + (record.id to LiveDnsCheckState(error = res.error.toUiText())),
                        )
                    }
                }
            }
        }
    }

    fun applyAuditQuickFix(zoneId: String, action: AuditQuickFixAction) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            val res = when (action) {
                AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS -> zonesRepository.setZoneAlwaysUseHttps(zoneId, true)
                AuditQuickFixAction.SET_MIN_TLS_12 -> zonesRepository.setZoneMinTlsVersion(zoneId, "1.2")
                AuditQuickFixAction.ENABLE_BROWSER_CHECK -> zonesRepository.setZoneBrowserCheck(zoneId, true)
                AuditQuickFixAction.ENABLE_TLS_1_3 -> zonesRepository.setZoneTls13(zoneId, true)
            }
            when (res) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updated = when (action) {
                            AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS ->
                                state.selectedZoneDetail?.copy(alwaysUseHttps = res.data)
                            AuditQuickFixAction.SET_MIN_TLS_12 ->
                                state.selectedZoneDetail?.copy(minTlsVersion = res.data)
                            AuditQuickFixAction.ENABLE_BROWSER_CHECK ->
                                state.selectedZoneDetail?.copy(browserCheck = res.data)
                            AuditQuickFixAction.ENABLE_TLS_1_3 ->
                                state.selectedZoneDetail?.copy(tls13 = res.data)
                        }
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = updated,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun consumeActionFeedback() {
        _uiState.update { it.copy(actionFeedback = null) }
    }

    fun toggleDnsProxy(zoneId: String, recordId: String, newProxied: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.toggleDnsRecordProxy(zoneId, recordId, newProxied)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updatedDetail = state.selectedZoneDetail?.let { detail ->
                            detail.copy(
                                dnsRecords = detail.dnsRecords.map { rec ->
                                    if (rec.id == recordId) res.data else rec
                                },
                            )
                        }
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = updatedDetail,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isPerformingAction = false,
                            actionFeedback = res.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    fun toggleUnderAttackMode(zoneId: String, enableUnderAttack: Boolean) {
        val targetLevel = if (enableUnderAttack) "under_attack" else "medium"
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.setZoneSecurityLevel(zoneId, targetLevel)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = state.selectedZoneDetail?.copy(securityLevel = res.data),
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun toggleDevelopmentMode(zoneId: String, enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.setZoneDevelopmentMode(zoneId, enabled)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = state.selectedZoneDetail?.copy(developmentMode = res.data),
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun purgeZoneCache(zoneId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.purgeZoneCache(zoneId)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isPerformingAction = false,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_cache_purged_ok),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun purgeZoneCacheUrls(zoneId: String, rawUrlsText: String) {
        val urls = rawUrlsText.lines().map { it.trim() }.filter { it.isNotBlank() }
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.purgeZoneCacheUrls(zoneId, urls)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isPerformingAction = false,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_cache_purged_ok),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun toggleZoneSetting(zoneId: String, settingId: String, enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.setZoneToggleSetting(zoneId, settingId, enabled)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updated = state.selectedZoneDetail?.let { detail ->
                            detail.copy(quickSettings = detail.quickSettings + (settingId to res.data))
                        }
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = updated,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun upsertDnsRecord(
        zoneId: String,
        recordId: String?,
        type: String,
        name: String,
        content: String,
        ttl: Int,
        proxied: Boolean?,
        comment: String?,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            val res = if (recordId == null) {
                zonesRepository.createDnsRecord(zoneId, type, name, content, ttl, proxied, comment)
            } else {
                zonesRepository.updateDnsRecord(zoneId, recordId, type, name, content, ttl, proxied, comment)
            }
            when (res) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updated = state.selectedZoneDetail?.let { detail ->
                            val nextList = if (recordId == null) {
                                listOf(res.data) + detail.dnsRecords
                            } else {
                                detail.dnsRecords.map { if (it.id == recordId) res.data else it }
                            }
                            detail.copy(dnsRecords = nextList)
                        }
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = updated,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun deleteDnsRecord(zoneId: String, recordId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPerformingAction = true, actionFeedback = null) }
            when (val res = zonesRepository.deleteDnsRecord(zoneId, recordId)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updated = state.selectedZoneDetail?.let { detail ->
                            detail.copy(dnsRecords = detail.dnsRecords.filterNot { it.id == recordId })
                        }
                        state.copy(
                            isPerformingAction = false,
                            selectedZoneDetail = updated,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isPerformingAction = false, actionFeedback = res.error.toUiText())
                    }
                }
            }
        }
    }

    private fun loadAccountsAndZones(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val accResult = accountsRepository.getAccounts(forceRefresh = forceRefresh)) {
                is AppResult.Success -> _uiState.update { it.copy(accounts = accResult.data) }
                is AppResult.Error -> Unit // Accounts scope may be optional if zone-scoped token
            }
            fetchZones(forceRefresh = forceRefresh)
        }
    }

    private fun loadZones(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            fetchZones(forceRefresh = forceRefresh)
        }
    }

    private suspend fun fetchZones(forceRefresh: Boolean) {
        val s = _uiState.value
        when (
            val result = zonesRepository.getZones(
                accountId = s.selectedAccountId,
                status = s.selectedStatus,
                searchQuery = s.searchQuery,
                page = s.page,
                forceRefresh = forceRefresh,
            )
        ) {
            is AppResult.Success -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        zones = result.data.zones,
                        page = result.data.page,
                        totalPages = result.data.totalPages,
                        totalCount = result.data.totalCount,
                        isFromCache = result.data.isFromCache,
                        errorMessage = null,
                    )
                }
                if (!forceRefresh && result.data.isFromCache) {
                    fetchZones(forceRefresh = true)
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
