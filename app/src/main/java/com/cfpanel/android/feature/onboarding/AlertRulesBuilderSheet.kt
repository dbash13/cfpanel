package com.cfpanel.android.feature.onboarding

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cfpanel.android.R
import com.cfpanel.android.core.model.AlertBlockField
import com.cfpanel.android.core.model.AlertBlockOperator
import com.cfpanel.android.core.model.AlertConditionBlock
import com.cfpanel.android.core.model.AlertMatchMode
import com.cfpanel.android.core.model.AlertRulePresets
import com.cfpanel.android.core.model.CustomAlertRule
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomAlertRulesCard(
    rules: List<CustomAlertRule>,
    onUpsertRule: (CustomAlertRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
) {
    var editingRule by remember { mutableStateOf<CustomAlertRule?>(null) }
    val presets = remember { AlertRulePresets.suggestions() }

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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.alert_rules_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.alert_rules_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                FilledTonalButton(
                    onClick = {
                        editingRule = CustomAlertRule(
                            id = UUID.randomUUID().toString(),
                            name = "",
                            blocks = listOf(
                                AlertConditionBlock(field = AlertBlockField.ACTION, value = "block"),
                            ),
                            thresholdPerHour = 10,
                        )
                    },
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(stringResource(R.string.alert_rules_new_cta))
                }
            }

            Text(
                text = stringResource(R.string.alert_rules_suggestions_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    AssistChip(
                        onClick = {
                            editingRule = preset.copy(
                                id = UUID.randomUUID().toString(),
                                blocks = preset.blocks.map { it.copy(id = UUID.randomUUID().toString()) },
                            )
                        },
                        label = { Text(preset.name) },
                    )
                }
            }

            if (rules.isEmpty()) {
                Text(
                    text = stringResource(R.string.alert_rules_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider()
                rules.forEach { rule ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.name,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    val deliveryDesc = if (rule.repeatIntervalMinutes == 0) {
                                        stringResource(R.string.alert_grafana_once_label)
                                    } else {
                                        stringResource(R.string.alert_grafana_repeat_label, rule.repeatIntervalMinutes)
                                    }
                                    val resolvedDesc = if (rule.notifyOnResolved) {
                                        " + " + stringResource(R.string.alert_grafana_resolved_short)
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = ">=${rule.thresholdPerHour}/h • $deliveryDesc$resolvedDesc",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { onToggleRule(rule.id, it) },
                                )
                            }
                            val joiner = if (rule.matchMode == AlertMatchMode.ALL) " AND " else " OR "
                            val summary = rule.blocks.joinToString(joiner) { block ->
                                val op = if (block.operator == AlertBlockOperator.MATCHES) "=" else "!="
                                "[${fieldShortLabel(block.field)} $op ${block.value}]"
                            }
                            if (summary.isNotBlank()) {
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                IconButton(onClick = { editingRule = rule }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.action_edit),
                                    )
                                }
                                IconButton(onClick = { onDeleteRule(rule.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingRule?.let { draft ->
        ModalBottomSheet(onDismissRequest = { editingRule = null }) {
            AlertRuleEditorSheetContent(
                initial = draft,
                onSave = { saved ->
                    onUpsertRule(saved)
                    editingRule = null
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertRuleEditorSheetContent(
    initial: CustomAlertRule,
    onSave: (CustomAlertRule) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var matchMode by remember(initial.id) { mutableStateOf(initial.matchMode) }
    var blocks by remember(initial.id) { mutableStateOf(initial.blocks) }
    var thresholdText by remember(initial.id) { mutableStateOf(initial.thresholdPerHour.toString()) }
    var pinnedOnly by remember(initial.id) { mutableStateOf(initial.pinnedZonesOnly) }
    var notifyOnResolved by remember(initial.id) { mutableStateOf(initial.notifyOnResolved) }
    var repeatMinutes by remember(initial.id) { mutableStateOf(initial.repeatIntervalMinutes) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.alert_rule_editor_title),
            style = MaterialTheme.typography.headlineSmall,
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(64) },
            label = { Text(stringResource(R.string.alert_rule_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = stringResource(R.string.alert_rule_match_mode_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = matchMode == AlertMatchMode.ALL,
                onClick = { matchMode = AlertMatchMode.ALL },
                label = { Text(stringResource(R.string.alert_rule_match_all)) },
            )
            FilterChip(
                selected = matchMode == AlertMatchMode.ANY,
                onClick = { matchMode = AlertMatchMode.ANY },
                label = { Text(stringResource(R.string.alert_rule_match_any)) },
            )
        }

        Text(
            text = stringResource(R.string.alert_rule_add_block_label),
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AlertBlockField.entries.forEach { field ->
                AssistChip(
                    onClick = {
                        blocks = blocks + AlertConditionBlock(
                            id = UUID.randomUUID().toString(),
                            field = field,
                            value = defaultValueForField(field),
                        )
                    },
                    label = { Text("+ ${fieldShortLabel(field)}") },
                )
            }
        }

        Text(
            text = stringResource(R.string.alert_rule_blocks_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        blocks.forEachIndexed { index, block ->
            var dragAccumulator by remember(block.id) { mutableFloatStateOf(0f) }
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(block.id, blocks.size) {
                        detectDragGesturesAfterLongPress(
                            onDragEnd = { dragAccumulator = 0f },
                            onDragCancel = { dragAccumulator = 0f },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccumulator += dragAmount.y
                                val currentIdx = blocks.indexOfFirst { it.id == block.id }
                                if (currentIdx < 0) return@detectDragGesturesAfterLongPress
                                if (dragAccumulator > 70f && currentIdx < blocks.lastIndex) {
                                    blocks = blocks.swapAt(currentIdx, currentIdx + 1)
                                    dragAccumulator = 0f
                                } else if (dragAccumulator < -70f && currentIdx > 0) {
                                    blocks = blocks.swapAt(currentIdx, currentIdx - 1)
                                    dragAccumulator = 0f
                                }
                            },
                        )
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = stringResource(R.string.alert_rule_drag_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = fieldShortLabel(block.field),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FilterChip(
                                selected = block.operator == AlertBlockOperator.EXCLUDES,
                                onClick = {
                                    val nextOp = if (block.operator == AlertBlockOperator.MATCHES) {
                                        AlertBlockOperator.EXCLUDES
                                    } else {
                                        AlertBlockOperator.MATCHES
                                    }
                                    blocks = blocks.map {
                                        if (it.id == block.id) it.copy(operator = nextOp) else it
                                    }
                                },
                                label = {
                                    Text(
                                        if (block.operator == AlertBlockOperator.MATCHES) {
                                            stringResource(R.string.alert_rule_op_matches)
                                        } else {
                                            stringResource(R.string.alert_rule_op_excludes)
                                        },
                                    )
                                },
                            )
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    if (index > 0) blocks = blocks.swapAt(index, index - 1)
                                },
                                enabled = index > 0,
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.alert_rule_move_up_cd),
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (index < blocks.lastIndex) blocks = blocks.swapAt(index, index + 1)
                                },
                                enabled = index < blocks.lastIndex,
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.alert_rule_move_down_cd),
                                )
                            }
                            IconButton(
                                onClick = { blocks = blocks.filterNot { it.id == block.id } },
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = block.value,
                        onValueChange = { updated ->
                            blocks = blocks.map {
                                if (it.id == block.id) it.copy(value = updated.take(96)) else it
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    val quickValues = quickSuggestionsForField(block.field)
                    if (quickValues.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            quickValues.forEach { presetVal ->
                                FilterChip(
                                    selected = block.value.equals(presetVal, ignoreCase = true),
                                    onClick = {
                                        blocks = blocks.map {
                                            if (it.id == block.id) it.copy(value = presetVal) else it
                                        }
                                    },
                                    label = { Text(presetVal) },
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        OutlinedTextField(
            value = thresholdText,
            onValueChange = { raw -> thresholdText = raw.filter { it.isDigit() }.take(6) },
            label = { Text(stringResource(R.string.profiles_attack_custom_threshold_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.alert_grafana_notify_resolved),
                style = MaterialTheme.typography.bodyMedium,
            )
            Switch(checked = notifyOnResolved, onCheckedChange = { notifyOnResolved = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.profiles_attack_pinned_only),
                style = MaterialTheme.typography.bodyMedium,
            )
            Switch(checked = pinnedOnly, onCheckedChange = { pinnedOnly = it })
        }

        Text(
            text = stringResource(R.string.alert_grafana_repeat_title),
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(0, 60, 240, 1440).forEach { mins ->
                FilterChip(
                    selected = repeatMinutes == mins,
                    onClick = { repeatMinutes = mins },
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

        val parsedThreshold = thresholdText.toIntOrNull()?.coerceIn(1, 100_000)
        val canSave = name.isNotBlank() && parsedThreshold != null && blocks.any { it.value.isNotBlank() }
        Button(
            onClick = {
                onSave(
                    initial.copy(
                        name = name.trim(),
                        matchMode = matchMode,
                        blocks = blocks.filter { it.value.isNotBlank() },
                        thresholdPerHour = parsedThreshold ?: 10,
                        pinnedZonesOnly = pinnedOnly,
                        notifyOnResolved = notifyOnResolved,
                        repeatIntervalMinutes = repeatMinutes,
                    ),
                )
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.action_save))
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun <T> List<T>.swapAt(i: Int, j: Int): List<T> {
    val copy = toMutableList()
    val tmp = copy[i]
    copy[i] = copy[j]
    copy[j] = tmp
    return copy
}

private fun fieldShortLabel(field: AlertBlockField): String = when (field) {
    AlertBlockField.ACTION -> "Action"
    AlertBlockField.COUNTRY -> "Country"
    AlertBlockField.PATH_CONTAINS -> "Path"
    AlertBlockField.SOURCE -> "Source"
    AlertBlockField.IP_PREFIX -> "IP"
    AlertBlockField.ZONE_CONTAINS -> "Zone"
}

private fun defaultValueForField(field: AlertBlockField): String = when (field) {
    AlertBlockField.ACTION -> "block"
    AlertBlockField.COUNTRY -> "US"
    AlertBlockField.PATH_CONTAINS -> "/login"
    AlertBlockField.SOURCE -> "firewallManaged"
    AlertBlockField.IP_PREFIX -> "203.0.113."
    AlertBlockField.ZONE_CONTAINS -> "api"
}

private fun quickSuggestionsForField(field: AlertBlockField): List<String> = when (field) {
    AlertBlockField.ACTION -> listOf("block", "managed_challenge", "jschallenge", "challenge", "log")
    AlertBlockField.COUNTRY -> listOf("ES", "US", "CN", "RU", "DE", "FR")
    AlertBlockField.PATH_CONTAINS -> listOf("/login", "/wp-login", "/admin", "/.env", "/api/")
    AlertBlockField.SOURCE -> listOf("firewallManaged", "firewallCustom", "bot", "rateLimit", "ddos")
    AlertBlockField.IP_PREFIX -> emptyList()
    AlertBlockField.ZONE_CONTAINS -> emptyList()
}
