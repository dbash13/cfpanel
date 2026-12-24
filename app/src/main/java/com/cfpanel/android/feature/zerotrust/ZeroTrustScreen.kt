package com.cfpanel.android.feature.zerotrust

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.cfpanel.android.core.designsystem.components.maskDomain
import com.cfpanel.android.core.designsystem.components.maskEmail
import com.cfpanel.android.core.designsystem.components.maskResourceName
import com.cfpanel.android.core.model.AccessApplication
import com.cfpanel.android.core.model.AccessAuditLog
import com.cfpanel.android.core.model.CloudflareTunnel
import com.cfpanel.android.core.model.GatewayBlockSummary
import com.cfpanel.android.core.model.GatewayRule
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.core.model.TunnelIngressRule
import com.cfpanel.android.core.model.TunnelOriginSettings
import com.cfpanel.android.core.model.ZeroTrustDevice
import com.cfpanel.android.core.model.ZeroTrustUser
import com.cfpanel.android.feature.accounts.AccountFilterStrip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroTrustScreen(
    modifier: Modifier = Modifier,
    viewModel: ZeroTrustViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshOnResumeEffect(onResumeRefresh = viewModel::refresh)
    var showAccountSheet by remember { mutableStateOf(false) }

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
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ZeroTrustSection.entries.forEach { section ->
                    val labelRes = when (section) {
                        ZeroTrustSection.TUNNELS -> R.string.zt_section_tunnels
                        ZeroTrustSection.ACCESS -> R.string.zt_section_access
                        ZeroTrustSection.GATEWAY -> R.string.zt_section_gateway
                        ZeroTrustSection.USERS -> R.string.zt_section_users
                        ZeroTrustSection.DEVICES -> R.string.zt_section_devices
                    }
                    FilterChip(
                        selected = uiState.selectedSection == section,
                        onClick = { viewModel.onSelectSection(section) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            if (uiState.accounts.size > 1) {
                IconButton(onClick = { showAccountSheet = true }) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.filters_account))
                }
            }
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
            }
        }

        if (uiState.overview?.isFromCache == true) {
            CachedSnapshotBadge()
        }

        uiState.errorMessage?.let { error ->
            ErrorBanner(
                message = error.asString(),
                onRetry = viewModel::refresh,
            )
        }

        if (uiState.isLoading && uiState.overview == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val overview = uiState.overview
        if (overview == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.zt_select_account),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }

        if (overview.allPermissionsMissing) {
            PermissionMissingCard(
                title = stringResource(R.string.zt_all_missing_title),
                description = stringResource(R.string.zt_all_missing_body),
            )
            return
        }

        PullToRefreshBox(
            isRefreshing = uiState.isLoading,
            onRefresh = viewModel::refresh,
            modifier = Modifier.weight(1f),
        ) {
            when (uiState.selectedSection) {
                ZeroTrustSection.TUNNELS -> TunnelsSection(
                    tunnels = overview.tunnels,
                    permissionMissing = overview.tunnelsPermissionMissing,
                    onSelectTunnel = viewModel::openTunnelInspection,
                )
                ZeroTrustSection.ACCESS -> AccessSection(
                    apps = overview.accessApps,
                    logs = overview.accessLogs,
                    permissionMissing = overview.accessPermissionMissing,
                    allowedFilter = uiState.accessFilterAllowed,
                    onSelectAllowedFilter = viewModel::onSelectAccessFilter,
                    onSelectApp = viewModel::openAppInspection,
                )
                ZeroTrustSection.GATEWAY -> GatewaySection(
                    summary = overview.gatewaySummary,
                    rules = overview.gatewayRules,
                    permissionMissing = overview.gatewayPermissionMissing,
                    timeRange = uiState.timeRange,
                    actionFilter = uiState.gatewayActionFilter,
                    onSelectTimeRange = viewModel::onSelectTimeRange,
                    onSelectActionFilter = viewModel::onSelectGatewayActionFilter,
                    onSelectRule = viewModel::openGatewayRuleDetail,
                )
                ZeroTrustSection.USERS -> UsersSection(
                    users = overview.users,
                    permissionMissing = overview.usersPermissionMissing,
                    onSelectUser = viewModel::openUserDetail,
                )
                ZeroTrustSection.DEVICES -> DevicesSection(
                    devices = overview.devices,
                    permissionMissing = overview.devicesPermissionMissing,
                    onSelectDevice = viewModel::openDeviceDetail,
                )
            }
        }
    }

    if (showAccountSheet) {
        ModalBottomSheet(onDismissRequest = { showAccountSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.filters_account),
                    style = MaterialTheme.typography.titleLarge,
                )
                AccountFilterStrip(
                    accounts = uiState.accounts,
                    selectedAccountId = uiState.selectedAccountId,
                    includeAllOption = false,
                    onSelectAccount = {
                        viewModel.onSelectAccount(it)
                        showAccountSheet = false
                    },
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    uiState.selectedTunnelInspection?.let { inspection ->
        ModalBottomSheet(onDismissRequest = viewModel::closeTunnelInspection) {
            TunnelConfigurationSheet(inspection = inspection)
        }
    }

    uiState.selectedAppInspection?.let { inspection ->
        ModalBottomSheet(onDismissRequest = viewModel::closeAppInspection) {
            AccessAppConfigurationSheet(inspection = inspection)
        }
    }

    uiState.selectedGatewayRule?.let { rule ->
        ModalBottomSheet(onDismissRequest = viewModel::closeGatewayRuleDetail) {
            GatewayRuleDetailSheet(rule = rule)
        }
    }

    uiState.selectedUser?.let { user ->
        val linkedDevices = uiState.overview?.devices.orEmpty().filter {
            it.userEmail.equals(user.email, ignoreCase = true) ||
                (it.userId.isNotBlank() && it.userId == user.id)
        }
        ModalBottomSheet(onDismissRequest = viewModel::closeUserDetail) {
            ZeroTrustUserDetailSheet(user = user, linkedDevices = linkedDevices)
        }
    }

    uiState.selectedDevice?.let { device ->
        ModalBottomSheet(onDismissRequest = viewModel::closeDeviceDetail) {
            ZeroTrustDeviceDetailSheet(device = device)
        }
    }
}

@Composable
private fun TunnelsSection(
    tunnels: List<CloudflareTunnel>,
    permissionMissing: Boolean,
    onSelectTunnel: (CloudflareTunnel) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zt_tunnels_missing_title),
            description = stringResource(R.string.zt_tunnels_missing_body),
        )
        return
    }

    if (tunnels.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.zt_tunnels_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(tunnels, key = { it.id }) { tunnel ->
            val isHealthy = tunnel.status.equals("healthy", ignoreCase = true)
            val isDegraded = tunnel.status.equals("degraded", ignoreCase = true)
            OutlinedCard(
                onClick = { onSelectTunnel(tunnel) },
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
                            text = maskResourceName("tunnel", tunnel.name, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        StatusPill(
                            text = tunnel.status,
                            containerColor = when {
                                isHealthy -> MaterialTheme.colorScheme.primaryContainer
                                isDegraded -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.errorContainer
                            },
                            contentColor = when {
                                isHealthy -> MaterialTheme.colorScheme.onPrimaryContainer
                                isDegraded -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onErrorContainer
                            },
                        )
                    }
                    Text(
                        text = stringResource(R.string.zt_tunnels_connectors, tunnel.activeConnections),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (tunnel.clientVersions.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.zt_tunnels_version,
                                tunnel.clientVersions.joinToString(", "),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.zt_tap_to_inspect_config),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TunnelConfigurationSheet(inspection: TunnelInspectionState) {
    val tunnel = inspection.tunnel
    var selectedRoute by remember(tunnel.id) { mutableStateOf<TunnelIngressRule?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = maskResourceName("tunnel", tunnel.name, LocalPrivacyMaskEnabled.current),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "${tunnel.status} • ${stringResource(if (tunnel.remoteConfig) R.string.zt_tunnel_remote_managed else R.string.zt_tunnel_local_managed)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (tunnel.connectors.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = stringResource(R.string.zt_tunnel_connectors_title, tunnel.connectors.size),
                style = MaterialTheme.typography.titleMedium,
            )
            tunnel.connectors.forEach { conn ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "${conn.coloName.ifBlank { "--" }} • ${conn.clientVersion}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (conn.originIp.isNotBlank()) {
                            Text(
                                text = conn.originIp,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text(
            text = stringResource(R.string.zt_tunnel_ingress_title),
            style = MaterialTheme.typography.titleMedium,
        )

        if (inspection.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (inspection.error != null) {
            ErrorBanner(message = inspection.error.asString())
        } else {
            val config = inspection.configuration
            if (config == null || config.ingressRules.isEmpty()) {
                Text(
                    text = stringResource(R.string.zt_tunnel_no_remote_ingress),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.zt_tunnel_config_meta,
                        config.version,
                        stringResource(if (config.warpRoutingEnabled) R.string.status_enabled else R.string.status_disabled),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                config.defaultOriginSettings?.toDisplayPairs()?.takeIf { it.isNotEmpty() }?.let { defaults ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.zt_tunnel_default_origin_settings),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            defaults.forEach { (k, v) ->
                                Text(
                                    text = "$k: $v",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                config.ingressRules.forEach { rule ->
                    val settingsPairs = rule.originSettings?.toDisplayPairs().orEmpty()
                    OutlinedCard(
                        onClick = { selectedRoute = rule },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val routeLabel = if (!rule.hostname.isNullOrBlank()) {
                                rule.hostname + (rule.path?.takeIf { it.isNotBlank() } ?: "")
                            } else {
                                stringResource(R.string.zt_tunnel_catch_all)
                            }
                            Text(text = routeLabel, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "→ ${rule.service}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = if (settingsPairs.isNotEmpty()) {
                                    stringResource(R.string.zt_tunnel_route_props_count, settingsPairs.size)
                                } else {
                                    stringResource(R.string.zt_tunnel_route_tap_props)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Always show Private Network CIDR routes even if ingressRules is empty!
            val privateRoutes = config?.privateRoutes.orEmpty()
            HorizontalDivider()
            Text(
                text = stringResource(R.string.zt_tunnel_private_routes_title, privateRoutes.size),
                style = MaterialTheme.typography.titleMedium,
            )
            if (privateRoutes.isEmpty()) {
                Text(
                    text = stringResource(R.string.zt_tunnel_private_routes_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                privateRoutes.forEach { pr ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            CopyableDetailField(
                                label = pr.comment.ifBlank { "CIDR" },
                                value = pr.network,
                            )
                            if (pr.virtualNetworkId.isNotBlank()) {
                                Text(
                                    text = "VNet: ${pr.virtualNetworkId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }

    selectedRoute?.let { route ->
        ModalBottomSheet(onDismissRequest = { selectedRoute = null }) {
            PublishedRoutePropertiesSheet(
                route = route,
                tunnelDefaults = inspection.configuration?.defaultOriginSettings,
            )
        }
    }
}

@Composable
private fun PublishedRoutePropertiesSheet(
    route: TunnelIngressRule,
    tunnelDefaults: TunnelOriginSettings?,
) {
    val routeTitle = if (!route.hostname.isNullOrBlank()) {
        route.hostname + (route.path?.takeIf { it.isNotBlank() } ?: "")
    } else {
        stringResource(R.string.zt_tunnel_catch_all)
    }
    val customProps = route.originSettings?.toDisplayPairs().orEmpty()
    val defaultProps = tunnelDefaults?.toDisplayPairs().orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = routeTitle, style = MaterialTheme.typography.headlineSmall)
        HorizontalDivider()
        if (!route.hostname.isNullOrBlank()) {
            CopyableDetailField("Hostname", route.hostname)
        }
        if (!route.path.isNullOrBlank()) {
            CopyableDetailField("Path", route.path)
        }
        CopyableDetailField("Service", route.service)

        HorizontalDivider()
        Text(
            text = stringResource(R.string.zt_tunnel_route_settings),
            style = MaterialTheme.typography.titleMedium,
        )
        if (customProps.isNotEmpty()) {
            customProps.forEach { (k, v) ->
                CopyableDetailField(label = k, value = v)
            }
        } else {
            Text(
                text = stringResource(R.string.zt_tunnel_route_no_custom_props),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (defaultProps.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = stringResource(R.string.zt_tunnel_default_origin_settings),
                style = MaterialTheme.typography.titleSmall,
            )
            defaultProps.forEach { (k, v) ->
                ZtDetailField(label = k, value = v)
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun AccessSection(
    apps: List<AccessApplication>,
    logs: List<AccessAuditLog>,
    permissionMissing: Boolean,
    allowedFilter: Boolean?,
    onSelectAllowedFilter: (Boolean?) -> Unit,
    onSelectApp: (AccessApplication) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zt_access_missing_title),
            description = stringResource(R.string.zt_access_missing_body),
        )
        return
    }

    val filteredLogs = logs.filter { allowedFilter == null || it.allowed == allowedFilter }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.zt_access_apps_title, apps.size),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (apps.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.zt_access_apps_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(apps, key = { it.id }) { app ->
                OutlinedCard(
                    onClick = { onSelectApp(app) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = maskResourceName("app", app.name, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = maskDomain(app.domain, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = app.type + (app.sessionDuration?.let { " • $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.zt_tap_to_inspect_policies),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.zt_access_logs_title, filteredLogs.size),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = allowedFilter == null,
                    onClick = { onSelectAllowedFilter(null) },
                    label = { Text(stringResource(R.string.filter_all)) },
                )
                FilterChip(
                    selected = allowedFilter == true,
                    onClick = { onSelectAllowedFilter(true) },
                    label = { Text(stringResource(R.string.zt_access_filter_allowed)) },
                )
                FilterChip(
                    selected = allowedFilter == false,
                    onClick = { onSelectAllowedFilter(false) },
                    label = { Text(stringResource(R.string.zt_access_filter_blocked)) },
                )
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.zt_access_logs_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(filteredLogs, key = { it.id }) { log ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                text = stringResource(
                                    if (log.allowed) R.string.zt_access_filter_allowed else R.string.zt_access_filter_blocked,
                                ),
                                containerColor = if (log.allowed) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                contentColor = if (log.allowed) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                            Text(
                                text = log.country.ifBlank { "--" },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Text(
                            text = log.userEmail.ifBlank { log.ipAddress },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "${log.action} • ${log.ipAddress} • ${log.createdAt}",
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
private fun AccessAppConfigurationSheet(inspection: AccessAppInspectionState) {
    val app = inspection.app
    val context = LocalContext.current
    val launchUrl = remember(app.domain) {
        val raw = app.domain.trim()
        when {
            raw.isBlank() -> null
            raw.startsWith("https://", ignoreCase = true) -> raw
            raw.startsWith("http://", ignoreCase = true) -> null
            !raw.contains("*") && raw.contains(".") -> "https://$raw"
            else -> null
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = maskResourceName("app", app.name, LocalPrivacyMaskEnabled.current),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = maskDomain(app.domain, LocalPrivacyMaskEnabled.current),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (launchUrl != null && (app.appLauncherVisible || app.type.equals("app_launcher", ignoreCase = true))) {
            FilledTonalButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(launchUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(
                        if (app.type.equals("app_launcher", ignoreCase = true)) {
                            R.string.zt_open_app_launcher_cta
                        } else {
                            R.string.zt_open_access_app_cta
                        },
                    ),
                )
            }
        }
        Text(
            text = "${app.type}" + (app.sessionDuration?.let { " • $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (app.selfHostedDomains.isNotEmpty()) {
            Text(
                text = stringResource(R.string.zt_app_domains, app.selfHostedDomains.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            text = stringResource(
                R.string.zt_app_flags,
                stringResource(if (app.appLauncherVisible) R.string.status_enabled else R.string.status_disabled),
                stringResource(if (app.autoRedirectToIdentity) R.string.status_enabled else R.string.status_disabled),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!app.aud.isNullOrBlank()) {
            Text(
                text = "AUD: ${app.aud}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HorizontalDivider()
        Text(
            text = stringResource(R.string.zt_app_policies_title, inspection.policies.size),
            style = MaterialTheme.typography.titleMedium,
        )

        if (inspection.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (inspection.error != null) {
            ErrorBanner(message = inspection.error.asString())
        } else if (inspection.policies.isEmpty()) {
            Text(
                text = stringResource(R.string.zt_app_policies_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            inspection.policies.forEach { policy ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "#${policy.precedence} ${policy.name}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = policy.decision,
                                containerColor = if (policy.decision.equals("allow", ignoreCase = true)) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                contentColor = if (policy.decision.equals("allow", ignoreCase = true)) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                        }
                        if (policy.includeSummary.isNotEmpty()) {
                            Text(
                                text = "Include: ${policy.includeSummary.joinToString("; ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (policy.requireSummary.isNotEmpty()) {
                            Text(
                                text = "Require: ${policy.requireSummary.joinToString("; ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (policy.excludeSummary.isNotEmpty()) {
                            Text(
                                text = "Exclude: ${policy.excludeSummary.joinToString("; ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun GatewaySection(
    summary: GatewayBlockSummary?,
    rules: List<GatewayRule>,
    permissionMissing: Boolean,
    timeRange: TimeRangeWindow,
    actionFilter: String,
    onSelectTimeRange: (TimeRangeWindow) -> Unit,
    onSelectActionFilter: (String) -> Unit,
    onSelectRule: (GatewayRule) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zt_gateway_missing_title),
            description = stringResource(R.string.zt_gateway_missing_body),
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimeRangeWindow.entries.forEach { range ->
                    FilterChip(
                        selected = timeRange == range,
                        onClick = { onSelectTimeRange(range) },
                        label = { Text(range.label) },
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "all" to R.string.zt_gateway_filter_all,
                    "block" to R.string.zt_gateway_filter_block,
                    "allow" to R.string.zt_gateway_filter_allow,
                ).forEach { (key, labelRes) ->
                    FilterChip(
                        selected = actionFilter == key,
                        onClick = { onSelectActionFilter(key) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
        }

        if (summary == null) {
            item {
                Text(
                    text = stringResource(R.string.zt_gateway_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricStatCard(
                        label = stringResource(R.string.zt_gateway_dns_blocked),
                        value = formatCompactNumber(summary.dnsBlockedCount),
                        subtitle = stringResource(
                            R.string.zt_gateway_allowed_sub,
                            formatCompactNumber(summary.dnsAllowedCount),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    MetricStatCard(
                        label = stringResource(R.string.zt_gateway_http_blocked),
                        value = formatCompactNumber(summary.httpBlockedCount),
                        subtitle = stringResource(
                            R.string.zt_gateway_allowed_sub,
                            formatCompactNumber(summary.httpAllowedCount),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val dnsRows = summary.dnsActionBreakdown.entries.filter {
                actionFilter == "all" ||
                    (actionFilter == "block" && it.key.contains("block", ignoreCase = true)) ||
                    (actionFilter == "allow" && !it.key.contains("block", ignoreCase = true))
            }
            if (dnsRows.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.zt_gateway_dns_decisions),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(dnsRows, key = { "dns_${it.key}" }) { (decision, count) ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = decision, style = MaterialTheme.typography.bodyMedium)
                            Text(text = formatCompactNumber(count), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            val httpRows = summary.httpActionBreakdown.entries.filter {
                actionFilter == "all" ||
                    (actionFilter == "block" && it.key.contains("block", ignoreCase = true)) ||
                    (actionFilter == "allow" && !it.key.contains("block", ignoreCase = true))
            }
            if (httpRows.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.zt_gateway_http_actions),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(httpRows, key = { "http_${it.key}" }) { (action, count) ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = action, style = MaterialTheme.typography.bodyMedium)
                            Text(text = formatCompactNumber(count), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.zt_gateway_rules_title, rules.size),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (rules.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.zt_gateway_rules_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(rules, key = { "gwr_${it.id}" }) { rule ->
                OutlinedCard(
                    onClick = { onSelectRule(rule) },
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
                            Text(
                                text = rule.name,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = if (rule.enabled) rule.action else stringResource(R.string.status_disabled),
                                containerColor = if (rule.enabled) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (rule.enabled) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (rule.filters.isNotEmpty()) {
                            Text(
                                text = rule.filters.joinToString(", "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (rule.description.isNotBlank()) {
                            Text(
                                text = rule.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (rule.trafficExpression.isNotBlank()) {
                            Text(
                                text = rule.trafficExpression,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsersSection(
    users: List<ZeroTrustUser>,
    permissionMissing: Boolean,
    onSelectUser: (ZeroTrustUser) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zt_users_missing_title),
            description = stringResource(R.string.zt_users_missing_body),
        )
        return
    }

    if (users.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.zt_users_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(users, key = { it.id }) { user ->
            OutlinedCard(
                onClick = { onSelectUser(user) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val masked = LocalPrivacyMaskEnabled.current
                    Text(text = maskResourceName("user", user.name, masked), style = MaterialTheme.typography.titleMedium)
                    if (user.email.isNotBlank() && user.email != user.name) {
                        Text(
                            text = maskEmail(user.email, masked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (user.accessSeat) {
                            StatusPill(
                                text = "Access",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        if (user.gatewaySeat) {
                            StatusPill(
                                text = "Gateway",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        StatusPill(
                            text = stringResource(R.string.zt_user_devices_count, user.activeDeviceCount),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DevicesSection(
    devices: List<ZeroTrustDevice>,
    permissionMissing: Boolean,
    onSelectDevice: (ZeroTrustDevice) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.zt_devices_missing_title),
            description = stringResource(R.string.zt_devices_missing_body),
        )
        return
    }

    if (devices.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.zt_devices_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(devices, key = { it.id }) { device ->
            val isRevoked = !device.revokedAt.isNullOrBlank()
            OutlinedCard(
                onClick = { onSelectDevice(device) },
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
                            text = maskResourceName("device", device.name, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = stringResource(if (isRevoked) R.string.zt_device_revoked else R.string.zt_device_active),
                            containerColor = if (isRevoked) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (isRevoked) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                    Text(
                        text = listOf(device.deviceType, device.osVersion, device.warpVersion)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (device.userEmail.isNotBlank()) {
                        Text(
                            text = device.userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GatewayRuleDetailSheet(rule: GatewayRule) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = rule.name, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "#${rule.precedence} • ${rule.action} • ${stringResource(if (rule.enabled) R.string.status_enabled else R.string.status_disabled)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider()
        ZtDetailField(stringResource(R.string.security_rule_field_id), rule.id)
        if (rule.filters.isNotEmpty()) {
            ZtDetailField(stringResource(R.string.zt_gateway_field_filters), rule.filters.joinToString(", "))
        }
        if (rule.description.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_gateway_field_description), rule.description)
        }
        if (rule.trafficExpression.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_gateway_field_traffic), rule.trafficExpression)
        }
        if (rule.identityExpression.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_gateway_field_identity), rule.identityExpression)
        }
        if (rule.devicePostureExpression.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_gateway_field_posture), rule.devicePostureExpression)
        }
        if (!rule.createdAt.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.security_rule_field_created), rule.createdAt)
        }
        if (!rule.updatedAt.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.security_rule_field_updated), rule.updatedAt)
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ZeroTrustUserDetailSheet(
    user: ZeroTrustUser,
    linkedDevices: List<ZeroTrustDevice>,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = user.name, style = MaterialTheme.typography.headlineSmall)
        if (user.email.isNotBlank()) {
            Text(text = user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider()
        ZtDetailField(
            stringResource(R.string.zt_user_field_seats),
            "Access: ${stringResource(if (user.accessSeat) R.string.status_enabled else R.string.status_disabled)} • Gateway: ${stringResource(if (user.gatewaySeat) R.string.status_enabled else R.string.status_disabled)}",
        )
        ZtDetailField(stringResource(R.string.zt_user_field_device_count), user.activeDeviceCount.toString())
        if (!user.lastSuccessfulLogin.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.zt_user_field_last_login), user.lastSuccessfulLogin)
        }
        if (user.uid.isNotBlank()) {
            ZtDetailField("UID", user.uid)
        }
        if (!user.createdAt.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.security_rule_field_created), user.createdAt)
        }

        if (linkedDevices.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = stringResource(R.string.zt_user_linked_devices, linkedDevices.size),
                style = MaterialTheme.typography.titleMedium,
            )
            linkedDevices.forEach { dev ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(text = dev.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = listOf(dev.deviceType, dev.osVersion, dev.virtualIp)
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ZeroTrustDeviceDetailSheet(device: ZeroTrustDevice) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = device.name, style = MaterialTheme.typography.headlineSmall)
        val isRevoked = !device.revokedAt.isNullOrBlank()
        Text(
            text = stringResource(if (isRevoked) R.string.zt_device_revoked else R.string.zt_device_active),
            style = MaterialTheme.typography.titleMedium,
            color = if (isRevoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider()
        if (device.userEmail.isNotBlank() || device.userName.isNotBlank()) {
            ZtDetailField(
                stringResource(R.string.zt_device_field_owner),
                listOf(device.userName, device.userEmail).filter { it.isNotBlank() }.joinToString(" • "),
            )
        }
        if (device.deviceType.isNotBlank() || device.osVersion.isNotBlank()) {
            ZtDetailField(
                stringResource(R.string.zt_device_field_os),
                listOf(device.deviceType, device.osVersion).filter { it.isNotBlank() }.joinToString(" • "),
            )
        }
        if (device.warpVersion.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_device_field_warp), device.warpVersion)
        }
        if (device.virtualIp.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_device_field_ip), device.virtualIp)
        }
        if (device.macAddress.isNotBlank()) {
            ZtDetailField("MAC", device.macAddress)
        }
        if (device.serialNumber.isNotBlank()) {
            ZtDetailField(stringResource(R.string.zt_device_field_serial), device.serialNumber)
        }
        if (!device.lastSeen.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.zt_device_field_last_seen), device.lastSeen)
        }
        if (!device.revokedAt.isNullOrBlank()) {
            ZtDetailField(stringResource(R.string.zt_device_field_revoked_at), device.revokedAt)
        }
        ZtDetailField(stringResource(R.string.security_rule_field_id), device.id)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ZtDetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}
