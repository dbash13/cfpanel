package com.cfpanel.android.feature.onboarding

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cfpanel.android.BuildConfig
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.CopyableDetailField
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.StatusPill
import com.cfpanel.android.core.designsystem.components.asString
import com.cfpanel.android.core.designsystem.components.daysUntilIsoDate
import com.cfpanel.android.core.designsystem.components.maskSecretId
import com.cfpanel.android.core.designsystem.components.sharePlainText
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import com.cfpanel.android.core.model.UserProfile
import com.cfpanel.android.core.security.BiometricLockManager
import com.cfpanel.android.core.security.MonitoringAlertScheduler
import com.cfpanel.android.core.security.NonSensitivePrefsBackupPayload
import com.cfpanel.android.core.security.NonSensitivePrefsBackupStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfilesHomeScreen(
    uiState: ProfilesSessionUiState,
    onSelectProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onToggleBackgroundAlerts: (Boolean) -> Unit,
    onToggleAttackAlerts: (Boolean) -> Unit,
    onSelectAttackThreshold: (Int) -> Unit,
    onUpdateAttackAlertConfig: ((AttackAlertConfig) -> AttackAlertConfig) -> Unit,
    onToggleEditMode: (Boolean) -> Unit,
    onUpdateEditCapabilities: ((EditCapabilities) -> EditCapabilities) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onUpsertCustomAlertRule: (CustomAlertRule) -> Unit = {},
    onToggleCustomAlertRule: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteCustomAlertRule: (String) -> Unit = {},
    onApplyBackupPayload: (NonSensitivePrefsBackupPayload) -> Unit = {},
    onAddProfileClick: () -> Unit,
    onOpenTokenDetails: (String) -> Unit,
    onCloseTokenDetails: () -> Unit,
    onReverifyToken: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val biometricAvailable = remember(context) { BiometricLockManager.isAvailable(context) }
    var profilePendingDeletion by remember { mutableStateOf<UserProfile?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onToggleBackgroundAlerts(true)
            MonitoringAlertScheduler.schedule(context)
        } else {
            onToggleBackgroundAlerts(false)
            MonitoringAlertScheduler.cancel(context)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(4.dp))
            uiState.activeProfile?.let { active ->
                ActiveProfileSummaryCard(
                    profile = active,
                    onInspectToken = { onOpenTokenDetails(active.id) },
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.profiles_section_title, uiState.profiles.size),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        items(uiState.profiles, key = { it.id }) { profile ->
            val isActive = profile.id == uiState.activeProfile?.id
            ProfileRowCard(
                profile = profile,
                isActive = isActive,
                onSelect = { onSelectProfile(profile.id) },
                onInspectToken = { onOpenTokenDetails(profile.id) },
                onDeleteClick = { profilePendingDeletion = profile },
            )
        }

        item {
            FilledTonalButton(
                onClick = onAddProfileClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.profiles_add_another))
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.profiles_security_section),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.profiles_biometric_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(
                                if (biometricAvailable) {
                                    R.string.profiles_biometric_subtitle_available
                                } else {
                                    R.string.profiles_biometric_subtitle_unavailable
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.biometricLockEnabled,
                        onCheckedChange = onToggleBiometricLock,
                        enabled = biometricAvailable || uiState.biometricLockEnabled,
                    )
                }
            }
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.profiles_alerts_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.profiles_alerts_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.backgroundAlertsEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onToggleBackgroundAlerts(true)
                                    MonitoringAlertScheduler.schedule(context)
                                }
                            } else {
                                onToggleBackgroundAlerts(false)
                                if (!uiState.attackAlertsEnabled) {
                                    MonitoringAlertScheduler.cancel(context)
                                }
                            }
                        },
                    )
                }
            }
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.profiles_attack_alerts_title),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(
                                    R.string.profiles_attack_alerts_subtitle,
                                    uiState.attackAlertThreshold,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uiState.attackAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS,
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    onToggleAttackAlerts(true)
                                    MonitoringAlertScheduler.schedule(context)
                                } else {
                                    onToggleAttackAlerts(false)
                                    if (!uiState.backgroundAlertsEnabled) {
                                        MonitoringAlertScheduler.cancel(context)
                                    }
                                }
                            },
                        )
                    }

                    if (uiState.attackAlertsEnabled) {
                        val cfg = uiState.attackAlertConfig
                        var customThresholdInput by remember(cfg.thresholdPerHour) {
                            mutableStateOf(cfg.thresholdPerHour.toString())
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(5, 10, 25, 50, 100, 250).forEach { threshold ->
                                FilterChip(
                                    selected = cfg.thresholdPerHour == threshold,
                                    onClick = { onSelectAttackThreshold(threshold) },
                                    label = { Text("$threshold/h") },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customThresholdInput,
                                onValueChange = { raw ->
                                    customThresholdInput = raw.filter { it.isDigit() }.take(6)
                                },
                                label = { Text(stringResource(R.string.profiles_attack_custom_threshold_label)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            val parsedCustom = customThresholdInput.toIntOrNull()
                            FilledTonalButton(
                                onClick = {
                                    parsedCustom?.coerceIn(1, 100_000)?.let { value ->
                                        onSelectAttackThreshold(value)
                                    }
                                },
                                enabled = parsedCustom != null && parsedCustom in 1..100_000 && parsedCustom != cfg.thresholdPerHour,
                            ) {
                                Text(stringResource(R.string.action_apply))
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = cfg.pinnedZonesOnly,
                                onClick = {
                                    onUpdateAttackAlertConfig { it.copy(pinnedZonesOnly = !it.pinnedZonesOnly) }
                                },
                                label = { Text(stringResource(R.string.profiles_attack_pinned_only)) },
                            )
                            FilterChip(
                                selected = cfg.spikeOnly,
                                onClick = {
                                    onUpdateAttackAlertConfig { it.copy(spikeOnly = !it.spikeOnly) }
                                },
                                label = { Text(stringResource(R.string.profiles_attack_spike_only)) },
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(15, 30, 60).forEach { mins ->
                                FilterChip(
                                    selected = cfg.intervalMinutes == mins,
                                    onClick = {
                                        onUpdateAttackAlertConfig { it.copy(intervalMinutes = mins) }
                                        MonitoringAlertScheduler.schedule(context, mins)
                                    },
                                    label = { Text("${mins}m") },
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = cfg.notifyOnResolved,
                                onClick = {
                                    onUpdateAttackAlertConfig { it.copy(notifyOnResolved = !it.notifyOnResolved) }
                                },
                                label = { Text(stringResource(R.string.alert_grafana_notify_resolved)) },
                            )
                            listOf(0, 60, 240, 1440).forEach { mins ->
                                FilterChip(
                                    selected = cfg.repeatIntervalMinutes == mins,
                                    onClick = {
                                        onUpdateAttackAlertConfig { it.copy(repeatIntervalMinutes = mins) }
                                    },
                                    label = {
                                        Text(
                                            if (mins == 0) {
                                                stringResource(R.string.alert_grafana_once_label)
                                            } else {
                                                stringResource(R.string.alert_grafana_repeat_label, mins)
                                            },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            CustomAlertRulesCard(
                rules = uiState.customAlertRules,
                onUpsertRule = { rule ->
                    onUpsertCustomAlertRule(rule)
                    if (rule.enabled) {
                        MonitoringAlertScheduler.schedule(context, uiState.attackAlertConfig.intervalMinutes)
                    }
                },
                onToggleRule = { id, enabled ->
                    onToggleCustomAlertRule(id, enabled)
                    if (enabled) {
                        MonitoringAlertScheduler.schedule(context, uiState.attackAlertConfig.intervalMinutes)
                    }
                },
                onDeleteRule = onDeleteCustomAlertRule,
            )
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.profiles_edit_mode_title),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.profiles_edit_mode_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uiState.editModeEnabled,
                            onCheckedChange = onToggleEditMode,
                        )
                    }

                    if (uiState.editModeEnabled) {
                        val caps = uiState.editCapabilities
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = caps.dnsProxy,
                                onClick = { onUpdateEditCapabilities { it.copy(dnsProxy = !it.dnsProxy) } },
                                label = { Text(stringResource(R.string.edit_cap_dns)) },
                            )
                            FilterChip(
                                selected = caps.zoneSecurityAndCache,
                                onClick = { onUpdateEditCapabilities { it.copy(zoneSecurityAndCache = !it.zoneSecurityAndCache) } },
                                label = { Text(stringResource(R.string.edit_cap_zone_sec_cache)) },
                            )
                            FilterChip(
                                selected = caps.wafRules,
                                onClick = { onUpdateEditCapabilities { it.copy(wafRules = !it.wafRules) } },
                                label = { Text(stringResource(R.string.edit_cap_waf)) },
                            )
                            FilterChip(
                                selected = caps.workersSettings,
                                onClick = { onUpdateEditCapabilities { it.copy(workersSettings = !it.workersSettings) } },
                                label = { Text(stringResource(R.string.edit_cap_workers)) },
                            )
                        }
                    }
                }
            }
        }

        item {
            var showImportDialog by remember { mutableStateOf(false) }
            var importInput by remember { mutableStateOf("") }
            var backupFeedback by remember { mutableStateOf<String?>(null) }
            val exportTitle = stringResource(R.string.profiles_backup_title)
            val importedOkMsg = stringResource(R.string.profiles_backup_import_ok)
            val invalidJsonMsg = stringResource(R.string.profiles_backup_import_error)
            val syncedGoogleMsg = stringResource(R.string.profiles_backup_google_synced)

            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.profiles_backup_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.profiles_backup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!backupFeedback.isNullOrBlank()) {
                        Text(
                            text = backupFeedback.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val payload = NonSensitivePrefsBackupStore.fromState(
                                    backgroundAlertsEnabled = uiState.backgroundAlertsEnabled,
                                    attackConfig = uiState.attackAlertConfig,
                                    editCapabilities = uiState.editCapabilities,
                                    themeMode = uiState.themeMode,
                                    customAlertRules = uiState.customAlertRules,
                                )
                                NonSensitivePrefsBackupStore.mirrorToGoogleBackupPrefs(context, payload)
                                sharePlainText(context, exportTitle, NonSensitivePrefsBackupStore.encodeJson(payload))
                                backupFeedback = syncedGoogleMsg
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.profiles_backup_export_cta)) }
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.profiles_backup_import_cta)) }
                    }
                }
            }

            if (showImportDialog) {
                AlertDialog(
                    onDismissRequest = { showImportDialog = false },
                    title = { Text(stringResource(R.string.profiles_backup_import_cta)) },
                    text = {
                        OutlinedTextField(
                            value = importInput,
                            onValueChange = { importInput = it },
                            placeholder = { Text("{ \"version\": 1, ... }") },
                            minLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val parsed = NonSensitivePrefsBackupStore.decodeJson(importInput)
                                if (parsed != null) {
                                    NonSensitivePrefsBackupStore.mirrorToGoogleBackupPrefs(context, parsed)
                                    onApplyBackupPayload(parsed)
                                    backupFeedback = importedOkMsg
                                    importInput = ""
                                    showImportDialog = false
                                } else {
                                    backupFeedback = invalidJsonMsg
                                    showImportDialog = false
                                }
                            },
                        ) { Text(stringResource(R.string.action_confirm)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showImportDialog = false }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.profiles_appearance_section),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            ThemeSelectorCard(
                selectedMode = uiState.themeMode,
                onSelectMode = onSelectThemeMode,
            )
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.profiles_language_section),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            LanguageSelectorCard(context = context)
        }

        item {
            Text(
                text = stringResource(R.string.profiles_app_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    profilePendingDeletion?.let { target ->
        AlertDialog(
            onDismissRequest = { profilePendingDeletion = null },
            title = { Text(stringResource(R.string.profiles_delete_dialog_title)) },
            text = {
                Text(stringResource(R.string.profiles_delete_dialog_body, target.name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProfile(target.id)
                        profilePendingDeletion = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { profilePendingDeletion = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val inspectedProfile = uiState.inspectedProfile
    val inspectionState = uiState.tokenInspection
    if (inspectedProfile != null && inspectionState != null) {
        ModalBottomSheet(onDismissRequest = onCloseTokenDetails) {
            ProfileTokenDetailSheet(
                profile = inspectedProfile,
                isActive = inspectedProfile.id == uiState.activeProfile?.id,
                inspection = inspectionState,
                onReverify = { onReverifyToken(inspectedProfile.id) },
            )
        }
    }
}

@Composable
private fun ThemeSelectorCard(
    selectedMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DarkMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = stringResource(R.string.profiles_theme_title),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.profiles_theme_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedMode == ThemeMode.SYSTEM,
                    onClick = { onSelectMode(ThemeMode.SYSTEM) },
                    label = { Text(stringResource(R.string.profiles_theme_system)) },
                )
                FilterChip(
                    selected = selectedMode == ThemeMode.LIGHT,
                    onClick = { onSelectMode(ThemeMode.LIGHT) },
                    label = { Text(stringResource(R.string.profiles_theme_light)) },
                )
                FilterChip(
                    selected = selectedMode == ThemeMode.DARK,
                    onClick = { onSelectMode(ThemeMode.DARK) },
                    label = { Text(stringResource(R.string.profiles_theme_dark)) },
                )
            }
        }
    }
}

@Composable
private fun LanguageSelectorCard(context: Context) {
    var selectedTag by remember(context) { mutableStateOf(readCurrentAppLocaleTag(context)) }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.profiles_language_section),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "" to R.string.profiles_language_system,
                        "en" to R.string.profiles_language_en,
                        "es" to R.string.profiles_language_es,
                    ).forEach { (tag, labelRes) ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = {
                                selectedTag = tag
                                applyAppLocaleTag(context, tag)
                            },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.profiles_language_system_only_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun readCurrentAppLocaleTag(context: Context): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return ""
    val localeManager = context.getSystemService(LocaleManager::class.java) ?: return ""
    val locales = localeManager.applicationLocales
    if (locales.isEmpty) return ""
    return locales[0]?.language.orEmpty()
}

private fun applyAppLocaleTag(context: Context, tag: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
    localeManager.applicationLocales = if (tag.isBlank()) {
        LocaleList.getEmptyLocaleList()
    } else {
        LocaleList.forLanguageTags(tag)
    }
}

@Composable
private fun ActiveProfileSummaryCard(
    profile: UserProfile,
    onInspectToken: () -> Unit,
) {
    ElevatedCard(
        onClick = onInspectToken,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.profiles_active_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = profile.name,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = stringResource(R.string.profiles_token_status, profile.tokenStatus),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (!profile.expiresOn.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.profiles_expires, profile.expiresOn),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                val daysLeft = daysUntilIsoDate(profile.expiresOn)
                if (daysLeft != null && daysLeft <= 14L) {
                    Text(
                        text = if (daysLeft < 0L) {
                            stringResource(R.string.profiles_token_expired_warning)
                        } else {
                            stringResource(R.string.profiles_token_expiring_soon_warning, daysLeft)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileRowCard(
    profile: UserProfile,
    isActive: Boolean,
    onSelect: () -> Unit,
    onInspectToken: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
                contentDescription = null,
                tint = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (isActive) {
                        stringResource(R.string.profiles_active_status, profile.tokenStatus)
                    } else {
                        profile.tokenStatus
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onInspectToken) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = stringResource(R.string.profiles_token_details_cd),
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.profiles_delete_cd, profile.name),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ProfileTokenDetailSheet(
    profile: UserProfile,
    isActive: Boolean,
    inspection: TokenInspectionUiState,
    onReverify: () -> Unit,
) {
    val isTokenActive = profile.tokenStatus.equals("active", ignoreCase = true)
    val daysLeft = daysUntilIsoDate(profile.expiresOn)
    val addedDateFormatted = remember(profile.createdAtEpochMs) {
        runCatching {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(profile.createdAtEpochMs))
        }.getOrDefault(profile.createdAtEpochMs.toString())
    }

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
                text = profile.name,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = profile.tokenStatus,
                containerColor = if (isTokenActive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (isTokenActive) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
            )
        }

        if (isActive) {
            Text(
                text = stringResource(R.string.profiles_active_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        HorizontalDivider()

        CopyableDetailField(
            label = stringResource(R.string.profiles_token_id_label),
            value = maskSecretId(profile.tokenId.ifBlank { "N/A" }, LocalPrivacyMaskEnabled.current),
        )

        val expirationValue = when {
            profile.expiresOn.isNullOrBlank() -> stringResource(R.string.profiles_token_no_expiration)
            daysLeft != null && daysLeft < 0L -> "${profile.expiresOn} (${stringResource(R.string.profiles_token_expired_short)})"
            daysLeft != null -> "${profile.expiresOn} (${stringResource(R.string.profiles_token_expiring_soon_warning, daysLeft)})"
            else -> profile.expiresOn
        }
        CopyableDetailField(
            label = stringResource(R.string.profiles_token_expires_label),
            value = expirationValue,
        )

        if (!profile.notBefore.isNullOrBlank()) {
            CopyableDetailField(
                label = stringResource(R.string.profiles_token_not_before_label),
                value = profile.notBefore,
            )
        }

        CopyableDetailField(
            label = stringResource(R.string.profiles_token_added_label),
            value = addedDateFormatted,
        )

        Text(
            text = stringResource(R.string.profiles_token_encryption_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        inspection.statusMessage?.let { msg ->
            Text(
                text = msg.asString(),
                style = MaterialTheme.typography.bodySmall,
                color = if (inspection.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        FilledTonalButton(
            onClick = onReverify,
            enabled = !inspection.isReverifying,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (inspection.isReverifying) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.onboarding_verifying))
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.profiles_token_reverify_cta))
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
fun BiometricLockScreen(
    errorMessage: String?,
    onUnlockClick: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.biometric_locked_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.biometric_locked_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onUnlockClick) {
                Text(stringResource(R.string.biometric_unlock_button))
            }
        }
    }
}
