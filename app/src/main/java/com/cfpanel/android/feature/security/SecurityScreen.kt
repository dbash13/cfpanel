package com.cfpanel.android.feature.security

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.CachedSnapshotBadge
import com.cfpanel.android.core.designsystem.components.CopyableDetailField
import com.cfpanel.android.core.designsystem.components.ErrorBanner
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.MetricStatCard
import com.cfpanel.android.core.designsystem.components.PermissionMissingCard
import com.cfpanel.android.core.designsystem.components.RefreshOnResumeEffect
import com.cfpanel.android.core.designsystem.components.StatusPill
import com.cfpanel.android.core.designsystem.components.asString
import com.cfpanel.android.core.designsystem.components.formatCompactNumber
import com.cfpanel.android.core.designsystem.components.formatCountryDisplayName
import com.cfpanel.android.core.designsystem.components.maskDomain
import com.cfpanel.android.core.designsystem.components.maskIp
import com.cfpanel.android.core.designsystem.components.maskSecretId
import com.cfpanel.android.core.designsystem.components.sharePlainText
import com.cfpanel.android.core.model.AuditCheckStatus
import com.cfpanel.android.core.model.AuditQuickFixAction
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.FirewallConfigOverview
import com.cfpanel.android.core.model.FirewallEvent
import com.cfpanel.android.core.model.FirewallRuleItem
import com.cfpanel.android.core.model.FirewallSummary
import com.cfpanel.android.core.model.FirewallTimeBucket
import com.cfpanel.android.core.model.IpAccessRuleItem
import com.cfpanel.android.core.model.OriginMetric
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.WafProtectionHighlights
import java.util.Locale

internal fun firewallEventItemKey(index: Int, event: FirewallEvent): String =
    "${index}_${event.rayId}_${event.datetime}_${event.zoneId}_${event.ruleId}_${event.action}"

