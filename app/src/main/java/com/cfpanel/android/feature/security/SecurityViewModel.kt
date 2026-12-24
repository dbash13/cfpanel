package com.cfpanel.android.feature.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.core.data.SecurityRepository
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.AuditQuickFixAction
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.FirewallConfigOverview
import com.cfpanel.android.core.model.FirewallEvent
import com.cfpanel.android.core.model.FirewallRuleItem
import com.cfpanel.android.core.model.FirewallSummary
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.ZoneDetail
import com.cfpanel.android.core.model.ZoneSecurityAuditReport
import com.cfpanel.android.core.model.ZoneSecurityAuditor
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SecurityTab {
    EVENTS,
    ANALYTICS,
    ORIGINS,
    CONFIG,
    POSTURE,
}

enum class PostureFilter {
    ALL,
    ISSUES_ONLY,
    COMPLIANT,
}

data class ZonePostureSummary(
    val zone: CloudflareZone,
    val detail: ZoneDetail,
    val report: ZoneSecurityAuditReport,
)

data class SecurityUiState(
    val isLoading: Boolean = false,
    val selectedTab: SecurityTab = SecurityTab.EVENTS,
    val zones: List<CloudflareZone> = emptyList(),
    val selectedZoneId: String? = null,
    val timeRange: TimeRangeWindow = TimeRangeWindow.TWENTY_FOUR_HOURS,
    val selectedAction: String = "all",
    val selectedCountry: String = "all",
    val ruleOrSourceQuery: String = "",
    val summary: FirewallSummary? = null,
    val firewallConfig: FirewallConfigOverview? = null,
    val isLoadingConfig: Boolean = false,
    val zonePostures: List<ZonePostureSummary> = emptyList(),
    val isLoadingPosture: Boolean = false,
    val postureFilter: PostureFilter = PostureFilter.ALL,
    val isUpdatingRule: Boolean = false,
    val actionFeedback: UiText? = null,
    val permissionMissing: Boolean = false,
    val errorMessage: UiText? = null,
    val selectedEvent: FirewallEvent? = null,
) {
    val visiblePostures: List<ZonePostureSummary>
        get() = when (postureFilter) {
            PostureFilter.ALL -> zonePostures
            PostureFilter.ISSUES_ONLY -> zonePostures.filter { it.report.issueCount > 0 }
            PostureFilter.COMPLIANT -> zonePostures.filter { it.report.issueCount == 0 }
        }
    val filteredEvents: List<FirewallEvent>
        get() {
            val events = summary?.events.orEmpty()
            val query = ruleOrSourceQuery.trim()
            return events.filter { event ->
                val matchesAction = when (selectedAction) {
                    "all" -> true
                    "mitigated" -> event.action.equals("block", ignoreCase = true) ||
                        event.action.contains("challenge", ignoreCase = true)
                    else -> event.action.equals(selectedAction, ignoreCase = true)
                }
                val matchesCountry = selectedCountry == "all" || event.clientCountryName.equals(selectedCountry, ignoreCase = true)
                val matchesQuery = query.isEmpty() ||
                    event.source.contains(query, ignoreCase = true) ||
                    event.ruleId.contains(query, ignoreCase = true) ||
                    event.clientRequestPath.contains(query, ignoreCase = true) ||
                    event.clientRequestHost.contains(query, ignoreCase = true) ||
                    event.clientIp.contains(query, ignoreCase = true) ||
                    event.clientAsnDescription.contains(query, ignoreCase = true)
                matchesAction && matchesCountry && matchesQuery
            }
        }
}

