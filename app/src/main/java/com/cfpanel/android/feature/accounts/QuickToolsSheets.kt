package com.cfpanel.android.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.CopyableDetailField
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.StatusPill
import com.cfpanel.android.core.designsystem.components.asString
import com.cfpanel.android.core.designsystem.components.formatCompactNumber
import com.cfpanel.android.core.designsystem.components.maskDomain
import com.cfpanel.android.core.designsystem.components.maskEmail
import com.cfpanel.android.core.designsystem.components.maskIp
import com.cfpanel.android.core.designsystem.components.maskResourceName
import com.cfpanel.android.core.security.AlertHistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IncidentSheetContent(
    state: IncidentSnapshotUiState,
    editModeEnabled: Boolean,
    onEnableUnderAttack: (String) -> Unit,
    onPurgeCache: (String) -> Unit,
    onBulkUnderAttack: () -> Unit = {},
    onBulkPurgeCache: () -> Unit = {},
    onBulkBlockIp: (String) -> Unit = {},
) {
    var confirmBulkAction by remember { mutableStateOf<String?>(null) }
    var bulkBlockIpInput by remember { mutableStateOf("") }
    val masked = LocalPrivacyMaskEnabled.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.incident_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
        )

        state.feedback?.let { msg ->
            Text(
                text = msg.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Text(
                text = stringResource(R.string.incident_unhealthy_tunnels, state.unhealthyTunnels.size),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.unhealthyTunnels.isEmpty()) {
                Text(
                    text = stringResource(R.string.incident_all_tunnels_ok),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.unhealthyTunnels.forEach { tunnel ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = maskResourceName("tunnel", tunnel.name, masked),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            StatusPill(
                                text = tunnel.status,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            HorizontalDivider()
            Text(
                text = stringResource(R.string.incident_waf_1h_title, formatCompactNumber(state.blockedLastHour)),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.topAttackingIps1h.isEmpty()) {
                Text(
                    text = stringResource(R.string.security_origins_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.topAttackingIps1h.forEach { ip ->
                    CopyableDetailField(
                        label = "${ip.subtitle} (${ip.count})",
                        value = maskIp(ip.label, masked),
                    )
                }
            }

            if (editModeEnabled && state.pinnedZones.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.incident_quick_defense_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                state.pinnedZones.forEach { zone ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = maskDomain(zone.name, masked),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { onEnableUnderAttack(zone.id) },
                                    enabled = !state.isPerformingAction,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.edit_under_attack_title))
                                }
                                OutlinedButton(
                                    onClick = { onPurgeCache(zone.id) },
                                    enabled = !state.isPerformingAction,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.edit_purge_cache_cta))
                                }
                            }
                        }
                    }
                }
            }
            if (editModeEnabled && state.pinnedZones.size > 1) {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.incident_bulk_title, state.pinnedZones.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { confirmBulkAction = "under_attack" },
                                enabled = !state.isPerformingAction,
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.incident_bulk_under_attack)) }
                            OutlinedButton(
                                onClick = { confirmBulkAction = "purge" },
                                enabled = !state.isPerformingAction,
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.incident_bulk_purge)) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = bulkBlockIpInput,
                                onValueChange = { bulkBlockIpInput = it },
                                placeholder = { Text(stringResource(R.string.incident_bulk_ip_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = { confirmBulkAction = "block_ip" },
                                enabled = !state.isPerformingAction && bulkBlockIpInput.isNotBlank(),
                            ) { Text(stringResource(R.string.security_action_block)) }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    confirmBulkAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmBulkAction = null },
            title = { Text(stringResource(R.string.incident_bulk_title, state.pinnedZones.size)) },
            text = { Text(stringResource(R.string.incident_bulk_confirm, state.pinnedZones.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmBulkAction = null
                        when (action) {
                            "under_attack" -> onBulkUnderAttack()
                            "purge" -> onBulkPurgeCache()
                            "block_ip" -> {
                                val ip = bulkBlockIpInput
                                bulkBlockIpInput = ""
                                onBulkBlockIp(ip)
                            }
                        }
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkAction = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
fun AlertHistorySheetContent(
    entries: List<AlertHistoryEntry>,
    onSelectCategory: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val masked = LocalPrivacyMaskEnabled.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.alert_center_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClearAll) {
                    Text(stringResource(R.string.action_clear))
                }
            }
        }
        if (entries.isEmpty()) {
            Text(
                text = stringResource(R.string.alert_center_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp),
            )
        } else {
            entries.forEach { entry ->
                val displayTitle = if (masked) {
                    stringResource(R.string.alert_history_masked_title, entry.category)
                } else {
                    entry.title
                }
                val displayBody = if (masked) {
                    stringResource(R.string.alert_history_masked_body)
                } else {
                    entry.body
                }
                OutlinedCard(
                    onClick = { onSelectCategory(entry.category) },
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
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = entry.category,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        Text(
                            text = displayBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatter.format(Date(entry.timestampEpochMs)),
                            style = MaterialTheme.typography.labelSmall,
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
fun GlobalSearchSheetContent(
    state: GlobalSearchUiState,
    onQueryChange: (String) -> Unit,
    onSelectResult: (GlobalSearchResultItem) -> Unit,
) {
    val masked = LocalPrivacyMaskEnabled.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.global_search_title),
            style = MaterialTheme.typography.headlineSmall,
        )

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.global_search_placeholder)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.action_clear))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.isLoading && state.allItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (state.matches.isEmpty()) {
            Text(
                text = stringResource(R.string.global_search_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.matches.forEach { item ->
                val (displayTitle, displaySubtitle) = when (item.category) {
                    GlobalSearchCategory.ZONE -> maskDomain(item.title, masked) to item.subtitle
                    GlobalSearchCategory.ATTACK_IP -> maskIp(item.title, masked) to item.subtitle
                    GlobalSearchCategory.TUNNEL -> maskResourceName("tunnel", item.title, masked) to item.subtitle
                    GlobalSearchCategory.ACCESS_APP -> maskResourceName("app", item.title, masked) to maskDomain(item.subtitle, masked)
                    GlobalSearchCategory.USER -> maskResourceName("user", item.title, masked) to maskEmail(item.subtitle, masked)
                    GlobalSearchCategory.DEVICE -> {
                        val maskedSub = if (masked && " • " in item.subtitle) {
                            "${item.subtitle.substringBefore(" • ")} • ${maskEmail(item.subtitle.substringAfter(" • "), true)}"
                        } else {
                            item.subtitle
                        }
                        maskResourceName("device", item.title, masked) to maskedSub
                    }
                }
                OutlinedCard(
                    onClick = { onSelectResult(item) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = displayTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(
                                text = displaySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        StatusPill(
                            text = item.category.name.replace("_", " "),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}
