package com.cfpanel.android.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.R
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.SecurityRepository
import com.cfpanel.android.core.data.ZeroTrustRepository
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareTunnel
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.OriginMetric
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class GlobalSearchCategory {
    ZONE,
    TUNNEL,
    ACCESS_APP,
    USER,
    DEVICE,
    ATTACK_IP,
}

data class GlobalSearchResultItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: GlobalSearchCategory,
)

data class IncidentSnapshotUiState(
    val isLoading: Boolean = false,
    val unhealthyTunnels: List<CloudflareTunnel> = emptyList(),
    val topAttackingIps1h: List<OriginMetric> = emptyList(),
    val blockedLastHour: Long = 0L,
    val pinnedZones: List<CloudflareZone> = emptyList(),
    val isPerformingAction: Boolean = false,
    val feedback: UiText? = null,
)

data class GlobalSearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val allItems: List<GlobalSearchResultItem> = emptyList(),
) {
    val matches: List<GlobalSearchResultItem>
        get() {
            val q = query.trim()
            if (q.isEmpty()) return allItems.take(20)
            return allItems.filter {
                it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
            }.take(30)
        }
}

@HiltViewModel
class QuickToolsViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository,
    private val zonesRepository: ZonesRepository,
    private val securityRepository: SecurityRepository,
    private val zeroTrustRepository: ZeroTrustRepository,
    private val profileVaultRepository: ProfileVaultRepository,
) : ViewModel() {

    private val _incidentState = MutableStateFlow(IncidentSnapshotUiState())
    val incidentState: StateFlow<IncidentSnapshotUiState> = _incidentState.asStateFlow()

    private val _searchState = MutableStateFlow(GlobalSearchUiState())
    val searchState: StateFlow<GlobalSearchUiState> = _searchState.asStateFlow()

    private var currentProfileId: String? = null
    private var incidentJob: Job? = null
    private var searchJob: Job? = null
    private var actionJob: Job? = null

    init {
        var initialized = false
        viewModelScope.launch {
            profileVaultRepository.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    if (!initialized && currentProfileId == null && profileId != null) {
                        initialized = true
                        currentProfileId = profileId
                    } else {
                        initialized = true
                        cancelAllJobs()
                        currentProfileId = profileId
                        _incidentState.value = IncidentSnapshotUiState()
                        _searchState.value = GlobalSearchUiState()
                    }
                }
        }
    }

    private fun cancelAllJobs() {
        incidentJob?.cancel()
        incidentJob = null
        searchJob?.cancel()
        searchJob = null
        actionJob?.cancel()
        actionJob = null
    }

    fun loadIncidentSnapshot() {
        incidentJob?.cancel()
        incidentJob = viewModelScope.launch {
            val expectedProfileId = currentProfileId
                ?: profileVaultRepository.activeProfileId.first()
                ?: return@launch
            _incidentState.update { it.copy(isLoading = true, feedback = null) }
            coroutineScope {
                val accountsDef = async { accountsRepository.getAccounts(forceRefresh = false) }
                val zonesDef = async { zonesRepository.getZones(page = 1, forceRefresh = false) }

                val zones = (zonesDef.await() as? AppResult.Success)?.data?.zones.orEmpty()
                val pinned = zones.filter { it.isPinned }.ifEmpty { zones.take(5) }
                val firstAccId = (accountsDef.await() as? AppResult.Success)?.data?.firstOrNull()?.id

                val wafDef = async {
                    securityRepository.getFirewallSummary(
                        zones = zones,
                        selectedZoneId = null,
                        timeRange = TimeRangeWindow.ONE_HOUR,
                        forceRefresh = true,
                    )
                }
                val ztDef = async {
                    if (firstAccId != null) {
                        zeroTrustRepository.getOverview(firstAccId, TimeRangeWindow.ONE_HOUR, forceRefresh = true)
                    } else {
                        null
                    }
                }

                val wafSummary = (wafDef.await() as? AppResult.Success)?.data
                val ztOverview = (ztDef.await() as? AppResult.Success)?.data
                val unhealthy = ztOverview?.tunnels.orEmpty().filter {
                    it.status.equals("down", ignoreCase = true) || it.status.equals("degraded", ignoreCase = true)
                }

                if ((currentProfileId != null && currentProfileId != expectedProfileId) ||
                    profileVaultRepository.activeProfileId.first() != expectedProfileId
                ) {
                    return@coroutineScope
                }

                _incidentState.update {
                    it.copy(
                        isLoading = false,
                        unhealthyTunnels = unhealthy,
                        topAttackingIps1h = wafSummary?.topBlockedIps.orEmpty().take(5),
                        blockedLastHour = wafSummary?.highlights?.neutralizedCount ?: wafSummary?.totalCount ?: 0L,
                        pinnedZones = pinned,
                    )
                }
            }
        }
    }

    fun enableUnderAttackOnZone(zoneId: String) {
        val expectedProfileId = currentProfileId ?: return
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _incidentState.update { it.copy(isPerformingAction = true, feedback = null) }
            val res = zonesRepository.setZoneSecurityLevel(zoneId, "under_attack")
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _incidentState.update {
                    it.copy(isPerformingAction = false, feedback = UiText.Resource(R.string.edit_action_success))
                }
                is AppResult.Error -> _incidentState.update {
                    it.copy(isPerformingAction = false, feedback = res.error.toUiText())
                }
            }
        }
    }

    fun purgeCacheOnZone(zoneId: String) {
        val expectedProfileId = currentProfileId ?: return
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _incidentState.update { it.copy(isPerformingAction = true, feedback = null) }
            val res = zonesRepository.purgeZoneCache(zoneId)
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _incidentState.update {
                    it.copy(isPerformingAction = false, feedback = UiText.Resource(R.string.edit_cache_purged_ok))
                }
                is AppResult.Error -> _incidentState.update {
                    it.copy(isPerformingAction = false, feedback = res.error.toUiText())
                }
            }
        }
    }

    fun enableUnderAttackOnAllPinned() {
        val expectedProfileId = currentProfileId ?: return
        val targets = _incidentState.value.pinnedZones
        if (targets.isEmpty()) return
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _incidentState.update { it.copy(isPerformingAction = true, feedback = null) }
            val results = coroutineScope {
                targets.map { z -> async { zonesRepository.setZoneSecurityLevel(z.id, "under_attack") } }.awaitAll()
            }
            if (currentProfileId != expectedProfileId) return@launch
            val ok = results.count { it is AppResult.Success }
            _incidentState.update {
                it.copy(
                    isPerformingAction = false,
                    feedback = UiText.Resource(R.string.incident_bulk_result, listOf(ok, targets.size)),
                )
            }
        }
    }

    fun purgeCacheOnAllPinned() {
        val expectedProfileId = currentProfileId ?: return
        val targets = _incidentState.value.pinnedZones
        if (targets.isEmpty()) return
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _incidentState.update { it.copy(isPerformingAction = true, feedback = null) }
            val results = coroutineScope {
                targets.map { z -> async { zonesRepository.purgeZoneCache(z.id) } }.awaitAll()
            }
            if (currentProfileId != expectedProfileId) return@launch
            val ok = results.count { it is AppResult.Success }
            _incidentState.update {
                it.copy(
                    isPerformingAction = false,
                    feedback = UiText.Resource(R.string.incident_bulk_result, listOf(ok, targets.size)),
                )
            }
        }
    }

    fun blockIpOnAllPinned(ipAddress: String) {
        val expectedProfileId = currentProfileId ?: return
        val cleanIp = ipAddress.trim()
        val targets = _incidentState.value.pinnedZones
        if (cleanIp.isBlank() || targets.isEmpty()) return
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _incidentState.update { it.copy(isPerformingAction = true, feedback = null) }
            val results = coroutineScope {
                targets.map { z ->
                    async { securityRepository.createIpAccessBlockRule(z.id, cleanIp, "Bulk blocked from CF Panel") }
                }.awaitAll()
            }
            if (currentProfileId != expectedProfileId) return@launch
            val ok = results.count { it is AppResult.Success }
            _incidentState.update {
                it.copy(
                    isPerformingAction = false,
                    feedback = UiText.Resource(R.string.incident_bulk_result, listOf(ok, targets.size)),
                )
            }
        }
    }

    fun openGlobalSearch() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val expectedProfileId = currentProfileId
                ?: profileVaultRepository.activeProfileId.first()
                ?: return@launch
            _searchState.update { it.copy(isLoading = true) }
            val items = mutableListOf<GlobalSearchResultItem>()
            coroutineScope {
                val accountsDef = async { accountsRepository.getAccounts(forceRefresh = false) }
                val zonesDef = async { zonesRepository.getZones(page = 1, forceRefresh = false) }

                val zones = (zonesDef.await() as? AppResult.Success)?.data?.zones.orEmpty()
                zones.forEach { z ->
                    items.add(GlobalSearchResultItem("z_${z.id}", z.name, "${z.status} • ${z.planName}", GlobalSearchCategory.ZONE))
                }

                val firstAccId = (accountsDef.await() as? AppResult.Success)?.data?.firstOrNull()?.id
                val wafDef = async {
                    securityRepository.getFirewallSummary(zones, null, TimeRangeWindow.TWENTY_FOUR_HOURS, forceRefresh = false)
                }
                val ztDef = async {
                    if (firstAccId != null) zeroTrustRepository.getOverview(firstAccId, TimeRangeWindow.TWENTY_FOUR_HOURS, forceRefresh = false) else null
                }

                (wafDef.await() as? AppResult.Success)?.data?.topBlockedIps.orEmpty().forEach { ip ->
                    items.add(GlobalSearchResultItem("ip_${ip.label}", ip.label, "${ip.subtitle} (${ip.count})", GlobalSearchCategory.ATTACK_IP))
                }

                (ztDef.await() as? AppResult.Success)?.data?.let { zt ->
                    zt.tunnels.forEach { t ->
                        items.add(GlobalSearchResultItem("t_${t.id}", t.name, "Tunnel • ${t.status}", GlobalSearchCategory.TUNNEL))
                    }
                    zt.accessApps.forEach { a ->
                        items.add(GlobalSearchResultItem("a_${a.id}", a.name, a.domain, GlobalSearchCategory.ACCESS_APP))
                    }
                    zt.users.forEach { u ->
                        items.add(GlobalSearchResultItem("u_${u.id}", u.name, u.email, GlobalSearchCategory.USER))
                    }
                    zt.devices.forEach { d ->
                        items.add(GlobalSearchResultItem("d_${d.id}", d.name, "${d.deviceType} • ${d.userEmail}", GlobalSearchCategory.DEVICE))
                    }
                }
            }

            if ((currentProfileId != null && currentProfileId != expectedProfileId) ||
                profileVaultRepository.activeProfileId.first() != expectedProfileId
            ) {
                return@launch
            }
            _searchState.update { it.copy(isLoading = false, allItems = items) }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchState.update { it.copy(query = query) }
    }
}