@HiltViewModel
class SecurityViewModel @Inject constructor(
    private val zonesRepository: ZonesRepository,
    private val securityRepository: SecurityRepository,
    private val profileVaultRepository: ProfileVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SecurityUiState())
    val uiState: StateFlow<SecurityUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            profileVaultRepository.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    if (profileId != null) {
                        _uiState.update {
                            it.copy(
                                selectedZoneId = null,
                                selectedAction = "all",
                                selectedCountry = "all",
                                selectedEvent = null,
                                firewallConfig = null,
                            )
                        }
                        loadZonesAndEvents(forceRefresh = false)
                    }
                }
        }
    }

    fun refresh() {
        loadZonesAndEvents(forceRefresh = true)
    }

    fun onSelectTab(tab: SecurityTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == SecurityTab.CONFIG) {
            loadFirewallConfigForActiveZone()
        } else if (tab == SecurityTab.POSTURE && _uiState.value.zonePostures.isEmpty()) {
            loadSecurityPosture(forceRefresh = false)
        }
    }

    fun onSelectPostureFilter(filter: PostureFilter) {
        _uiState.update { it.copy(postureFilter = filter) }
    }

    fun applyPostureQuickFix(zoneId: String, action: AuditQuickFixAction) {
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingRule = true, actionFeedback = null, errorMessage = null) }
            val res = when (action) {
                AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS -> zonesRepository.setZoneAlwaysUseHttps(zoneId, true)
                AuditQuickFixAction.SET_MIN_TLS_12 -> zonesRepository.setZoneMinTlsVersion(zoneId, "1.2")
                AuditQuickFixAction.ENABLE_BROWSER_CHECK -> zonesRepository.setZoneBrowserCheck(zoneId, true)
                AuditQuickFixAction.ENABLE_TLS_1_3 -> zonesRepository.setZoneTls13(zoneId, true)
            }
            when (res) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updatedPostures = state.zonePostures.map { item ->
                            if (item.zone.id != zoneId) {
                                item
                            } else {
                                val updatedDetail = when (action) {
                                    AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS ->
                                        item.detail.copy(alwaysUseHttps = res.data)
                                    AuditQuickFixAction.SET_MIN_TLS_12 ->
                                        item.detail.copy(minTlsVersion = res.data)
                                    AuditQuickFixAction.ENABLE_BROWSER_CHECK ->
                                        item.detail.copy(browserCheck = res.data)
                                    AuditQuickFixAction.ENABLE_TLS_1_3 ->
                                        item.detail.copy(tls13 = res.data)
                                }
                                item.copy(
                                    detail = updatedDetail,
                                    report = ZoneSecurityAuditor.evaluate(updatedDetail),
                                )
                            }
                        }.sortedBy { it.report.score }
                        state.copy(
                            isUpdatingRule = false,
                            zonePostures = updatedPostures,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.edit_action_success),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isUpdatingRule = false, errorMessage = res.error.toUiText())
                    }
                }
            }
        }
    }

    fun onSelectZone(zoneId: String?) {
        _uiState.update { it.copy(selectedZoneId = zoneId, firewallConfig = null) }
        loadEvents(forceRefresh = false)
        if (_uiState.value.selectedTab == SecurityTab.CONFIG) {
            loadFirewallConfigForActiveZone()
        } else if (_uiState.value.selectedTab == SecurityTab.POSTURE) {
            loadSecurityPosture(forceRefresh = false)
        }
    }

    fun onSelectTimeRange(range: TimeRangeWindow) {
        if (_uiState.value.timeRange == range) return
        _uiState.update { it.copy(timeRange = range) }
        loadEvents(forceRefresh = false)
    }

    fun onSelectAction(action: String) {
        _uiState.update { it.copy(selectedAction = action) }
    }

    fun onSelectCountry(country: String) {
        _uiState.update { it.copy(selectedCountry = country) }
    }

    fun onRuleQueryChange(query: String) {
        _uiState.update { it.copy(ruleOrSourceQuery = query) }
    }

    fun inspectOriginQuery(query: String) {
        _uiState.update {
            it.copy(
                selectedTab = SecurityTab.EVENTS,
                ruleOrSourceQuery = query,
            )
        }
    }

    fun openEventDetail(event: FirewallEvent) {
        _uiState.update { it.copy(selectedEvent = event) }
    }

    fun closeEventDetail() {
        _uiState.update { it.copy(selectedEvent = null, actionFeedback = null) }
    }

    fun blockEventIp(event: FirewallEvent) {
        val zoneId = event.zoneId.ifBlank {
            _uiState.value.zones.firstOrNull { it.name.equals(event.zoneName, ignoreCase = true) }?.id
                ?: _uiState.value.selectedZoneId
                ?: ""
        }
        if (zoneId.isBlank() || event.clientIp.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingRule = true, actionFeedback = null, errorMessage = null) }
            val note = "Blocked from CF Panel (${event.source.ifBlank { "WAF" }})"
            when (val res = securityRepository.createIpAccessBlockRule(zoneId, event.clientIp, note)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isUpdatingRule = false,
                            actionFeedback = UiText.Resource(com.cfpanel.android.R.string.security_ip_blocked_ok, listOf(event.clientIp)),
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isUpdatingRule = false,
                            actionFeedback = res.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    fun toggleFirewallRule(rule: FirewallRuleItem, newEnabled: Boolean) {
        val zoneId = _uiState.value.firewallConfig?.zoneId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingRule = true, errorMessage = null) }
            when (val res = securityRepository.setFirewallRuleEnabled(zoneId, rule, newEnabled)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val updatedConfig = state.firewallConfig?.let { cfg ->
                            cfg.copy(
                                customWafRules = cfg.customWafRules.map {
                                    if (it.id == rule.id) it.copy(enabled = newEnabled) else it
                                },
                                rateLimitRules = cfg.rateLimitRules.map {
                                    if (it.id == rule.id) it.copy(enabled = newEnabled) else it
                                },
                            )
                        }
                        state.copy(isUpdatingRule = false, firewallConfig = updatedConfig)
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isUpdatingRule = false, errorMessage = res.error.toUiText())
                    }
                }
            }
        }
    }

    private fun loadZonesAndEvents(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, permissionMissing = false) }
            when (val zonesRes = zonesRepository.getZones(page = 1, forceRefresh = forceRefresh)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(zones = zonesRes.data.zones) }
                    fetchEvents(zonesRes.data.zones, forceRefresh)
                    if (_uiState.value.selectedTab == SecurityTab.CONFIG) {
                        loadFirewallConfigForActiveZone()
                    } else if (_uiState.value.selectedTab == SecurityTab.POSTURE) {
                        loadSecurityPosture(forceRefresh = forceRefresh)
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            permissionMissing = zonesRes.error == AppError.Forbidden,
                            errorMessage = if (zonesRes.error == AppError.Forbidden) null else zonesRes.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    private fun loadEvents(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, permissionMissing = false) }
            fetchEvents(_uiState.value.zones, forceRefresh)
        }
    }

    private fun loadFirewallConfigForActiveZone() {
        val state = _uiState.value
        val targetZone = state.zones.firstOrNull { it.id == state.selectedZoneId }
            ?: state.zones.firstOrNull()
            ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingConfig = true) }
            when (val res = securityRepository.getZoneFirewallConfig(targetZone)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingConfig = false,
                            firewallConfig = res.data,
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingConfig = false,
                            errorMessage = res.error.toUiText(),
                        )
                    }
                }
            }
        }
    }

    private fun loadSecurityPosture(forceRefresh: Boolean) {
        val state = _uiState.value
        val targets = if (state.selectedZoneId != null) {
            state.zones.filter { it.id == state.selectedZoneId }
        } else {
            state.zones.take(15)
        }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPosture = true) }
            val results = coroutineScope {
                targets.map { zone ->
                    async {
                        when (val detailRes = zonesRepository.getZoneDetail(zone, forceRefresh = forceRefresh)) {
                            is AppResult.Success -> {
                                val detail = detailRes.data
                                ZonePostureSummary(
                                    zone = zone,
                                    detail = detail,
                                    report = ZoneSecurityAuditor.evaluate(detail),
                                )
                            }
                            is AppResult.Error -> null
                        }
                    }
                }.awaitAll().filterNotNull().sortedBy { it.report.score }
            }
            _uiState.update {
                it.copy(
                    isLoadingPosture = false,
                    zonePostures = results,
                )
            }
        }
    }

    private suspend fun fetchEvents(zones: List<CloudflareZone>, forceRefresh: Boolean) {
        val state = _uiState.value
        when (
            val res = securityRepository.getFirewallSummary(
                zones = zones,
                selectedZoneId = state.selectedZoneId,
                timeRange = state.timeRange,
                forceRefresh = forceRefresh,
            )
        ) {
            is AppResult.Success -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        summary = res.data,
                        permissionMissing = false,
                        errorMessage = null,
                    )
                }
                if (!forceRefresh && res.data.isFromCache) {
                    fetchEvents(zones, forceRefresh = true)
                }
            }
            is AppResult.Error -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        permissionMissing = res.error == AppError.Forbidden,
                        errorMessage = if (res.error == AppError.Forbidden) null else res.error.toUiText(),
                    )
                }
            }
        }
    }
}
