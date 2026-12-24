package com.cfpanel.android.feature.accounts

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.CachedSnapshotBadge
import com.cfpanel.android.core.designsystem.components.CopyableDetailField
import com.cfpanel.android.core.designsystem.components.ErrorBanner
import com.cfpanel.android.core.designsystem.components.FreshnessLabel
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.PermissionMissingCard
import com.cfpanel.android.core.designsystem.components.RefreshOnResumeEffect
import com.cfpanel.android.core.designsystem.components.StatusPill
import com.cfpanel.android.core.designsystem.components.asString
import com.cfpanel.android.core.designsystem.components.maskAccountName
import com.cfpanel.android.core.designsystem.components.maskEmail
import com.cfpanel.android.core.designsystem.components.maskIp
import com.cfpanel.android.core.designsystem.components.maskDomain
import com.cfpanel.android.core.designsystem.components.maskResourceName
import com.cfpanel.android.core.model.AccountAuditLogItem
import com.cfpanel.android.core.model.KvNamespaceItem
import com.cfpanel.android.core.model.PagesProjectItem
import com.cfpanel.android.core.model.R2BucketItem
import com.cfpanel.android.core.model.WorkerScriptItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountInsightsScreen(
    canEditWorkers: Boolean = false,
    modifier: Modifier = Modifier,
    viewModel: AccountInsightsViewModel = hiltViewModel(),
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
                AccountInsightsTab.entries.forEach { tab ->
                    val labelRes = when (tab) {
                        AccountInsightsTab.AUDIT_LOGS -> R.string.account_tab_audit_logs
                        AccountInsightsTab.PAGES -> R.string.account_tab_pages
                        AccountInsightsTab.WORKERS -> R.string.account_tab_workers
                        AccountInsightsTab.R2 -> R.string.account_tab_r2
                        AccountInsightsTab.KV -> R.string.account_tab_kv
                    }
                    FilterChip(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.onSelectTab(tab) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
            }
        }

        if (uiState.accounts.isNotEmpty()) {
            AccountFilterStrip(
                accounts = uiState.accounts,
                selectedAccountId = uiState.selectedAccountId,
                includeAllOption = uiState.accounts.size > 1,
                onSelectAccount = viewModel::onSelectAccount,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        uiState.overview?.let { ov ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ov.isFromCache) CachedSnapshotBadge()
                FreshnessLabel(fetchedAtEpochMs = ov.fetchedAtEpochMs)
            }
        }

        uiState.errorMessage?.let { error ->
            ErrorBanner(message = error.asString(), onRetry = viewModel::refresh)
        }

        if (uiState.isLoading && uiState.overview == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val overview = uiState.overview ?: return
        val privacyMasked = LocalPrivacyMaskEnabled.current
        val accountNamesById = remember(uiState.accounts) { uiState.accounts.associate { it.id to it.name } }
        val showAccountBadge = uiState.selectedAccountId == null && uiState.accounts.size > 1
        val accountLabelFor: (String) -> String? = { accId ->
            if (showAccountBadge) {
                accountNamesById[accId]?.takeIf { it.isNotBlank() }?.let { maskAccountName(it, privacyMasked) }
            } else {
                null
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isLoading,
            onRefresh = viewModel::refresh,
            modifier = Modifier.weight(1f),
        ) {
            when (uiState.selectedTab) {
                AccountInsightsTab.AUDIT_LOGS -> AuditLogsTab(
                    logs = overview.auditLogs,
                    permissionMissing = overview.auditLogsPermissionMissing,
                    accountLabelFor = accountLabelFor,
                    onSelectLog = viewModel::openAuditLogDetail,
                )
                AccountInsightsTab.PAGES -> PagesTab(
                    projects = overview.pagesProjects,
                    permissionMissing = overview.pagesPermissionMissing,
                    accountLabelFor = accountLabelFor,
                    onSelectProject = viewModel::openPagesInspection,
                )
                AccountInsightsTab.WORKERS -> WorkersTab(
                    workers = overview.workers,
                    permissionMissing = overview.workersPermissionMissing,
                    accountLabelFor = accountLabelFor,
                    onSelectWorker = viewModel::openWorkerInspection,
                )
                AccountInsightsTab.R2 -> R2Tab(
                    buckets = overview.r2Buckets,
                    permissionMissing = overview.r2PermissionMissing,
                    accountLabelFor = accountLabelFor,
                )
                AccountInsightsTab.KV -> KvTab(
                    namespaces = overview.kvNamespaces,
                    permissionMissing = overview.kvPermissionMissing,
                    accountLabelFor = accountLabelFor,
                    onSelectNamespace = viewModel::openKvInspection,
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
                Text(text = stringResource(R.string.filters_account), style = MaterialTheme.typography.titleLarge)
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

    uiState.selectedAuditLog?.let { log ->
        ModalBottomSheet(onDismissRequest = viewModel::closeAuditLogDetail) {
            AuditLogDetailSheet(log = log)
        }
    }

    uiState.selectedWorkerInspection?.let { inspection ->
        ModalBottomSheet(onDismissRequest = viewModel::closeWorkerInspection) {
            WorkerPropertiesSheet(
                inspection = inspection,
                canEditWorkers = canEditWorkers,
                onToggleLogpush = { viewModel.updateWorkerSetting(logpush = it) },
                onToggleObservability = { viewModel.updateWorkerSetting(observabilityEnabled = it) },
            )
        }
    }

    uiState.selectedPagesInspection?.let { inspection ->
        ModalBottomSheet(onDismissRequest = viewModel::closePagesInspection) {
            PagesDeploymentsSheet(
                inspection = inspection,
                canRetry = canEditWorkers,
                onRetryDeployment = viewModel::retryPagesDeployment,
            )
        }
    }

    uiState.selectedKvInspection?.let { inspection ->
        ModalBottomSheet(onDismissRequest = viewModel::closeKvInspection) {
            KvKeysExplorerSheet(
                inspection = inspection,
                onSelectKey = viewModel::inspectKvKeyValue,
            )
        }
    }
}

@Composable
private fun AuditLogsTab(
    logs: List<AccountAuditLogItem>,
    permissionMissing: Boolean,
    accountLabelFor: (String) -> String?,
    onSelectLog: (AccountAuditLogItem) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.account_audit_missing_title),
            description = stringResource(R.string.account_audit_missing_body),
        )
        return
    }
    if (logs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_audit_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    var criticalOnly by remember { mutableStateOf(false) }
    val privacyMasked = LocalPrivacyMaskEnabled.current
    val criticalCount = remember(logs) { logs.count { it.isCriticalAuditEvent() } }
    val visibleLogs = remember(logs, criticalOnly) {
        if (criticalOnly) logs.filter { it.isCriticalAuditEvent() } else logs
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !criticalOnly,
                    onClick = { criticalOnly = false },
                    label = { Text("${stringResource(R.string.filter_all)} (${logs.size})") },
                )
                FilterChip(
                    selected = criticalOnly,
                    onClick = { criticalOnly = true },
                    label = { Text(stringResource(R.string.account_audit_critical_only, criticalCount)) },
                )
            }
        }
        items(visibleLogs, key = { it.id }) { log ->
            val isCritical = log.isCriticalAuditEvent()
            OutlinedCard(
                onClick = { onSelectLog(log) },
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
                        Text(text = log.actionType, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = log.resourceType.ifBlank { log.sourceInterface },
                            containerColor = if (isCritical) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (isCritical) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                    val actorLabel = when {
                        log.actorEmail.isNotBlank() -> maskEmail(log.actorEmail, privacyMasked)
                        log.actorIp.isNotBlank() -> maskIp(log.actorIp, privacyMasked)
                        else -> log.actorType
                    }
                    Text(
                        text = actorLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    val tsMeta = listOfNotNull(
                        accountLabelFor(log.accountId),
                        log.timestamp.takeIf { it.isNotBlank() },
                    ).joinToString(" • ")
                    Text(
                        text = tsMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun AccountAuditLogItem.isCriticalAuditEvent(): Boolean {
    val haystack = "${actionType.lowercase()} ${resourceType.lowercase()}"
    return CRITICAL_AUDIT_KEYWORDS.any { haystack.contains(it) }
}

private val CRITICAL_AUDIT_KEYWORDS = listOf(
    "delete",
    "remove",
    "purge",
    "revoke",
    "disable",
    "firewall",
    "ruleset",
    "dns",
    "tunnel",
    "access",
    "token",
    "security",
)

@Composable
private fun AuditLogDetailSheet(log: AccountAuditLogItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = log.actionType, style = MaterialTheme.typography.headlineSmall)
        Text(text = log.timestamp, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        CopyableDetailField(stringResource(R.string.zt_device_field_owner), log.actorEmail.ifBlank { log.actorType })
        if (log.actorIp.isNotBlank()) {
            CopyableDetailField("IP", log.actorIp)
        }
        CopyableDetailField(stringResource(R.string.account_audit_resource), "${log.resourceType} (${log.resourceId})")
        if (log.sourceInterface.isNotBlank()) {
            CopyableDetailField(stringResource(R.string.account_audit_interface), log.sourceInterface)
        }
        CopyableDetailField(stringResource(R.string.security_rule_field_id), log.id)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun PagesTab(
    projects: List<PagesProjectItem>,
    permissionMissing: Boolean,
    accountLabelFor: (String) -> String?,
    onSelectProject: (PagesProjectItem) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.account_pages_missing_title),
            description = stringResource(R.string.account_pages_missing_body),
        )
        return
    }
    if (projects.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_pages_empty),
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
        items(projects, key = { it.id }) { project ->
            val isSuccess = project.latestDeploymentStatus.equals("success", ignoreCase = true)
            OutlinedCard(
                onClick = { onSelectProject(project) },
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
                        val masked = LocalPrivacyMaskEnabled.current
                        Text(text = maskResourceName("pages", project.name, masked), style = MaterialTheme.typography.titleMedium)
                        StatusPill(
                            text = project.latestDeploymentStatus,
                            containerColor = if (isSuccess) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            contentColor = if (isSuccess) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            },
                        )
                    }
                    val maskedDomains = if (LocalPrivacyMaskEnabled.current) {
                        listOf(maskDomain(project.subdomain, true))
                    } else {
                        project.domains.ifEmpty { listOf(project.subdomain) }
                    }
                    Text(
                        text = maskedDomains.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    val pagesMeta = listOfNotNull(
                        accountLabelFor(project.accountId),
                        project.productionBranch.takeIf { it.isNotBlank() },
                        "${project.latestDeploymentEnv} ${project.latestDeploymentCreatedOn.orEmpty()}".trim().takeIf { it.isNotBlank() },
                    ).joinToString(" • ")
                    Text(
                        text = pagesMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.account_pages_tap_deployments),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PagesDeploymentsSheet(
    inspection: PagesInspectionState,
    canRetry: Boolean,
    onRetryDeployment: (String) -> Unit,
) {
    val project = inspection.project
    var pendingRetryId by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = project.name, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = project.domains.ifEmpty { listOf(project.subdomain) }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider()
        Text(
            text = stringResource(R.string.account_pages_deployments_title, inspection.deployments.size),
            style = MaterialTheme.typography.titleMedium,
        )
        inspection.feedback?.let { fb ->
            Text(
                text = fb.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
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
        } else if (inspection.deployments.isEmpty()) {
            Text(
                text = stringResource(R.string.account_pages_deployments_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            inspection.deployments.forEach { dep ->
                val ok = dep.status.equals("success", ignoreCase = true)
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
                                text = "${dep.environment} • ${dep.branch.ifBlank { project.productionBranch }}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = dep.status,
                                containerColor = if (ok) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                contentColor = if (ok) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                        }
                        if (dep.commitMessage.isNotBlank()) {
                            Text(
                                text = dep.commitMessage,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                            )
                        }
                        if (dep.url.isNotBlank()) {
                            Text(
                                text = dep.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        dep.createdOn?.takeIf { it.isNotBlank() }?.let { ts ->
                            Text(
                                text = ts,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (canRetry) {
                            TextButton(
                                onClick = { pendingRetryId = dep.id },
                                enabled = !inspection.isRetrying,
                            ) {
                                Text(stringResource(R.string.account_pages_retry_cta))
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }

    pendingRetryId?.let { depId ->
        AlertDialog(
            onDismissRequest = { pendingRetryId = null },
            title = { Text(stringResource(R.string.account_pages_retry_cta)) },
            text = { Text(stringResource(R.string.account_pages_retry_confirm, project.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRetryId = null
                        onRetryDeployment(depId)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRetryId = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun WorkersTab(
    workers: List<WorkerScriptItem>,
    permissionMissing: Boolean,
    accountLabelFor: (String) -> String?,
    onSelectWorker: (WorkerScriptItem) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.account_workers_missing_title),
            description = stringResource(R.string.account_workers_missing_body),
        )
        return
    }
    if (workers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_workers_empty),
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
        items(workers, key = { it.id }) { worker ->
            OutlinedCard(
                onClick = { onSelectWorker(worker) },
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
                            text = maskResourceName("worker", worker.id, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        StatusPill(
                            text = worker.usageModel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    accountLabelFor(worker.accountId)?.let { accName ->
                        Text(
                            text = accName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    if (!worker.modifiedOn.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.security_rule_field_updated) + ": ${worker.modifiedOn}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.account_worker_tap_props),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkerPropertiesSheet(
    inspection: WorkerInspectionState,
    canEditWorkers: Boolean,
    onToggleLogpush: (Boolean) -> Unit,
    onToggleObservability: (Boolean) -> Unit,
) {
    var pendingLogpush by remember { mutableStateOf<Boolean?>(null) }
    var pendingObservability by remember { mutableStateOf<Boolean?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = maskResourceName("worker", inspection.worker.id, LocalPrivacyMaskEnabled.current),
            style = MaterialTheme.typography.headlineSmall,
        )

        inspection.feedback?.let { msg ->
            Text(text = msg.asString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        inspection.error?.let { err ->
            ErrorBanner(message = err.asString())
        }

        if (inspection.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            val s = inspection.settings
            if (s != null) {
                if (canEditWorkers) {
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                Text(text = "Logpush", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = s.logpush,
                                    onCheckedChange = { pendingLogpush = it },
                                    enabled = !inspection.isUpdating,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = "Observability", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = s.observabilityEnabled,
                                    onCheckedChange = { pendingObservability = it },
                                    enabled = !inspection.isUpdating,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                CopyableDetailField(stringResource(R.string.account_worker_compat_date), s.compatibilityDate ?: "--")
                if (s.compatibilityFlags.isNotEmpty()) {
                    CopyableDetailField(stringResource(R.string.account_worker_compat_flags), s.compatibilityFlags.joinToString(", "))
                }
                CopyableDetailField(stringResource(R.string.account_worker_usage_model), s.usageModel.ifBlank { inspection.worker.usageModel })
                s.placementMode?.let {
                    CopyableDetailField("Placement", it)
                }
                CopyableDetailField(
                    "Logpush / Observability",
                    "Logpush: ${stringResource(if (s.logpush) R.string.status_enabled else R.string.status_disabled)} • Observability: ${stringResource(if (s.observabilityEnabled) R.string.status_enabled else R.string.status_disabled)}",
                )
                if (s.tags.isNotEmpty()) {
                    CopyableDetailField("Tags", s.tags.joinToString(", "))
                }

                if (s.bindings.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.account_worker_bindings, s.bindings.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    s.bindings.forEach { b ->
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = b.name, style = MaterialTheme.typography.titleSmall)
                                StatusPill(
                                    text = b.type,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }

    pendingLogpush?.let { next ->
        AlertDialog(
            onDismissRequest = { pendingLogpush = null },
            title = { Text("Logpush") },
            text = { Text(stringResource(R.string.edit_worker_setting_confirm, inspection.worker.id)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingLogpush = null
                        onToggleLogpush(next)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingLogpush = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingObservability?.let { next ->
        AlertDialog(
            onDismissRequest = { pendingObservability = null },
            title = { Text("Observability") },
            text = { Text(stringResource(R.string.edit_worker_setting_confirm, inspection.worker.id)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingObservability = null
                        onToggleObservability(next)
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingObservability = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun R2Tab(
    buckets: List<R2BucketItem>,
    permissionMissing: Boolean,
    accountLabelFor: (String) -> String?,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.account_r2_missing_title),
            description = stringResource(R.string.account_r2_missing_body),
        )
        return
    }
    if (buckets.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_r2_empty),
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
        items(buckets, key = { it.name }) { bucket ->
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
                        Text(
                            text = maskResourceName("r2-bucket", bucket.name, LocalPrivacyMaskEnabled.current),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        StatusPill(
                            text = bucket.location,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    val meta = listOfNotNull(
                        accountLabelFor(bucket.accountId),
                        bucket.storageClass.takeIf { it.isNotBlank() },
                        bucket.creationDate,
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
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
private fun KvTab(
    namespaces: List<KvNamespaceItem>,
    permissionMissing: Boolean,
    accountLabelFor: (String) -> String?,
    onSelectNamespace: (KvNamespaceItem) -> Unit,
) {
    if (permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.account_kv_missing_title),
            description = stringResource(R.string.account_kv_missing_body),
        )
        return
    }
    if (namespaces.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_kv_empty),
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
        items(namespaces, key = { it.id }) { ns ->
            OutlinedCard(
                onClick = { onSelectNamespace(ns) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = maskResourceName("kv", ns.title, LocalPrivacyMaskEnabled.current),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    accountLabelFor(ns.accountId)?.let { accName ->
                        Text(
                            text = accName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.account_kv_tap_explore),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    CopyableDetailField(
                        label = stringResource(R.string.security_rule_field_id),
                        value = ns.id,
                    )
                }
            }
        }
    }
}

@Composable
private fun KvKeysExplorerSheet(
    inspection: KvInspectionState,
    onSelectKey: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = maskResourceName("kv", inspection.namespace.title, LocalPrivacyMaskEnabled.current),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.account_kv_keys_title, inspection.keys.size),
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
        } else if (inspection.keys.isEmpty()) {
            Text(
                text = stringResource(R.string.account_kv_keys_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            inspection.selectedKey?.let { keyName ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(text = keyName, style = MaterialTheme.typography.titleSmall)
                        if (inspection.isLoadingValue) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Text(
                                text = inspection.selectedValue ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            inspection.keys.forEach { key ->
                OutlinedCard(
                    onClick = { onSelectKey(key.name) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = key.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}
