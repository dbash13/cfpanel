package com.cfpanel.android.feature.zones

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.CachedSnapshotBadge
import com.cfpanel.android.core.designsystem.components.CopyableDetailField
import com.cfpanel.android.core.designsystem.components.ErrorBanner
import com.cfpanel.android.core.designsystem.components.FreshnessLabel
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.MetricStatCard
import com.cfpanel.android.core.designsystem.components.PermissionMissingCard
import com.cfpanel.android.core.designsystem.components.RefreshOnResumeEffect
import com.cfpanel.android.core.designsystem.components.StatusPill
import com.cfpanel.android.core.designsystem.components.asString
import com.cfpanel.android.core.designsystem.components.copyToClipboard
import com.cfpanel.android.core.designsystem.components.daysUntilIsoDate
import com.cfpanel.android.core.designsystem.components.formatBytes
import com.cfpanel.android.core.designsystem.components.formatCompactNumber
import com.cfpanel.android.core.designsystem.components.maskAccountName
import com.cfpanel.android.core.designsystem.components.maskDomain
import com.cfpanel.android.core.designsystem.components.maskIp
import com.cfpanel.android.core.designsystem.components.sharePlainText
import com.cfpanel.android.core.model.AuditCheckStatus
import com.cfpanel.android.core.model.AuditQuickFixAction
import com.cfpanel.android.core.model.CloudflareZone
import com.cfpanel.android.core.model.DnsDriftSummary
import com.cfpanel.android.core.model.DnsRecordItem
import com.cfpanel.android.core.model.EdgeCertificatePack
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.UserProfile
import com.cfpanel.android.core.model.ZoneDetail
import com.cfpanel.android.core.model.ZoneRuleItem
import com.cfpanel.android.core.model.ZoneSecurityAuditor
import com.cfpanel.android.feature.accounts.AccountFilterStrip
import java.util.Locale

