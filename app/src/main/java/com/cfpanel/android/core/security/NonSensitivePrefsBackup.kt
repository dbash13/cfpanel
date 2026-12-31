package com.cfpanel.android.core.security

import android.content.Context
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class NonSensitivePrefsBackupPayload(
    val version: Int = 1,
    val backgroundAlertsEnabled: Boolean = false,
    val attackAlertsEnabled: Boolean = false,
    val attackAlertThreshold: Int = 25,
    val attackAlertsPinnedOnly: Boolean = false,
    val attackAlertsSpikeOnly: Boolean = false,
    val attackAlertIntervalMinutes: Int = 30,
    val attackAlertsNotifyResolved: Boolean = true,
    val attackAlertsRepeatMinutes: Int = 0,
    val editModeEnabled: Boolean = false,
    val editDnsProxy: Boolean = true,
    val editZoneSecurityAndCache: Boolean = true,
    val editWafRules: Boolean = true,
    val editWorkersSettings: Boolean = true,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val customAlertRules: List<CustomAlertRule> = emptyList(),
) {
    fun toThemeMode(): ThemeMode = ThemeMode.fromStored(themeMode)
    fun toAttackAlertConfig(): AttackAlertConfig = AttackAlertConfig(
        enabled = attackAlertsEnabled,
        thresholdPerHour = attackAlertThreshold.coerceAtLeast(1),
        pinnedZonesOnly = attackAlertsPinnedOnly,
        spikeOnly = attackAlertsSpikeOnly,
        intervalMinutes = attackAlertIntervalMinutes.coerceIn(15, 120),
        notifyOnResolved = attackAlertsNotifyResolved,
        repeatIntervalMinutes = attackAlertsRepeatMinutes.coerceIn(0, 1440),
    )

    fun toEditCapabilities(): EditCapabilities = EditCapabilities(
        masterEnabled = editModeEnabled,
        dnsProxy = editDnsProxy,
        zoneSecurityAndCache = editZoneSecurityAndCache,
        wafRules = editWafRules,
        workersSettings = editWorkersSettings,
    )
}

/**
 * Exports, imports, and mirrors strictly non-sensitive app preferences into a dedicated
 * SharedPreferences file eligible for Android Auto Backup (Google Account), while API tokens,
 * Tink keysets, and Room caches remain strictly excluded from cloud backup.
 */
object NonSensitivePrefsBackupStore {
    const val BACKUP_PREFS_NAME = "cfpanel_non_sensitive_prefs"
    private const val KEY_PAYLOAD = "prefs_backup_json"
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        explicitNulls = false
    }

    fun fromState(
        backgroundAlertsEnabled: Boolean,
        attackConfig: AttackAlertConfig,
        editCapabilities: EditCapabilities,
        themeMode: ThemeMode = ThemeMode.SYSTEM,
        customAlertRules: List<CustomAlertRule> = emptyList(),
    ): NonSensitivePrefsBackupPayload = NonSensitivePrefsBackupPayload(
        backgroundAlertsEnabled = backgroundAlertsEnabled,
        attackAlertsEnabled = attackConfig.enabled,
        attackAlertThreshold = attackConfig.thresholdPerHour,
        attackAlertsPinnedOnly = attackConfig.pinnedZonesOnly,
        attackAlertsSpikeOnly = attackConfig.spikeOnly,
        attackAlertIntervalMinutes = attackConfig.intervalMinutes,
        attackAlertsNotifyResolved = attackConfig.notifyOnResolved,
        attackAlertsRepeatMinutes = attackConfig.repeatIntervalMinutes,
        editModeEnabled = editCapabilities.masterEnabled,
        editDnsProxy = editCapabilities.dnsProxy,
        editZoneSecurityAndCache = editCapabilities.zoneSecurityAndCache,
        editWafRules = editCapabilities.wafRules,
        editWorkersSettings = editCapabilities.workersSettings,
        themeMode = themeMode.name,
        customAlertRules = customAlertRules,
    )

    fun mirrorToGoogleBackupPrefs(context: Context, payload: NonSensitivePrefsBackupPayload) {
        context.getSharedPreferences(BACKUP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PAYLOAD, json.encodeToString(payload))
            .apply()
    }

    fun loadFromGoogleBackupPrefs(context: Context): NonSensitivePrefsBackupPayload? {
        val raw = context.getSharedPreferences(BACKUP_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PAYLOAD, null)
            ?: return null
        return decodeJson(raw)
    }

    fun encodeJson(payload: NonSensitivePrefsBackupPayload): String =
        json.encodeToString(payload)

    fun decodeJson(raw: String): NonSensitivePrefsBackupPayload? {
        if (raw.length > 16_384) return null
        return runCatching {
            json.decodeFromString<NonSensitivePrefsBackupPayload>(raw.trim())
        }.getOrNull()
    }
}