private val ACTION_FILTERS = listOf(
    "all" to R.string.security_all_actions,
    "block" to R.string.security_action_block,
    "managed_challenge" to R.string.security_action_managed_challenge,
    "jschallenge" to R.string.security_action_js_challenge,
    "skip" to R.string.security_action_skip,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    editCapabilities: EditCapabilities = EditCapabilities(),
    requestedTab: SecurityTab? = null,
    onConsumeRequestedTab: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SecurityViewModel = hiltViewModel(),
) {
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            viewModel.onSelectTab(requestedTab)
            onConsumeRequestedTab()
        }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshOnResumeEffect(onResumeRefresh = viewModel::refresh)
    val context = LocalContext.current
    val incidentReportTitle = stringResource(R.string.security_incident_report_title)
    var showFiltersSheet by remember { mutableStateOf(false) }
    var showHighlightsSheet by remember { mutableStateOf(false) }

    val activeFilterCount = (if (uiState.selectedZoneId != null) 1 else 0) +
        (if (uiState.timeRange != TimeRangeWindow.TWENTY_FOUR_HOURS && uiState.selectedTab != SecurityTab.CONFIG) 1 else 0) +
        (if (uiState.selectedAction != "all" && uiState.selectedTab == SecurityTab.EVENTS) 1 else 0) +
        (if (uiState.selectedCountry != "all" && uiState.selectedTab == SecurityTab.EVENTS) 1 else 0) +
        (if (uiState.ruleOrSourceQuery.isNotBlank() && uiState.selectedTab == SecurityTab.EVENTS) 1 else 0)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact single top row: sub-tabs + Filter sheet button + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SecurityTab.entries.forEach { tab ->
                    val labelRes = when (tab) {
                        SecurityTab.EVENTS -> R.string.security_tab_events
                        SecurityTab.ANALYTICS -> R.string.security_tab_analytics
                        SecurityTab.ORIGINS -> R.string.security_tab_origins
                        SecurityTab.CONFIG -> R.string.security_tab_config
                        SecurityTab.POSTURE -> R.string.security_tab_posture
                    }
                    FilterChip(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.onSelectTab(tab) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            if (uiState.summary != null) {
                IconButton(
                    onClick = {
                        val summary = uiState.summary ?: return@IconButton
                        val scopeLabel = uiState.zones.firstOrNull { it.id == uiState.selectedZoneId }?.name ?: "All zones"
                        val report = buildIncidentReportText(
                            scopeLabel = scopeLabel,
                            windowLabel = uiState.timeRange.label,
                            summary = summary,
                        )
                        sharePlainText(context, incidentReportTitle, report)
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.security_export_incident_report),
                    )
                }
            }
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

        if (uiState.summary?.isFromCache == true && uiState.selectedTab != SecurityTab.CONFIG) {
            CachedSnapshotBadge()
        }

        val hasFreePlanZone = remember(uiState.zones, uiState.selectedZoneId) {
            val scoped = if (uiState.selectedZoneId != null) {
                uiState.zones.filter { it.id == uiState.selectedZoneId }
            } else {
                uiState.zones
            }
            scoped.isEmpty() || scoped.any { it.planName.contains("free", ignoreCase = true) }
        }
        if (
            uiState.timeRange == TimeRangeWindow.SEVEN_DAYS &&
            hasFreePlanZone &&
            uiState.selectedTab in setOf(SecurityTab.EVENTS, SecurityTab.ANALYTICS, SecurityTab.ORIGINS)
        ) {
            Text(
                text = stringResource(R.string.security_free_plan_retention_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        uiState.errorMessage?.let { error ->
            ErrorBanner(
                message = error.asString(),
                onRetry = viewModel::refresh,
            )
        }

        when (uiState.selectedTab) {
            SecurityTab.EVENTS -> EventsTabContent(
                uiState = uiState,
                viewModel = viewModel,
                onOpenHighlightsDetail = { showHighlightsSheet = true },
                modifier = Modifier.weight(1f),
            )
            SecurityTab.ANALYTICS -> SecurityAnalyticsTabContent(
                uiState = uiState,
                onRefresh = viewModel::refresh,
                onSelectCountry = { code ->
                    viewModel.onSelectCountry(code)
                    viewModel.onSelectTab(SecurityTab.EVENTS)
                },
                modifier = Modifier.weight(1f),
            )
            SecurityTab.ORIGINS -> OriginsTabContent(
                uiState = uiState,
                onRefresh = viewModel::refresh,
                onInspectOrigin = viewModel::inspectOriginQuery,
                modifier = Modifier.weight(1f),
            )
            SecurityTab.CONFIG -> FirewallConfigTabContent(
                config = uiState.firewallConfig,
                isLoading = uiState.isLoadingConfig,
                editModeEnabled = editCapabilities.canEditWafRules,
                isUpdatingRule = uiState.isUpdatingRule,
                onToggleRule = viewModel::toggleFirewallRule,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            )
            SecurityTab.POSTURE -> PostureTabContent(
                uiState = uiState,
                canQuickFix = editCapabilities.canEditZoneSecurityAndCache,
                onSelectFilter = viewModel::onSelectPostureFilter,
                onApplyFix = viewModel::applyPostureQuickFix,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showFiltersSheet) {
        ModalBottomSheet(onDismissRequest = { showFiltersSheet = false }) {
            SecurityFiltersSheet(
                uiState = uiState,
                viewModel = viewModel,
                activeFilterCount = activeFilterCount,
            )
        }
    }

    if (showHighlightsSheet) {
        uiState.summary?.highlights?.let { highlights ->
            ModalBottomSheet(onDismissRequest = { showHighlightsSheet = false }) {
                WafHighlightsDetailSheet(
                    highlights = highlights,
                    timeRangeLabel = uiState.timeRange.label,
                    onFilterMitigated = {
                        showHighlightsSheet = false
                        viewModel.onSelectAction("mitigated")
                    },
                    onOpenOrigins = {
                        showHighlightsSheet = false
                        viewModel.onSelectTab(SecurityTab.ORIGINS)
                    },
                )
            }
        }
    }

    uiState.selectedEvent?.let { event ->
        ModalBottomSheet(onDismissRequest = viewModel::closeEventDetail) {
            FirewallEventDetailSheet(
                event = event,
                editModeEnabled = editCapabilities.canEditWafRules,
                isUpdating = uiState.isUpdatingRule,
                actionFeedback = uiState.actionFeedback?.asString(),
                onBlockIp = { viewModel.blockEventIp(event) },
            )
        }
    }
}

@Composable
private fun SecurityFiltersSheet(
    uiState: SecurityUiState,
    viewModel: SecurityViewModel,
    activeFilterCount: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        viewModel.onSelectZone(null)
                        viewModel.onSelectTimeRange(TimeRangeWindow.TWENTY_FOUR_HOURS)
                        viewModel.onSelectAction("all")
                        viewModel.onSelectCountry("all")
                        viewModel.onRuleQueryChange("")
                    },
                ) {
                    Text(stringResource(R.string.filters_clear_all))
                }
            }
        }

        if (uiState.zones.isNotEmpty()) {
            Text(
                text = stringResource(R.string.filters_domain),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.selectedTab != SecurityTab.CONFIG) {
                    FilterChip(
                        selected = uiState.selectedZoneId == null,
                        onClick = { viewModel.onSelectZone(null) },
                        label = { Text(stringResource(R.string.security_all_domains)) },
                    )
                }
                uiState.zones.take(15).forEach { zone ->
                    val isSelected = if (uiState.selectedTab == SecurityTab.CONFIG && uiState.selectedZoneId == null) {
                        zone.id == uiState.zones.firstOrNull()?.id
                    } else {
                        uiState.selectedZoneId == zone.id
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { viewModel.onSelectZone(zone.id) },
                        label = { Text(zone.name) },
                    )
                }
            }
        }

        if (uiState.selectedTab != SecurityTab.CONFIG) {
            Text(
                text = stringResource(R.string.filters_time_range),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimeRangeWindow.entries.forEach { range ->
                    FilterChip(
                        selected = uiState.timeRange == range,
                        onClick = { viewModel.onSelectTimeRange(range) },
                        label = { Text(range.label) },
                    )
                }
            }
        }

        if (uiState.selectedTab == SecurityTab.EVENTS) {
            Text(
                text = stringResource(R.string.filters_action),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ACTION_FILTERS.forEach { (key, labelRes) ->
                    FilterChip(
                        selected = uiState.selectedAction == key,
                        onClick = { viewModel.onSelectAction(key) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            val topCountries = uiState.summary?.topCountries.orEmpty()
            if (topCountries.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.filters_country),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.selectedCountry == "all",
                        onClick = { viewModel.onSelectCountry("all") },
                        label = { Text(stringResource(R.string.security_all_countries)) },
                    )
                    topCountries.forEach { (country, count) ->
                        FilterChip(
                            selected = uiState.selectedCountry == country,
                            onClick = { viewModel.onSelectCountry(country) },
                            label = { Text("${formatCountryDisplayName(country)} ($count)") },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = uiState.ruleOrSourceQuery,
                onValueChange = viewModel::onRuleQueryChange,
                placeholder = { Text(stringResource(R.string.security_search_placeholder)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.ruleOrSourceQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onRuleQueryChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventsTabContent(
    uiState: SecurityUiState,
    viewModel: SecurityViewModel,
    onOpenHighlightsDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {

        if (uiState.permissionMissing) {
            PermissionMissingCard(
                title = stringResource(R.string.security_permission_missing_title),
                description = stringResource(R.string.security_permission_missing_body),
            )
            return
        }

        if (uiState.isLoading && uiState.summary == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val summary = uiState.summary
        val events = uiState.filteredEvents

        PullToRefreshBox(
            isRefreshing = uiState.isLoading,
            onRefresh = viewModel::refresh,
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (summary != null) {
                    summary.highlights?.let { h ->
                        item {
                            WafProtectionHighlightsCard(
                                highlights = h,
                                onClick = onOpenHighlightsDetail,
                            )
                        }
                    }
                    item {
                        SecurityMetricsHeader(
                            summary = summary,
                            timeRangeLabel = uiState.timeRange.label,
                            onFilterAll = {
                                viewModel.onSelectAction("all")
                                viewModel.onSelectCountry("all")
                            },
                            onFilterBlocked = { viewModel.onSelectAction("block") },
                            onFilterMitigated = { viewModel.onSelectAction("mitigated") },
                            onFilterTopCountry = { country -> viewModel.onSelectCountry(country) },
                        )
                    }
                    if (summary.buckets.isNotEmpty()) {
                        item {
                            FirewallSpikeChart(buckets = summary.buckets)
                        }
                    }
                }

                if (events.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.security_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = events,
                        key = ::firewallEventItemKey,
                    ) { _, event ->
                        FirewallEventCard(
                            event = event,
                            onClick = { viewModel.openEventDetail(event) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WafProtectionHighlightsCard(
    highlights: WafProtectionHighlights,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (highlights.isSpikeDetected) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
        ),
    ) {
        val textColor = if (highlights.isSpikeDetected) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.security_waf_highlights_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                )
                if (highlights.isSpikeDetected) {
                    StatusPill(
                        text = stringResource(
                            R.string.security_spike_badge,
                            String.format(Locale.US, "%.1f", highlights.spikeMultiplier),
                        ),
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                }
            }
            Text(
                text = stringResource(
                    R.string.security_waf_highlights_summary,
                    formatCompactNumber(highlights.neutralizedCount),
                    highlights.uniqueBlockedIps,
                    highlights.uniqueCountries,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
            )
            val layers = buildList {
                if (highlights.managedWafCount > 0L) add("WAF Managed: ${highlights.managedWafCount}")
                if (highlights.customWafCount > 0L) add("Custom WAF: ${highlights.customWafCount}")
                if (highlights.botMitigationCount > 0L) add("Bot Fight: ${highlights.botMitigationCount}")
                if (highlights.ddosAndRateLimitCount > 0L) add("DDoS/RateLimit: ${highlights.ddosAndRateLimitCount}")
            }
            if (layers.isNotEmpty()) {
                Text(
                    text = layers.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor,
                )
            }
            Text(
                text = stringResource(R.string.security_waf_highlights_tap_hint),
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun WafHighlightsDetailSheet(
    highlights: WafProtectionHighlights,
    timeRangeLabel: String,
    onFilterMitigated: () -> Unit,
    onOpenOrigins: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.security_waf_detail_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (highlights.isSpikeDetected) {
                StatusPill(
                    text = stringResource(
                        R.string.security_spike_badge,
                        String.format(Locale.US, "%.1f", highlights.spikeMultiplier),
                    ),
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricStatCard(
                label = stringResource(R.string.security_waf_detail_neutralized),
                value = formatCompactNumber(highlights.neutralizedCount),
                subtitle = timeRangeLabel,
                modifier = Modifier.weight(1f),
            )
            MetricStatCard(
                label = stringResource(R.string.security_waf_detail_rate),
                value = "${highlights.lastHourCount}/h",
                subtitle = "avg ${String.format(Locale.US, "%.1f", highlights.hourlyAverage)}/h",
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(
                R.string.security_waf_highlights_summary,
                formatCompactNumber(highlights.neutralizedCount),
                highlights.uniqueBlockedIps,
                highlights.uniqueCountries,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Text(
            text = stringResource(R.string.security_waf_detail_layers),
            style = MaterialTheme.typography.titleMedium,
        )
        DetailField("Managed WAF", formatCompactNumber(highlights.managedWafCount))
        DetailField("Custom WAF", formatCompactNumber(highlights.customWafCount))
        DetailField("Bot Fight / Mitigation", formatCompactNumber(highlights.botMitigationCount))
        DetailField("DDoS / Rate Limiting", formatCompactNumber(highlights.ddosAndRateLimitCount))
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onFilterMitigated,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.security_waf_detail_view_events))
            }
            FilledTonalButton(
                onClick = onOpenOrigins,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.security_waf_detail_view_origins))
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostureTabContent(
    uiState: SecurityUiState,
    canQuickFix: Boolean,
    onSelectFilter: (PostureFilter) -> Unit,
    onApplyFix: (String, AuditQuickFixAction) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.isLoadingPosture && uiState.zonePostures.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val allPostures = uiState.zonePostures
    val visible = uiState.visiblePostures
    val avgScore = if (allPostures.isNotEmpty()) allPostures.map { it.report.score }.average().toInt() else 0
    val compliantCount = allPostures.count { it.report.issueCount == 0 }
    val totalIssues = allPostures.sumOf { it.report.issueCount }

    PullToRefreshBox(
        isRefreshing = uiState.isLoadingPosture,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxWidth(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (allPostures.isNotEmpty()) {
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = when {
                                avgScore >= 85 -> MaterialTheme.colorScheme.secondaryContainer
                                avgScore >= 60 -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.errorContainer
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.security_posture_avg_score),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.security_posture_domains_summary,
                                        compliantCount,
                                        allPostures.size,
                                        totalIssues,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            StatusPill(
                                text = "$avgScore/100",
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            val ctx = LocalContext.current
                            val privacyMasked = LocalPrivacyMaskEnabled.current
                            val postureShareTitle = stringResource(R.string.security_posture_avg_score)
                            IconButton(
                                onClick = {
                                    val md = buildString {
                                        appendLine("# Cloudflare Security Posture Report")
                                        appendLine("- Average score: $avgScore/100 ($compliantCount/${allPostures.size} compliant, $totalIssues open checks)")
                                        appendLine()
                                        allPostures.forEach { item ->
                                            appendLine("## ${maskDomain(item.zone.name, privacyMasked)} (${item.report.score}/100)")
                                            item.report.checks.forEach { chk ->
                                                appendLine("- [${chk.status.name}] ${chk.id}: ${chk.detail}")
                                            }
                                            appendLine()
                                        }
                                        appendLine("Generated by CF Panel")
                                    }
                                    sharePlainText(ctx, postureShareTitle, md)
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.security_posture_export_cd),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.postureFilter == PostureFilter.ALL,
                        onClick = { onSelectFilter(PostureFilter.ALL) },
                        label = { Text(stringResource(R.string.filter_all)) },
                    )
                    FilterChip(
                        selected = uiState.postureFilter == PostureFilter.ISSUES_ONLY,
                        onClick = { onSelectFilter(PostureFilter.ISSUES_ONLY) },
                        label = { Text(stringResource(R.string.security_posture_filter_issues)) },
                    )
                    FilterChip(
                        selected = uiState.postureFilter == PostureFilter.COMPLIANT,
                        onClick = { onSelectFilter(PostureFilter.COMPLIANT) },
                        label = { Text(stringResource(R.string.security_posture_filter_compliant)) },
                    )
                }
            }

            if (visible.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.security_posture_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(visible, key = { it.zone.id }) { item ->
                    var expanded by remember(item.zone.id) { mutableStateOf(item.report.issueCount > 0) }
                    OutlinedCard(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.fillMaxWidth(),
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
                                        text = maskDomain(item.zone.name, LocalPrivacyMaskEnabled.current),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.zones_audit_summary,
                                            item.report.passedCount,
                                            item.report.checks.size,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    text = "${item.report.score}/100",
                                    containerColor = when {
                                        item.report.score >= 85 -> MaterialTheme.colorScheme.secondaryContainer
                                        item.report.score >= 60 -> MaterialTheme.colorScheme.tertiaryContainer
                                        else -> MaterialTheme.colorScheme.errorContainer
                                    },
                                    contentColor = when {
                                        item.report.score >= 85 -> MaterialTheme.colorScheme.onSecondaryContainer
                                        item.report.score >= 60 -> MaterialTheme.colorScheme.onTertiaryContainer
                                        else -> MaterialTheme.colorScheme.onErrorContainer
                                    },
                                )
                            }
                            if (expanded) {
                                HorizontalDivider()
                                item.report.checks.forEach { check ->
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
                                    val statusBadge = when (check.status) {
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
                                                text = "$statusBadge • $checkLabel",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = when (check.status) {
                                                    AuditCheckStatus.PASS -> MaterialTheme.colorScheme.primary
                                                    AuditCheckStatus.WARN -> MaterialTheme.colorScheme.tertiary
                                                    AuditCheckStatus.FAIL -> MaterialTheme.colorScheme.error
                                                },
                                            )
                                            Text(
                                                text = check.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (canQuickFix && check.quickFixAction != null) {
                                            TextButton(
                                                onClick = { onApplyFix(item.zone.id, check.quickFixAction) },
                                                enabled = !uiState.isUpdatingRule,
                                            ) {
                                                Text(stringResource(R.string.zones_audit_fix_cta))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SecurityMetricsHeader(
    summary: FirewallSummary,
    timeRangeLabel: String,
    onFilterAll: () -> Unit,
    onFilterBlocked: () -> Unit,
    onFilterMitigated: () -> Unit,
    onFilterTopCountry: (String) -> Unit,
) {
    val blockedCount = summary.actionCounts["block"] ?: 0L
    val challengeCount = (summary.actionCounts["managed_challenge"] ?: 0L) +
        (summary.actionCounts["jschallenge"] ?: 0L)
    val mitigatedPct = if (summary.totalCount > 0L) {
        ((blockedCount + challengeCount).toDouble() / summary.totalCount.toDouble()) * 100.0
    } else {
        0.0
    }
    val topCountry = summary.topCountries.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricStatCard(
                label = stringResource(R.string.security_metric_total),
                value = formatCompactNumber(summary.totalCount),
                subtitle = timeRangeLabel,
                onClick = onFilterAll,
                modifier = Modifier.weight(1f),
            )
            MetricStatCard(
                label = stringResource(R.string.security_metric_blocked),
                value = formatCompactNumber(blockedCount),
                subtitle = stringResource(
                    R.string.security_metric_challenged,
                    formatCompactNumber(challengeCount),
                ),
                onClick = onFilterBlocked,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricStatCard(
                label = stringResource(R.string.security_metric_mitigation_rate),
                value = "${String.format(Locale.US, "%.1f", mitigatedPct)}%",
                subtitle = stringResource(
                    R.string.security_metric_unique_ips,
                    summary.topBlockedIps.size,
                ),
                onClick = onFilterMitigated,
                modifier = Modifier.weight(1f),
            )
            MetricStatCard(
                label = stringResource(R.string.security_metric_top_country),
                value = topCountry?.first ?: "--",
                subtitle = topCountry?.second?.let {
                    formatCompactNumber(it)
                },
                onClick = topCountry?.first?.let { country -> { onFilterTopCountry(country) } },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OriginsTabContent(
    uiState: SecurityUiState,
    onRefresh: () -> Unit,
    onInspectOrigin: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.security_permission_missing_title),
            description = stringResource(R.string.security_permission_missing_body),
            modifier = modifier,
        )
        return
    }

    val summary = uiState.summary
    if (uiState.isLoading && summary == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (summary == null || summary.events.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.security_origins_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = uiState.isLoading,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.security_origins_top_ips),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(summary.topBlockedIps, key = { "ip_${it.label}" }) { metric ->
                val masked = LocalPrivacyMaskEnabled.current
                val displayMetric = if (masked) {
                    metric.copy(label = maskIp(metric.label, true))
                } else {
                    metric
                }
                OriginMetricRow(metric = displayMetric, onClick = { onInspectOrigin(metric.label) })
            }

            if (summary.topBlockedAsns.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.security_origins_top_asns),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(summary.topBlockedAsns, key = { "asn_${it.label}" }) { metric ->
                    OriginMetricRow(metric = metric, onClick = { onInspectOrigin(metric.subtitle) })
                }
            }

            if (summary.topTargetedPaths.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.security_origins_top_paths),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(summary.topTargetedPaths, key = { "path_${it.label}" }) { metric ->
                    OriginMetricRow(metric = metric, onClick = { onInspectOrigin(metric.label) })
                }
            }

            if (summary.topSources.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.security_origins_top_sources),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(summary.topSources, key = { "src_${it.label}" }) { metric ->
                    OriginMetricRow(metric = metric, onClick = { onInspectOrigin(metric.label) })
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun OriginMetricRow(
    metric: OriginMetric,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = metric.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                if (metric.subtitle.isNotBlank()) {
                    Text(
                        text = metric.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            StatusPill(
                text = formatCompactNumber(metric.count),
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FirewallConfigTabContent(
    config: FirewallConfigOverview?,
    isLoading: Boolean,
    editModeEnabled: Boolean,
    isUpdatingRule: Boolean,
    onToggleRule: (FirewallRuleItem, Boolean) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedRule by remember { mutableStateOf<FirewallRuleItem?>(null) }
    var selectedIpRule by remember { mutableStateOf<IpAccessRuleItem?>(null) }
    var pendingRuleToggle by remember { mutableStateOf<Pair<FirewallRuleItem, Boolean>?>(null) }
    if (isLoading && config == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (config == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.security_config_select_zone),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    if (config.permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.security_permission_missing_title),
            description = stringResource(R.string.security_permission_missing_body),
            modifier = modifier,
        )
        return
    }

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.zones_detail_security_posture),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        config.securityLevel?.let {
                            Text(
                                text = stringResource(R.string.zones_detail_security_level, it),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        config.sslMode?.let {
                            Text(
                                text = stringResource(R.string.zones_detail_ssl_mode, it),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        config.minTlsVersion?.let {
                            Text(
                                text = stringResource(R.string.zones_detail_min_tls, it),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        config.alwaysUseHttps?.let {
                            Text(
                                text = stringResource(R.string.zones_detail_always_https, it),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.security_config_custom_waf, config.customWafRules.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (config.customWafRules.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.security_config_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(config.customWafRules, key = { "waf_${it.id}" }) { rule ->
                    FirewallRuleCard(
                        rule = rule,
                        editModeEnabled = editModeEnabled && rule.rulesetId.isNotBlank(),
                        isUpdating = isUpdatingRule,
                        onToggleEnabled = { pendingRuleToggle = rule to it },
                        onClick = { selectedRule = rule },
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.security_config_rate_limit, config.rateLimitRules.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (config.rateLimitRules.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.security_config_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(config.rateLimitRules, key = { "rl_${it.id}" }) { rule ->
                    FirewallRuleCard(
                        rule = rule,
                        editModeEnabled = editModeEnabled && rule.rulesetId.isNotBlank(),
                        isUpdating = isUpdatingRule,
                        onToggleEnabled = { pendingRuleToggle = rule to it },
                        onClick = { selectedRule = rule },
                    )
                }
            }

            if (config.managedRules.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.security_config_managed, config.managedRules.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(config.managedRules, key = { "mgd_${it.id}" }) { rule ->
                    FirewallRuleCard(
                        rule = rule,
                        editModeEnabled = false,
                        isUpdating = false,
                        onToggleEnabled = {},
                        onClick = { selectedRule = rule },
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.security_config_ip_access, config.ipAccessRules.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (config.ipAccessRules.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.security_config_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(config.ipAccessRules, key = { "ipr_${it.id}" }) { rule ->
                    OutlinedCard(
                        onClick = { selectedIpRule = rule },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "${rule.target}: ${rule.value}", style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    text = rule.mode,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (rule.notes.isNotBlank()) {
                                Text(
                                    text = rule.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    selectedRule?.let { rule ->
        ModalBottomSheet(onDismissRequest = { selectedRule = null }) {
            FirewallRuleDetailSheet(rule = rule)
        }
    }

    selectedIpRule?.let { ipRule ->
        ModalBottomSheet(onDismissRequest = { selectedIpRule = null }) {
            IpAccessRuleDetailSheet(rule = ipRule)
        }
    }

    pendingRuleToggle?.let { (rule, newEnabled) ->
        AlertDialog(
            onDismissRequest = { pendingRuleToggle = null },
            title = { Text(rule.description) },
            text = {
                Text(
                    stringResource(
                        if (newEnabled) R.string.edit_waf_rule_confirm_enable else R.string.edit_waf_rule_confirm_disable,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRuleToggle = null
                        onToggleRule(rule, newEnabled)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRuleToggle = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun FirewallRuleCard(
    rule: FirewallRuleItem,
    editModeEnabled: Boolean,
    isUpdating: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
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
                    text = rule.description,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (editModeEnabled) {
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = onToggleEnabled,
                        enabled = !isUpdating,
                    )
                } else {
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
            }
            if (rule.expression.isNotBlank()) {
                Text(
                    text = rule.expression,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun FirewallRuleDetailSheet(rule: FirewallRuleItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = rule.description, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "${rule.phaseLabel} • ${rule.action} • ${stringResource(if (rule.enabled) R.string.status_enabled else R.string.status_disabled)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider()
        DetailField(stringResource(R.string.security_rule_field_id), rule.id)
        if (rule.ref.isNotBlank()) {
            DetailField("Ref", rule.ref)
        }
        if (rule.expression.isNotBlank()) {
            DetailField(stringResource(R.string.security_rule_field_expression), rule.expression)
        }
        if (rule.rateLimitRequests != null && rule.rateLimitPeriodSeconds != null) {
            DetailField(
                stringResource(R.string.security_rule_field_ratelimit),
                "${rule.rateLimitRequests} req / ${rule.rateLimitPeriodSeconds}s" +
                    (rule.rateLimitMitigationTimeoutSeconds?.let { " (timeout: ${it}s)" } ?: ""),
            )
        }
        if (rule.rateLimitCharacteristics.isNotEmpty()) {
            DetailField(
                stringResource(R.string.security_rule_field_characteristics),
                rule.rateLimitCharacteristics.joinToString(", "),
            )
        }
        rule.loggingEnabled?.let { logged ->
            DetailField(
                stringResource(R.string.security_rule_field_logging),
                stringResource(if (logged) R.string.status_enabled else R.string.status_disabled),
            )
        }
        if (!rule.lastUpdated.isNullOrBlank()) {
            DetailField(stringResource(R.string.security_rule_field_updated), rule.lastUpdated)
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun IpAccessRuleDetailSheet(rule: IpAccessRuleItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = "${rule.target}: ${rule.value}", style = MaterialTheme.typography.headlineSmall)
        Text(text = rule.mode, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        HorizontalDivider()
        DetailField(stringResource(R.string.security_rule_field_id), rule.id)
        if (rule.notes.isNotBlank()) {
            DetailField(stringResource(R.string.security_rule_field_notes), rule.notes)
        }
        if (!rule.createdOn.isNullOrBlank()) {
            DetailField(stringResource(R.string.security_rule_field_created), rule.createdOn)
        }
        if (!rule.modifiedOn.isNullOrBlank()) {
            DetailField(stringResource(R.string.security_rule_field_updated), rule.modifiedOn)
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun FirewallSpikeChart(buckets: List<FirewallTimeBucket>) {
    val maxCount = (buckets.maxOfOrNull { it.count } ?: 1L).coerceAtLeast(1L)
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.security_chart_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                buckets.forEach { bucket ->
                    val fraction = (bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0.1f, 1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((56f * fraction).dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FirewallEventCard(
    event: FirewallEvent,
    onClick: () -> Unit,
) {
    val isBlock = event.action.equals("block", ignoreCase = true)
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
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
                StatusPill(
                    text = event.action,
                    containerColor = if (isBlock) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (isBlock) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                )
                val privacyMasked = LocalPrivacyMaskEnabled.current
                Text(
                    text = "${event.clientCountryName} • ${maskDomain(event.zoneName, privacyMasked)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "${event.clientRequestHttpMethodName} ${event.clientRequestPath}".trim(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
            Text(
                text = "IP ${maskIp(event.clientIp, LocalPrivacyMaskEnabled.current)} • ${event.source} • ${event.datetime}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FirewallEventDetailSheet(
    event: FirewallEvent,
    editModeEnabled: Boolean,
    isUpdating: Boolean,
    actionFeedback: String?,
    onBlockIp: () -> Unit,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.security_detail_title)
    var confirmBlockIp by remember { mutableStateOf(false) }
    val hostPrefix = if (event.clientRequestHost.isNotBlank()) event.clientRequestHost else event.zoneName
    val shareSummary = buildString {
        appendLine("Cloudflare Security Event (${event.zoneName})")
        appendLine("Action: ${event.action}")
        appendLine("Ray ID: ${event.rayId}")
        appendLine("Time: ${event.datetime}")
        appendLine("IP: ${event.clientIp} (AS${event.clientAsn} ${event.clientAsnDescription}) [${formatCountryDisplayName(event.clientCountryName)}]")
        appendLine("Request: ${event.clientRequestHttpMethodName} $hostPrefix${event.clientRequestPath}")
        appendLine("Source/Rule: ${event.source} (${event.ruleId.ifBlank { "default" }})")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = shareTitle,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { sharePlainText(context, shareTitle, shareSummary) }) {
                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
            }
        }
        val masked = LocalPrivacyMaskEnabled.current
        Text(
            text = "${maskDomain(event.zoneName, masked)} • ${event.action}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (!actionFeedback.isNullOrBlank()) {
            Text(
                text = actionFeedback,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (editModeEnabled && event.clientIp.isNotBlank()) {
            FilledTonalButton(
                onClick = { confirmBlockIp = true },
                enabled = !isUpdating,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.security_block_ip_cta, event.clientIp))
            }
        }
        HorizontalDivider()
        CopyableDetailField(stringResource(R.string.security_field_ray_id), maskSecretId(event.rayId, masked))
        DetailField(stringResource(R.string.security_field_timestamp), event.datetime)
        val displayIp = maskIp(event.clientIp, masked)
        val asnText = if (event.clientAsnDescription.isNotBlank()) {
            "$displayIp (AS${event.clientAsn} • ${event.clientAsnDescription})"
        } else {
            "$displayIp (AS${event.clientAsn})"
        }
        CopyableDetailField(stringResource(R.string.security_field_ip_asn), asnText)
        DetailField(
            stringResource(R.string.security_field_country),
            formatCountryDisplayName(event.clientCountryName),
        )
        CopyableDetailField(
            stringResource(R.string.security_field_request),
            "${event.clientRequestHttpMethodName} ${maskDomain(hostPrefix, masked)}${event.clientRequestPath}",
        )
        CopyableDetailField(stringResource(R.string.security_field_source_rule), "${event.source} (${event.ruleId.ifBlank { "default" }})")
        CopyableDetailField(stringResource(R.string.security_field_user_agent), event.userAgent.ifBlank { "N/A" })
        Spacer(modifier = Modifier.height(20.dp))
    }

    if (confirmBlockIp) {
        AlertDialog(
            onDismissRequest = { confirmBlockIp = false },
            title = { Text(stringResource(R.string.security_block_ip_title)) },
            text = { Text(stringResource(R.string.security_block_ip_confirm, event.clientIp, event.zoneName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmBlockIp = false
                        onBlockIp()
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBlockIp = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private fun buildIncidentReportText(
    scopeLabel: String,
    windowLabel: String,
    summary: FirewallSummary,
): String = buildString {
    val blocked = summary.actionCounts["block"] ?: 0L
    val challenged = summary.actionCounts.filterKeys { it.contains("challenge", ignoreCase = true) }.values.sum()
    val mitigatedPct = if (summary.totalCount > 0L) ((blocked + challenged) * 100L) / summary.totalCount else 0L
    appendLine("# Cloudflare Security Incident Report")
    appendLine("- Scope: $scopeLabel")
    appendLine("- Window: $windowLabel")
    appendLine("- Total events: ${summary.totalCount}")
    appendLine("- Blocked: $blocked | Challenged: $challenged | Mitigated: $mitigatedPct%")
    summary.highlights?.let { h ->
        appendLine("- WAF Neutralized: ${h.neutralizedCount} (${if (h.isSpikeDetected) "SPIKE DETECTED" else "Normal"})")
    }
    if (summary.topBlockedIps.isNotEmpty()) {
        appendLine()
        appendLine("## Top Source IPs")
        summary.topBlockedIps.take(5).forEach { ip ->
            val sub = if (ip.subtitle.isNotBlank()) " (${ip.subtitle})" else ""
            appendLine("- ${ip.label}$sub: ${ip.count}")
        }
    }
    if (summary.topBlockedAsns.isNotEmpty()) {
        appendLine()
        appendLine("## Top ASNs")
        summary.topBlockedAsns.take(5).forEach { asn ->
            appendLine("- ${asn.label}: ${asn.count}")
        }
    }
    if (summary.topTargetedPaths.isNotEmpty()) {
        appendLine()
        appendLine("## Top Targeted Paths")
        summary.topTargetedPaths.take(5).forEach { path ->
            appendLine("- ${path.label}: ${path.count}")
        }
    }
    appendLine()
    appendLine("Generated by CF Panel")
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}