private val STATUS_OPTIONS = listOf(
    "all" to R.string.filter_all,
    "active" to R.string.zones_status_active,
    "pending" to R.string.zones_status_pending,
    "moved" to R.string.zones_status_moved,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZonesScreen(
    editCapabilities: EditCapabilities = EditCapabilities(),
    activeProfile: UserProfile? = null,
    onOpenSecurityPosture: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ZonesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshOnResumeEffect(onResumeRefresh = viewModel::refresh)
    var showFiltersSheet by remember { mutableStateOf(false) }

    val activeFilterCount = (if (uiState.selectedAccountId != null) 1 else 0) +
        (if (uiState.selectedStatus != "all") 1 else 0) +
        (if (uiState.showPinnedOnly) 1 else 0)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.zones_search_placeholder)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showFiltersSheet = true }) {
                BadgedBox(
                    badge = {
                        if (activeFilterCount > 0) {
                            Badge { Text(activeFilterCount.toString()) }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.action_filters))
                }
            }
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
            }
        }

        if (uiState.isFromCache) {
            CachedSnapshotBadge()
        }

        uiState.errorMessage?.let { error ->
            ErrorBanner(
                message = error.asString(),
                onRetry = viewModel::refresh,
            )
        }

        if (uiState.isLoading && uiState.visibleZones.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.visibleZones.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.zones_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = uiState.isLoading,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        HealthOverviewCard(
                            zones = uiState.zones,
                            activeProfile = activeProfile,
                            editModeEnabled = editCapabilities.masterEnabled,
                        )
                    }

                    items(uiState.visibleZones, key = { it.id }) { zone ->
                        ZoneCard(
                            zone = zone,
                            onClick = { viewModel.openZoneDetail(zone) },
                            onTogglePin = { viewModel.togglePinZone(zone.id) },
                        )
                    }

                    if (uiState.totalPages > 1) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.goToPage(uiState.page - 1) },
                                    enabled = uiState.page > 1,
                                ) {
                                    Text(stringResource(R.string.action_previous))
                                }
                                Text(
                                    text = stringResource(
                                        R.string.zones_page_indicator,
                                        uiState.page,
                                        uiState.totalPages,
                                        uiState.totalCount,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                OutlinedButton(
                                    onClick = { viewModel.goToPage(uiState.page + 1) },
                                    enabled = uiState.page < uiState.totalPages,
                                ) {
                                    Text(stringResource(R.string.action_next))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFiltersSheet) {
        ModalBottomSheet(onDismissRequest = { showFiltersSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.filters_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (activeFilterCount > 0) {
                        TextButton(
                            onClick = {
                                viewModel.onSelectAccount(null)
                                viewModel.onSelectStatus("all")
                                if (uiState.showPinnedOnly) viewModel.onTogglePinnedOnly()
                            },
                        ) {
                            Text(stringResource(R.string.filters_clear_all))
                        }
                    }
                }

                if (uiState.accounts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.filters_account),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    AccountFilterStrip(
                        accounts = uiState.accounts,
                        selectedAccountId = uiState.selectedAccountId,
                        includeAllOption = true,
                        onSelectAccount = viewModel::onSelectAccount,
                    )
                }

                Text(
                    text = stringResource(R.string.filters_status),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    STATUS_OPTIONS.forEach { (key, labelRes) ->
                        FilterChip(
                            selected = uiState.selectedStatus == key,
                            onClick = { viewModel.onSelectStatus(key) },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                    FilterChip(
                        selected = uiState.showPinnedOnly,
                        onClick = viewModel::onTogglePinnedOnly,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(stringResource(R.string.zones_filter_pinned)) },
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    uiState.selectedZoneDetail?.let { detail ->
        ModalBottomSheet(onDismissRequest = viewModel::closeZoneDetail) {
            ZoneDetailSheetContent(
                detail = detail,
                isLoading = uiState.isLoadingDetail,
                editCapabilities = editCapabilities,
                isPerformingAction = uiState.isPerformingAction,
                actionFeedback = uiState.actionFeedback?.asString(),
                liveDnsChecks = uiState.liveDnsChecks,
                edgeProbe = uiState.edgeProbe,
                onToggleUnderAttack = { enable -> viewModel.toggleUnderAttackMode(detail.zone.id, enable) },
                onToggleDevelopmentMode = { enable -> viewModel.toggleDevelopmentMode(detail.zone.id, enable) },
                onPurgeCache = { viewModel.purgeZoneCache(detail.zone.id) },
                onPurgeCacheUrls = { raw -> viewModel.purgeZoneCacheUrls(detail.zone.id, raw) },
                onToggleZoneSetting = { settingId, enabled -> viewModel.toggleZoneSetting(detail.zone.id, settingId, enabled) },
                onApplyAuditFix = { action -> viewModel.applyAuditQuickFix(detail.zone.id, action) },
                onToggleDnsProxy = { rec -> viewModel.toggleDnsProxy(detail.zone.id, rec.id, !rec.proxied) },
                onUpsertDnsRecord = { recId, type, name, content, ttl, proxied, comment ->
                    viewModel.upsertDnsRecord(detail.zone.id, recId, type, name, content, ttl, proxied, comment)
                },
                onDeleteDnsRecord = { recId -> viewModel.deleteDnsRecord(detail.zone.id, recId) },
                onCheckLiveDns = viewModel::checkLiveDns,
                onProbeEdge = { viewModel.probeZoneEdge(detail.zone.name) },
                onOpenSecurityPosture = {
                    viewModel.closeZoneDetail()
                    onOpenSecurityPosture()
                },
            )
        }
    }
}

@Composable
private fun HealthOverviewCard(
    zones: List<CloudflareZone>,
    activeProfile: UserProfile?,
    editModeEnabled: Boolean,
) {
    val activeCount = zones.count { it.status.equals("active", ignoreCase = true) }
    val pendingCount = zones.count { !it.status.equals("active", ignoreCase = true) }
    val pinnedCount = zones.count { it.isPinned }
    val tokenDaysLeft = daysUntilIsoDate(activeProfile?.expiresOn)

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.health_overview_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                StatusPill(
                    text = stringResource(if (editModeEnabled) R.string.mode_edit_badge else R.string.mode_readonly_badge),
                    containerColor = if (editModeEnabled) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (editModeEnabled) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                )
            }
            Text(
                text = stringResource(R.string.health_overview_summary, activeCount, pendingCount, pinnedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tokenDaysLeft != null && tokenDaysLeft <= 14L) {
                Text(
                    text = if (tokenDaysLeft < 0L) {
                        stringResource(R.string.profiles_token_expired_warning)
                    } else {
                        stringResource(R.string.profiles_token_expiring_soon_warning, tokenDaysLeft)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ZoneCard(
    zone: CloudflareZone,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val isActive = zone.status.equals("active", ignoreCase = true)
    val privacyMasked = LocalPrivacyMaskEnabled.current
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = maskDomain(zone.name, privacyMasked), style = MaterialTheme.typography.titleMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = zone.status,
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = "${zone.planName} • ${maskAccountName(zone.accountName, privacyMasked)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = stringResource(
                        if (zone.isPinned) R.string.zones_unpin_cd else R.string.zones_pin_cd,
                    ),
                    tint = if (zone.isPinned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

private enum class ZoneDetailTab {
    OVERVIEW,
    DNS,
    SSL,
    RULES,
}

@Composable
private fun ZoneDetailSheetContent(
    detail: ZoneDetail,
    isLoading: Boolean,
    editCapabilities: EditCapabilities,
    isPerformingAction: Boolean,
    actionFeedback: String?,
    liveDnsChecks: Map<String, LiveDnsCheckState>,
    edgeProbe: EdgeProbeUiState,
    onToggleUnderAttack: (Boolean) -> Unit,
    onToggleDevelopmentMode: (Boolean) -> Unit,
    onPurgeCache: () -> Unit,
    onPurgeCacheUrls: (String) -> Unit,
    onToggleZoneSetting: (String, Boolean) -> Unit,
    onApplyAuditFix: (AuditQuickFixAction) -> Unit,
    onToggleDnsProxy: (DnsRecordItem) -> Unit,
    onUpsertDnsRecord: (String?, String, String, String, Int, Boolean?, String?) -> Unit,
    onDeleteDnsRecord: (String) -> Unit,
    onCheckLiveDns: (DnsRecordItem) -> Unit,
    onProbeEdge: () -> Unit,
    onOpenSecurityPosture: () -> Unit,
) {
    var selectedTab by remember(detail.zone.id) { mutableStateOf(ZoneDetailTab.OVERVIEW) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val privacyMasked = LocalPrivacyMaskEnabled.current
        Text(text = maskDomain(detail.zone.name, privacyMasked), style = MaterialTheme.typography.headlineSmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.zones_detail_status_plan, detail.zone.status, detail.zone.planName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isLoading) {
                FreshnessLabel(fetchedAtEpochMs = detail.fetchedAtEpochMs)
            }
        }

        if (!actionFeedback.isNullOrBlank()) {
            Text(
                text = actionFeedback,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedTab == ZoneDetailTab.OVERVIEW,
                onClick = { selectedTab = ZoneDetailTab.OVERVIEW },
                label = { Text(stringResource(R.string.zones_tab_overview)) },
            )
            FilterChip(
                selected = selectedTab == ZoneDetailTab.DNS,
                onClick = { selectedTab = ZoneDetailTab.DNS },
                label = { Text(stringResource(R.string.zones_tab_dns, detail.dnsRecords.size)) },
            )
            FilterChip(
                selected = selectedTab == ZoneDetailTab.SSL,
                onClick = { selectedTab = ZoneDetailTab.SSL },
                label = { Text(stringResource(R.string.zones_tab_ssl, detail.certificatePacks.size)) },
            )
            FilterChip(
                selected = selectedTab == ZoneDetailTab.RULES,
                onClick = { selectedTab = ZoneDetailTab.RULES },
                label = { Text(stringResource(R.string.zones_tab_rules, detail.zoneRules.size)) },
            )
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            when (selectedTab) {
                ZoneDetailTab.OVERVIEW -> ZoneOverviewTab(
                    detail = detail,
                    editModeEnabled = editCapabilities.canEditZoneSecurityAndCache,
                    isPerformingAction = isPerformingAction,
                    edgeProbe = edgeProbe,
                    onToggleUnderAttack = onToggleUnderAttack,
                    onToggleDevelopmentMode = onToggleDevelopmentMode,
                    onPurgeCache = onPurgeCache,
                    onPurgeCacheUrls = onPurgeCacheUrls,
                    onToggleZoneSetting = onToggleZoneSetting,
                    onApplyAuditFix = onApplyAuditFix,
                    onProbeEdge = onProbeEdge,
                    onOpenSecurityPosture = onOpenSecurityPosture,
                    onJumpToTab = { selectedTab = it },
                )
                ZoneDetailTab.DNS -> ZoneDnsTab(
                    zoneName = detail.zone.name,
                    records = detail.dnsRecords,
                    permissionMissing = detail.dnsPermissionMissing,
                    dnsDrift = detail.dnsDrift,
                    editModeEnabled = editCapabilities.canEditDns,
                    isPerformingAction = isPerformingAction,
                    liveDnsChecks = liveDnsChecks,
                    onToggleDnsProxy = onToggleDnsProxy,
                    onUpsertDnsRecord = onUpsertDnsRecord,
                    onDeleteDnsRecord = onDeleteDnsRecord,
                    onCheckLiveDns = onCheckLiveDns,
                )
                ZoneDetailTab.SSL -> ZoneSslTab(
                    packs = detail.certificatePacks,
                    permissionMissing = detail.certificatesPermissionMissing,
                )
                ZoneDetailTab.RULES -> ZoneRulesTab(rules = detail.zoneRules)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ZoneOverviewTab(
    detail: ZoneDetail,
    editModeEnabled: Boolean,
    isPerformingAction: Boolean,
    edgeProbe: EdgeProbeUiState,
    onToggleUnderAttack: (Boolean) -> Unit,
    onToggleDevelopmentMode: (Boolean) -> Unit,
    onPurgeCache: () -> Unit,
    onPurgeCacheUrls: (String) -> Unit,
    onToggleZoneSetting: (String, Boolean) -> Unit,
    onApplyAuditFix: (AuditQuickFixAction) -> Unit,
    onProbeEdge: () -> Unit,
    onOpenSecurityPosture: () -> Unit,
    onJumpToTab: (ZoneDetailTab) -> Unit,
) {
    var confirmPurge by remember { mutableStateOf(false) }
    var showPurgeUrlsDialog by remember { mutableStateOf(false) }
    var purgeUrlsInput by remember { mutableStateOf("") }
    var pendingUnderAttack by remember { mutableStateOf<Boolean?>(null) }
    val auditReport = remember(detail) { ZoneSecurityAuditor.evaluate(detail) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (auditReport.checks.isNotEmpty()) {
            ElevatedCard(
                onClick = onOpenSecurityPosture,
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = when {
                        auditReport.score >= 85 -> MaterialTheme.colorScheme.secondaryContainer
                        auditReport.score >= 60 -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.errorContainer
                    },
                ),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.zones_audit_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(
                                    R.string.zones_audit_summary,
                                    auditReport.passedCount,
                                    auditReport.checks.size,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        StatusPill(
                            text = "${auditReport.score}/100",
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    auditReport.checks.forEach { check ->
                        val checkLabel = when (check.id) {
                            "ssl_mode" -> stringResource(R.string.zones_audit_check_ssl)
                            "always_https" -> stringResource(R.string.zones_audit_check_https)
                            "min_tls" -> stringResource(R.string.zones_audit_check_tls)
                            "email_auth" -> stringResource(R.string.zones_audit_check_email)
                            "dns_proxy" -> stringResource(R.string.zones_audit_check_proxy)
                            "ai_bots" -> stringResource(R.string.zones_audit_check_ai_bots)
                            "browser_check" -> stringResource(R.string.zones_audit_check_browser)
                            "tls_1_3" -> stringResource(R.string.zones_audit_check_tls13)
                            "dnssec" -> stringResource(R.string.zones_audit_check_dnssec)
                            "rate_limit" -> stringResource(R.string.zones_audit_check_ratelimit)
                            else -> stringResource(R.string.zones_audit_check_certs)
                        }
                        val statusGlyph = when (check.status) {
                            AuditCheckStatus.PASS -> "OK"
                            AuditCheckStatus.WARN -> "WARN"
                            AuditCheckStatus.FAIL -> "FAIL"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$statusGlyph • $checkLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Text(
                                    text = check.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (editModeEnabled && check.quickFixAction != null) {
                                TextButton(
                                    onClick = { onApplyAuditFix(check.quickFixAction) },
                                    enabled = !isPerformingAction,
                                ) {
                                    Text(stringResource(R.string.zones_audit_fix_cta))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live Cloudflare Edge Inspector
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.zones_edge_probe_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    TextButton(
                        onClick = onProbeEdge,
                        enabled = !edgeProbe.isLoading,
                    ) {
                        Text(
                            text = stringResource(
                                if (edgeProbe.isLoading) R.string.zones_edge_probe_running else R.string.zones_edge_probe_cta,
                            ),
                        )
                    }
                }
                edgeProbe.result?.let { probe ->
                    val popStr = probe.cfPop?.let { " • PoP $it" } ?: ""
                    val cacheStr = probe.cfCacheStatus?.let { " • Cache: $it" } ?: ""
                    val encStr = probe.contentEncoding?.let { " • $it" } ?: ""
                    Text(
                        text = "HTTP ${probe.statusCode} • ${probe.latencyMs} ms • ${probe.tlsVersion}$popStr$cacheStr$encStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    val secHeaders = listOf(
                        "HSTS" to probe.hasHsts,
                        "CSP" to probe.hasCsp,
                        "X-Frame" to probe.hasXFrameOptions,
                        "X-Content-Type" to probe.hasXContentTypeOptions,
                    ).joinToString(" • ") { (name, ok) -> "${if (ok) "OK" else "--"} $name" }
                    Text(
                        text = secHeaders,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                edgeProbe.error?.let { err ->
                    Text(
                        text = err.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Configuration at a glance
        val proxiedCount = detail.dnsRecords.count { it.proxied }
        val activeCertsCount = detail.certificatePacks.count { it.status.equals("active", ignoreCase = true) }
        val enabledRulesCount = detail.zoneRules.count { it.enabled }

        Text(
            text = stringResource(R.string.zones_glance_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricStatCard(
                label = "DNS",
                value = detail.dnsRecords.size.toString(),
                subtitle = stringResource(R.string.zones_glance_dns_sub, proxiedCount),
                onClick = { onJumpToTab(ZoneDetailTab.DNS) },
                modifier = Modifier.weight(1f),
            )
            MetricStatCard(
                label = "SSL/TLS",
                value = detail.sslMode ?: "--",
                subtitle = stringResource(R.string.zones_glance_ssl_sub, activeCertsCount),
                onClick = { onJumpToTab(ZoneDetailTab.SSL) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricStatCard(
                label = stringResource(R.string.zones_glance_rules_label),
                value = detail.zoneRules.size.toString(),
                subtitle = stringResource(R.string.zones_glance_rules_sub, enabledRulesCount),
                onClick = { onJumpToTab(ZoneDetailTab.RULES) },
                modifier = Modifier.weight(1f),
            )
            MetricStatCard(
                label = stringResource(R.string.zones_glance_security_label),
                value = detail.securityLevel ?: "--",
                subtitle = detail.minTlsVersion?.let { "TLS $it" },
                modifier = Modifier.weight(1f),
            )
        }
        if (editModeEnabled) {
            val isUnderAttack = detail.securityLevel.equals("under_attack", ignoreCase = true)
            val isDevMode = detail.developmentMode.equals("on", ignoreCase = true)
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.edit_quick_actions_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.edit_under_attack_title),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.edit_under_attack_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = isUnderAttack,
                            onCheckedChange = { pendingUnderAttack = it },
                            enabled = !isPerformingAction,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.edit_dev_mode_title),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.edit_dev_mode_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = isDevMode,
                            onCheckedChange = onToggleDevelopmentMode,
                            enabled = !isPerformingAction,
                        )
                    }
                    FilledTonalButton(
                        onClick = { confirmPurge = true },
                        enabled = !isPerformingAction,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.edit_purge_cache_cta))
                    }
                    OutlinedButton(
                        onClick = { showPurgeUrlsDialog = true },
                        enabled = !isPerformingAction,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.edit_purge_urls_cta))
                    }
                }
            }
        }

        if (detail.quickSettings.isNotEmpty()) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.zones_quick_settings_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val labels = mapOf(
                        "always_online" to "Always Online",
                        "brotli" to "Brotli",
                        "http3" to "HTTP/3 (QUIC)",
                        "automatic_https_rewrites" to "Auto HTTPS Rewrites",
                        "ipv6" to "IPv6 Compatibility",
                        "websockets" to "WebSockets",
                    )
                    detail.quickSettings.forEach { (key, value) ->
                        val isOn = value.equals("on", ignoreCase = true)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = labels[key] ?: key,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (editModeEnabled) {
                                Switch(
                                    checked = isOn,
                                    onCheckedChange = { onToggleZoneSetting(key, it) },
                                    enabled = !isPerformingAction,
                                )
                            } else {
                                StatusPill(
                                    text = if (isOn) "ON" else "OFF",
                                    containerColor = if (isOn) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = if (isOn) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (detail.workerRoutes.isNotEmpty()) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.zones_worker_routes_title, detail.workerRoutes.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    detail.workerRoutes.forEach { route ->
                        Text(
                            text = "${route.pattern} -> ${route.script}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val securityLines = buildList {
            detail.sslMode?.takeIf { it.isNotBlank() }?.let {
                add(stringResource(R.string.zones_detail_ssl_mode, it))
            }
            detail.securityLevel?.takeIf { it.isNotBlank() }?.let {
                add(stringResource(R.string.zones_detail_security_level, it))
            }
            detail.minTlsVersion?.takeIf { it.isNotBlank() }?.let {
                add(stringResource(R.string.zones_detail_min_tls, it))
            }
            detail.alwaysUseHttps?.takeIf { it.isNotBlank() }?.let {
                add(stringResource(R.string.zones_detail_always_https, it))
            }
        }
        if (securityLines.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.zones_detail_security_posture),
                    style = MaterialTheme.typography.labelLarge,
                )
                securityLines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (detail.zone.nameServers.isNotEmpty()) {
            CopyableDetailField(
                label = stringResource(R.string.zones_detail_nameservers),
                value = detail.zone.nameServers.joinToString("\n"),
            )
        }

        HorizontalDivider()

        val trafficWindow = detail.traffic24h?.windowLabel ?: "24h"
        Text(
            text = stringResource(R.string.zones_detail_traffic_window, trafficWindow),
            style = MaterialTheme.typography.titleMedium,
        )

        if (detail.trafficPermissionMissing) {
            PermissionMissingCard(
                title = stringResource(R.string.zones_detail_analytics_missing_title),
                description = stringResource(R.string.zones_detail_analytics_missing_body),
            )
        } else if (!detail.trafficErrorMessage.isNullOrBlank()) {
            ErrorBanner(message = detail.trafficErrorMessage)
        } else if (detail.traffic24h != null) {
            val t = detail.traffic24h
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricStatCard(
                    label = stringResource(R.string.zones_metric_requests),
                    value = formatCompactNumber(t.totalRequests),
                    subtitle = stringResource(
                        R.string.zones_metric_cached_pct,
                        String.format(Locale.US, "%.1f", t.cacheHitRatioPercent),
                    ),
                    modifier = Modifier.weight(1f),
                )
                MetricStatCard(
                    label = stringResource(R.string.zones_metric_bandwidth),
                    value = formatBytes(t.totalBytes),
                    subtitle = stringResource(
                        R.string.zones_metric_threats,
                        formatCompactNumber(t.threats),
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricStatCard(
                    label = stringResource(R.string.zones_metric_encrypted),
                    value = "${String.format(Locale.US, "%.1f", t.encryptedRatioPercent)}%",
                    subtitle = formatCompactNumber(t.encryptedRequests),
                    modifier = Modifier.weight(1f),
                )
                MetricStatCard(
                    label = stringResource(R.string.zones_metric_page_views),
                    value = formatCompactNumber(t.pageViews),
                    subtitle = formatBytes(t.cachedBytes),
                    modifier = Modifier.weight(1f),
                )
            }
            val totalStatus = t.status2xx + t.status3xx + t.status4xx + t.status5xx
            if (totalStatus > 0L) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.zones_http_status_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("2xx: ${formatCompactNumber(t.status2xx)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text("3xx: ${formatCompactNumber(t.status3xx)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            Text("4xx: ${formatCompactNumber(t.status4xx)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                            Text("5xx: ${formatCompactNumber(t.status5xx)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            if (t.buckets.isNotEmpty()) {
                val maxReq = (t.buckets.maxOfOrNull { it.requests } ?: 1L).coerceAtLeast(1L)
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.zones_traffic_chart_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            t.buckets.forEach { pt ->
                                val fraction = (pt.requests.toFloat() / maxReq.toFloat()).coerceIn(0.08f, 1f)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height((44f * fraction).dp)
                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Text(
                                        text = pt.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.zones_detail_no_traffic),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showPurgeUrlsDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeUrlsDialog = false },
            title = { Text(stringResource(R.string.edit_purge_urls_cta)) },
            text = {
                OutlinedTextField(
                    value = purgeUrlsInput,
                    onValueChange = { purgeUrlsInput = it },
                    placeholder = { Text("https://${detail.zone.name}/path") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val raw = purgeUrlsInput
                        showPurgeUrlsDialog = false
                        purgeUrlsInput = ""
                        onPurgeCacheUrls(raw)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeUrlsDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text(stringResource(R.string.edit_purge_cache_cta)) },
            text = { Text(stringResource(R.string.edit_purge_cache_confirm, detail.zone.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmPurge = false
                        onPurgeCache()
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmPurge = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingUnderAttack?.let { enable ->
        AlertDialog(
            onDismissRequest = { pendingUnderAttack = null },
            title = { Text(stringResource(R.string.edit_under_attack_title)) },
            text = {
                Text(
                    stringResource(
                        if (enable) R.string.edit_under_attack_confirm_on else R.string.edit_under_attack_confirm_off,
                        detail.zone.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingUnderAttack = null
                        onToggleUnderAttack(enable)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnderAttack = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun ZoneDnsTab(
    zoneName: String,
    records: List<DnsRecordItem>,
    permissionMissing: Boolean,
    dnsDrift: DnsDriftSummary?,
    editModeEnabled: Boolean,
    isPerformingAction: Boolean,
    liveDnsChecks: Map<String, LiveDnsCheckState>,
    onToggleDnsProxy: (DnsRecordItem) -> Unit,
    onUpsertDnsRecord: (String?, String, String, String, Int, Boolean?, String?) -> Unit,
    onDeleteDnsRecord: (String) -> Unit,
    onCheckLiveDns: (DnsRecordItem) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zones_dns_missing_title),
            description = stringResource(R.string.zones_dns_missing_body),
        )
        return
    }

    val context = LocalContext.current
    val copiedToast = stringResource(R.string.action_copied)
    var dnsQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("ALL") }
    var pendingProxyToggle by remember { mutableStateOf<DnsRecordItem?>(null) }
    var editingRecord by remember { mutableStateOf<DnsRecordItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteRecord by remember { mutableStateOf<DnsRecordItem?>(null) }

    val availableTypes = remember(records) {
        listOf("ALL") + records.map { it.type }.distinct().sorted()
    }
    val filtered = remember(records, dnsQuery, selectedType) {
        val q = dnsQuery.trim()
        records.filter { rec ->
            val matchesType = selectedType == "ALL" || rec.type.equals(selectedType, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                rec.name.contains(q, ignoreCase = true) ||
                rec.content.contains(q, ignoreCase = true)
            matchesType && matchesQuery
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (dnsDrift != null && dnsDrift.hasChanges) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.zones_dns_drift_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Text(
                        text = stringResource(
                            R.string.zones_dns_drift_summary,
                            dnsDrift.addedCount,
                            dnsDrift.modifiedCount,
                            dnsDrift.removedCount,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    dnsDrift.changedDescriptions.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }

        if (records.isNotEmpty()) {
            val mxCount = records.count { it.type.equals("MX", ignoreCase = true) }
            val txtRecords = records.filter { it.type.equals("TXT", ignoreCase = true) }
            val hasSpf = txtRecords.any { it.content.contains("v=spf1", ignoreCase = true) }
            val dmarcRec = txtRecords.firstOrNull {
                it.name.startsWith("_dmarc", ignoreCase = true) || it.content.contains("v=DMARC1", ignoreCase = true)
            }
            val dmarcPolicy = dmarcRec?.content?.let { raw ->
                Regex("p=([a-zA-Z]+)").find(raw)?.groupValues?.getOrNull(1)
            }
            val hasDkim = records.any { it.name.contains("_domainkey", ignoreCase = true) }
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.zones_email_health_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val dmarcLabel = when {
                        dmarcRec == null -> "-- DMARC"
                        !dmarcPolicy.isNullOrBlank() -> "OK DMARC (p=$dmarcPolicy)"
                        else -> "OK DMARC"
                    }
                    Text(
                        text = "MX: $mxCount • ${if (hasSpf) "OK" else "--"} SPF • $dmarcLabel • ${if (hasDkim) "OK" else "--"} DKIM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        OutlinedTextField(
            value = dnsQuery,
            onValueChange = { dnsQuery = it },
            placeholder = { Text(stringResource(R.string.zones_dns_search_placeholder)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (dnsQuery.isNotEmpty()) {
                    IconButton(onClick = { dnsQuery = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.action_clear))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableTypes.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = type },
                        label = { Text(if (type == "ALL") stringResource(R.string.filter_all) else type) },
                    )
                }
            }
            if (editModeEnabled) {
                TextButton(
                    onClick = { showCreateDialog = true },
                    enabled = !isPerformingAction,
                ) {
                    Text(stringResource(R.string.zones_dns_add_cta))
                }
            }
            if (records.isNotEmpty()) {
                val exportTitle = stringResource(R.string.zones_dns_export_bind_title, zoneName)
                TextButton(
                    onClick = {
                        val bindText = buildBindZoneFile(zoneName, records)
                        sharePlainText(context, exportTitle, bindText)
                    },
                ) {
                    Text(stringResource(R.string.zones_dns_export_bind_cta))
                }
            }
        }

        if (filtered.isEmpty()) {
            Text(
                text = stringResource(R.string.zones_dns_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            filtered.forEach { rec ->
                OutlinedCard(
                    onClick = {
                        copyToClipboard(context, rec.name, rec.content)
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    text = rec.type,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                StatusPill(
                                    text = stringResource(
                                        if (rec.proxied) R.string.zones_dns_proxied else R.string.zones_dns_dns_only,
                                    ),
                                    containerColor = if (rec.proxied) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = if (rec.proxied) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Text(
                                text = if (rec.ttl == 1) "Auto" else "${rec.ttl}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val privacyMasked = LocalPrivacyMaskEnabled.current
                                Text(text = maskDomain(rec.name, privacyMasked), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (privacyMasked) {
                                        if (rec.type.equals("A", true) || rec.type.equals("AAAA", true)) {
                                            maskIp(rec.content, true)
                                        } else {
                                            "••••••••"
                                        }
                                    } else {
                                        rec.content
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                            if (editModeEnabled && rec.proxiable) {
                                Switch(
                                    checked = rec.proxied,
                                    onCheckedChange = { pendingProxyToggle = rec },
                                    enabled = !isPerformingAction,
                                )
                            }
                        }
                        if (!rec.comment.isNullOrBlank()) {
                            Text(
                                text = rec.comment,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val liveState = liveDnsChecks[rec.id]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { onCheckLiveDns(rec) },
                                enabled = liveState?.isLoading != true,
                            ) {
                                Text(
                                    text = if (liveState?.isLoading == true) {
                                        stringResource(R.string.zones_dns_live_checking)
                                    } else {
                                        stringResource(R.string.zones_dns_live_check_cta)
                                    },
                                )
                            }
                            if (editModeEnabled) {
                                Row {
                                    TextButton(
                                        onClick = { editingRecord = rec },
                                        enabled = !isPerformingAction,
                                    ) { Text(stringResource(R.string.action_edit)) }
                                    TextButton(
                                        onClick = { pendingDeleteRecord = rec },
                                        enabled = !isPerformingAction,
                                    ) { Text(stringResource(R.string.action_delete)) }
                                }
                            }
                        }
                        liveState?.result?.let { live ->
                            val answerText = if (live.answers.isEmpty()) {
                                stringResource(R.string.zones_dns_live_no_answer, live.rcode)
                            } else {
                                live.answers.joinToString("\n") { "${it.data} (TTL ${it.ttl}s)" }
                            }
                            Text(
                                text = if (live.flattenedViaProxy) {
                                    stringResource(R.string.zones_dns_live_result_proxied_prefix, answerText)
                                } else {
                                    stringResource(R.string.zones_dns_live_result_prefix, answerText)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        liveState?.error?.let { err ->
                            Text(
                                text = err.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingRecord != null) {
        val existing = editingRecord
        var type by remember(existing) { mutableStateOf(existing?.type ?: "A") }
        var name by remember(existing) { mutableStateOf(existing?.name ?: zoneName) }
        var content by remember(existing) { mutableStateOf(existing?.content ?: "") }
        var ttlText by remember(existing) { mutableStateOf((existing?.ttl ?: 1).toString()) }
        var proxied by remember(existing) { mutableStateOf(existing?.proxied ?: true) }
        var comment by remember(existing) { mutableStateOf(existing?.comment ?: "") }
        val proxiableType = type in listOf("A", "AAAA", "CNAME")

        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                editingRecord = null
            },
            title = {
                Text(
                    stringResource(
                        if (existing == null) R.string.zones_dns_add_title else R.string.zones_dns_edit_title,
                    ),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("A", "AAAA", "CNAME", "TXT", "MX").forEach { t ->
                            FilterChip(
                                selected = type == t,
                                onClick = { type = t },
                                label = { Text(t) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Content") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ttlText,
                        onValueChange = { ttlText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("TTL (1 = Auto)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it },
                        label = { Text("Comment") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (proxiableType) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.zones_dns_proxied))
                            Switch(checked = proxied, onCheckedChange = { proxied = it })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ttl = ttlText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                        onUpsertDnsRecord(
                            existing?.id,
                            type,
                            name,
                            content,
                            ttl,
                            if (proxiableType) proxied else null,
                            comment,
                        )
                        showCreateDialog = false
                        editingRecord = null
                    },
                    enabled = name.isNotBlank() && content.isNotBlank(),
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        editingRecord = null
                    },
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingDeleteRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRecord = null },
            title = { Text(stringResource(R.string.zones_dns_delete_title)) },
            text = { Text(stringResource(R.string.zones_dns_delete_confirm, rec.type, rec.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRecord = null
                        onDeleteDnsRecord(rec.id)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRecord = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingProxyToggle?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingProxyToggle = null },
            title = { Text(stringResource(R.string.edit_dns_proxy_title)) },
            text = {
                Text(
                    stringResource(
                        if (!rec.proxied) R.string.edit_dns_proxy_confirm_on else R.string.edit_dns_proxy_confirm_off,
                        rec.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingProxyToggle = null
                        onToggleDnsProxy(rec)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingProxyToggle = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private fun buildBindZoneFile(zoneName: String, records: List<DnsRecordItem>): String = buildString {
    appendLine("; BIND Zone Export for $zoneName")
    appendLine("; Generated by CF Panel")
    appendLine("\$ORIGIN ${zoneName.trimEnd('.')}.")
    appendLine()
    records.forEach { rec ->
        val host = if (rec.name.endsWith(".")) rec.name else "${rec.name}."
        val ttl = if (rec.ttl <= 1) 1 else rec.ttl
        val prio = rec.priority?.let { "$it " }.orEmpty()
        val content = if (rec.type.equals("TXT", ignoreCase = true) && !rec.content.startsWith("\"")) {
            "\"${rec.content}\""
        } else {
            rec.content
        }
        val proxyNote = if (rec.proxied) " ; cf_tags=cf-proxied:true" else ""
        appendLine("$host\t$ttl\tIN\t${rec.type}\t$prio$content$proxyNote")
    }
}

@Composable
private fun ZoneRulesTab(rules: List<ZoneRuleItem>) {
    if (rules.isEmpty()) {
        Text(
            text = stringResource(R.string.zones_rules_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rules.forEach { rule ->
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${rule.phaseLabel}: ${rule.description}",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (rule.enabled) rule.action else stringResource(R.string.status_disabled),
                            containerColor = if (rule.enabled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = if (rule.enabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (rule.expression.isNotBlank()) {
                        Text(
                            text = rule.expression,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneSslTab(
    packs: List<EdgeCertificatePack>,
    permissionMissing: Boolean,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zones_ssl_missing_title),
            description = stringResource(R.string.zones_ssl_missing_body),
        )
        return
    }

    if (packs.isEmpty()) {
        Text(
            text = stringResource(R.string.zones_ssl_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        packs.forEach { pack ->
            val daysLeft = daysUntilIsoDate(pack.expiresOn)
            val isExpiringSoon = daysLeft != null && daysLeft <= 30L
            val isActive = pack.status.equals("active", ignoreCase = true)
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = pack.type, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = pack.status,
                            containerColor = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            contentColor = if (isActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            },
                        )
                    }
                    if (pack.hosts.isNotEmpty()) {
                        Text(
                            text = pack.hosts.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = listOf(pack.certificateAuthority, pack.validationMethod)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!pack.expiresOn.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.profiles_expires, pack.expiresOn),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isExpiringSoon) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
