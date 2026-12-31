package com.cfpanel.android.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import com.cfpanel.android.core.model.TokenVerification
import com.cfpanel.android.core.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface ProfileVaultRepository {
    val profiles: Flow<List<UserProfile>>
    val activeProfileId: Flow<String?>
    val activeProfile: Flow<UserProfile?>
    val biometricLockEnabled: Flow<Boolean>
    val backgroundAlertsEnabled: Flow<Boolean>
    val attackAlertsEnabled: Flow<Boolean>
    val attackAlertThreshold: Flow<Int>
    val attackAlertConfig: Flow<AttackAlertConfig>
    val editModeEnabled: Flow<Boolean>
    val editCapabilities: Flow<EditCapabilities>
    val themeMode: Flow<ThemeMode>
    val customAlertRules: Flow<List<CustomAlertRule>>

    suspend fun saveProfile(
        name: String,
        rawToken: String,
        verification: TokenVerification,
    ): AppResult<UserProfile>

    suspend fun updateProfileVerification(
        profileId: String,
        verification: TokenVerification,
    ): AppResult<UserProfile>

    suspend fun getTokenForProfile(profileId: String): AppResult<String>
    suspend fun getActiveToken(): AppResult<String>
    suspend fun setActiveProfile(profileId: String)
    suspend fun deleteProfile(profileId: String)
    suspend fun setBiometricLockEnabled(enabled: Boolean)
    suspend fun setBackgroundAlertsEnabled(enabled: Boolean)
    suspend fun setAttackAlertsEnabled(enabled: Boolean)
    suspend fun setAttackAlertThreshold(threshold: Int)
    suspend fun updateAttackAlertConfig(transform: (AttackAlertConfig) -> AttackAlertConfig)
    suspend fun setEditModeEnabled(enabled: Boolean)
    suspend fun updateEditCapabilities(transform: (EditCapabilities) -> EditCapabilities)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun saveCustomAlertRules(rules: List<CustomAlertRule>)
}

@Serializable
private data class StoredProfileRecord(
    val id: String,
    val name: String,
    val tokenId: String,
    val tokenStatus: String,
    val expiresOn: String? = null,
    val notBefore: String? = null,
    val createdAtEpochMs: Long,
) {
    fun toDomain(): UserProfile = UserProfile(
        id = id,
        name = name,
        tokenId = tokenId,
        tokenStatus = tokenStatus,
        expiresOn = expiresOn,
        notBefore = notBefore,
        createdAtEpochMs = createdAtEpochMs,
    )
}

@Singleton
class DataStoreProfileVaultRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val tokenCrypto: TokenCrypto,
    private val json: Json,
) : ProfileVaultRepository {

    override val profiles: Flow<List<UserProfile>> = dataStore.data.map { prefs ->
        decodeProfiles(prefs[KEY_PROFILES_JSON]).map { it.toDomain() }
    }

    override val activeProfileId: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_PROFILE_ID]
    }

    override val activeProfile: Flow<UserProfile?> = combine(profiles, activeProfileId) { list, activeId ->
        list.firstOrNull { it.id == activeId } ?: list.firstOrNull()
    }

    override val biometricLockEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_BIOMETRIC_LOCK_ENABLED] ?: false
    }

    override val backgroundAlertsEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_BACKGROUND_ALERTS_ENABLED] ?: false
    }

    override val attackAlertsEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ATTACK_ALERTS_ENABLED] ?: false
    }

    override val attackAlertThreshold: Flow<Int> = dataStore.data.map { prefs ->
        prefs[KEY_ATTACK_ALERT_THRESHOLD] ?: DEFAULT_ATTACK_THRESHOLD
    }

    override val attackAlertConfig: Flow<AttackAlertConfig> = dataStore.data.map { prefs ->
        AttackAlertConfig(
            enabled = prefs[KEY_ATTACK_ALERTS_ENABLED] ?: false,
            thresholdPerHour = prefs[KEY_ATTACK_ALERT_THRESHOLD] ?: DEFAULT_ATTACK_THRESHOLD,
            pinnedZonesOnly = prefs[KEY_ATTACK_ALERT_PINNED_ONLY] ?: false,
            spikeOnly = prefs[KEY_ATTACK_ALERT_SPIKE_ONLY] ?: false,
            intervalMinutes = (prefs[KEY_ATTACK_ALERT_INTERVAL_MIN] ?: 30).coerceIn(15, 120),
            notifyOnResolved = prefs[KEY_ATTACK_ALERT_NOTIFY_RESOLVED] ?: true,
            repeatIntervalMinutes = (prefs[KEY_ATTACK_ALERT_REPEAT_MIN] ?: 0).coerceIn(0, 1440),
        )
    }

    override val editModeEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_EDIT_MODE_ENABLED] ?: false
    }

    override val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        ThemeMode.fromStored(prefs[KEY_THEME_MODE])
    }

    override val customAlertRules: Flow<List<CustomAlertRule>> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_CUSTOM_ALERT_RULES_JSON]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<CustomAlertRule>>(raw) }.getOrDefault(emptyList())
        }
    }

    override val editCapabilities: Flow<EditCapabilities> = dataStore.data.map { prefs ->
        EditCapabilities(
            masterEnabled = prefs[KEY_EDIT_MODE_ENABLED] ?: false,
            dnsProxy = prefs[KEY_EDIT_DNS_PROXY] ?: true,
            zoneSecurityAndCache = prefs[KEY_EDIT_ZONE_SEC_CACHE] ?: true,
            wafRules = prefs[KEY_EDIT_WAF_RULES] ?: true,
            workersSettings = prefs[KEY_EDIT_WORKERS] ?: true,
        )
    }

    override suspend fun saveProfile(
        name: String,
        rawToken: String,
        verification: TokenVerification,
    ): AppResult<UserProfile> {
        val cleanName = name.trim()
        val cleanToken = rawToken.trim()
        if (cleanName.isBlank()) {
            return AppResult.Error(AppError.Unknown("Profile name cannot be empty."))
        }
        if (cleanToken.isBlank()) {
            return AppResult.Error(AppError.Unknown("API token cannot be empty."))
        }

        val profileId = UUID.randomUUID().toString()
        val encryptedToken = try {
            tokenCrypto.encrypt(plaintext = cleanToken, associatedData = profileId)
        } catch (e: Exception) {
            return AppResult.Error(AppError.Unknown("Failed to encrypt API token."))
        }

        val record = StoredProfileRecord(
            id = profileId,
            name = cleanName,
            tokenId = verification.tokenId,
            tokenStatus = verification.status,
            expiresOn = verification.expiresOn,
            notBefore = verification.notBefore,
            createdAtEpochMs = System.currentTimeMillis(),
        )

        dataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON]).toMutableList()
            current.add(record)
            prefs[KEY_PROFILES_JSON] = json.encodeToString(current)
            prefs[tokenKey(profileId)] = encryptedToken
            prefs[KEY_ACTIVE_PROFILE_ID] = profileId
        }

        return AppResult.Success(record.toDomain())
    }

    override suspend fun updateProfileVerification(
        profileId: String,
        verification: TokenVerification,
    ): AppResult<UserProfile> {
        var updatedDomain: UserProfile? = null
        dataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON])
            val updated = current.map { record ->
                if (record.id == profileId) {
                    val next = record.copy(
                        tokenId = verification.tokenId.ifBlank { record.tokenId },
                        tokenStatus = verification.status,
                        expiresOn = verification.expiresOn,
                        notBefore = verification.notBefore,
                    )
                    updatedDomain = next.toDomain()
                    next
                } else {
                    record
                }
            }
            prefs[KEY_PROFILES_JSON] = json.encodeToString(updated)
        }
        return updatedDomain?.let { AppResult.Success(it) }
            ?: AppResult.Error(AppError.Unknown("Profile not found."))
    }

    override suspend fun getTokenForProfile(profileId: String): AppResult<String> {
        val prefs = dataStore.data.first()
        val encrypted = prefs[tokenKey(profileId)]
            ?: return AppResult.Error(AppError.Unauthorized)
        return try {
            AppResult.Success(tokenCrypto.decrypt(ciphertext = encrypted, associatedData = profileId))
        } catch (_: Exception) {
            AppResult.Error(AppError.Unauthorized)
        }
    }

    override suspend fun getActiveToken(): AppResult<String> {
        val active = activeProfile.first()
            ?: return AppResult.Error(AppError.Unauthorized)
        return getTokenForProfile(active.id)
    }

    override suspend fun setActiveProfile(profileId: String) {
        dataStore.edit { prefs ->
            val current = decodeProfiles(prefs[KEY_PROFILES_JSON])
            if (current.any { it.id == profileId }) {
                prefs[KEY_ACTIVE_PROFILE_ID] = profileId
            }
        }
    }

    override suspend fun deleteProfile(profileId: String) {
        dataStore.edit { prefs ->
            val remaining = decodeProfiles(prefs[KEY_PROFILES_JSON])
                .filterNot { it.id == profileId }
            prefs.remove(tokenKey(profileId))
            prefs[KEY_PROFILES_JSON] = json.encodeToString(remaining)
            if (prefs[KEY_ACTIVE_PROFILE_ID] == profileId) {
                val nextId = remaining.firstOrNull()?.id
                if (nextId != null) {
                    prefs[KEY_ACTIVE_PROFILE_ID] = nextId
                } else {
                    prefs.remove(KEY_ACTIVE_PROFILE_ID)
                }
            }
        }
    }

    override suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BIOMETRIC_LOCK_ENABLED] = enabled
        }
    }

    override suspend fun setBackgroundAlertsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BACKGROUND_ALERTS_ENABLED] = enabled
        }
    }

    override suspend fun setAttackAlertsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ATTACK_ALERTS_ENABLED] = enabled
        }
    }

    override suspend fun setAttackAlertThreshold(threshold: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_ATTACK_ALERT_THRESHOLD] = threshold.coerceAtLeast(1)
        }
    }

    override suspend fun updateAttackAlertConfig(transform: (AttackAlertConfig) -> AttackAlertConfig) {
        dataStore.edit { prefs ->
            val current = AttackAlertConfig(
                enabled = prefs[KEY_ATTACK_ALERTS_ENABLED] ?: false,
                thresholdPerHour = prefs[KEY_ATTACK_ALERT_THRESHOLD] ?: DEFAULT_ATTACK_THRESHOLD,
                pinnedZonesOnly = prefs[KEY_ATTACK_ALERT_PINNED_ONLY] ?: false,
                spikeOnly = prefs[KEY_ATTACK_ALERT_SPIKE_ONLY] ?: false,
                intervalMinutes = (prefs[KEY_ATTACK_ALERT_INTERVAL_MIN] ?: 30).coerceIn(15, 120),
                notifyOnResolved = prefs[KEY_ATTACK_ALERT_NOTIFY_RESOLVED] ?: true,
                repeatIntervalMinutes = (prefs[KEY_ATTACK_ALERT_REPEAT_MIN] ?: 0).coerceIn(0, 1440),
            )
            val next = transform(current)
            prefs[KEY_ATTACK_ALERTS_ENABLED] = next.enabled
            prefs[KEY_ATTACK_ALERT_THRESHOLD] = next.thresholdPerHour.coerceAtLeast(1)
            prefs[KEY_ATTACK_ALERT_PINNED_ONLY] = next.pinnedZonesOnly
            prefs[KEY_ATTACK_ALERT_SPIKE_ONLY] = next.spikeOnly
            prefs[KEY_ATTACK_ALERT_INTERVAL_MIN] = next.intervalMinutes.coerceIn(15, 120)
            prefs[KEY_ATTACK_ALERT_NOTIFY_RESOLVED] = next.notifyOnResolved
            prefs[KEY_ATTACK_ALERT_REPEAT_MIN] = next.repeatIntervalMinutes.coerceIn(0, 1440)
        }
    }

    override suspend fun setEditModeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_EDIT_MODE_ENABLED] = enabled
        }
    }

    override suspend fun updateEditCapabilities(transform: (EditCapabilities) -> EditCapabilities) {
        dataStore.edit { prefs ->
            val current = EditCapabilities(
                masterEnabled = prefs[KEY_EDIT_MODE_ENABLED] ?: false,
                dnsProxy = prefs[KEY_EDIT_DNS_PROXY] ?: true,
                zoneSecurityAndCache = prefs[KEY_EDIT_ZONE_SEC_CACHE] ?: true,
                wafRules = prefs[KEY_EDIT_WAF_RULES] ?: true,
                workersSettings = prefs[KEY_EDIT_WORKERS] ?: true,
            )
            val next = transform(current)
            prefs[KEY_EDIT_MODE_ENABLED] = next.masterEnabled
            prefs[KEY_EDIT_DNS_PROXY] = next.dnsProxy
            prefs[KEY_EDIT_ZONE_SEC_CACHE] = next.zoneSecurityAndCache
            prefs[KEY_EDIT_WAF_RULES] = next.wafRules
            prefs[KEY_EDIT_WORKERS] = next.workersSettings
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    override suspend fun saveCustomAlertRules(rules: List<CustomAlertRule>) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_ALERT_RULES_JSON] = json.encodeToString(rules.take(30))
        }
    }

    private fun decodeProfiles(raw: String?): List<StoredProfileRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredProfileRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun tokenKey(profileId: String): Preferences.Key<String> =
        stringPreferencesKey("encrypted_token_$profileId")

    companion object {
        private val KEY_PROFILES_JSON = stringPreferencesKey("profiles_metadata_json")
        private val KEY_ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        private val KEY_BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        private val KEY_BACKGROUND_ALERTS_ENABLED = booleanPreferencesKey("background_alerts_enabled")
        private val KEY_ATTACK_ALERTS_ENABLED = booleanPreferencesKey("attack_alerts_enabled")
        private val KEY_ATTACK_ALERT_THRESHOLD = intPreferencesKey("attack_alert_threshold")
        private val KEY_ATTACK_ALERT_PINNED_ONLY = booleanPreferencesKey("attack_alert_pinned_only")
        private val KEY_ATTACK_ALERT_SPIKE_ONLY = booleanPreferencesKey("attack_alert_spike_only")
        private val KEY_ATTACK_ALERT_INTERVAL_MIN = intPreferencesKey("attack_alert_interval_min")
        private val KEY_ATTACK_ALERT_NOTIFY_RESOLVED = booleanPreferencesKey("attack_alert_notify_resolved")
        private val KEY_ATTACK_ALERT_REPEAT_MIN = intPreferencesKey("attack_alert_repeat_min")
        private val KEY_EDIT_MODE_ENABLED = booleanPreferencesKey("edit_mode_enabled")
        private val KEY_EDIT_DNS_PROXY = booleanPreferencesKey("edit_cap_dns_proxy")
        private val KEY_EDIT_ZONE_SEC_CACHE = booleanPreferencesKey("edit_cap_zone_sec_cache")
        private val KEY_EDIT_WAF_RULES = booleanPreferencesKey("edit_cap_waf_rules")
        private val KEY_EDIT_WORKERS = booleanPreferencesKey("edit_cap_workers")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_CUSTOM_ALERT_RULES_JSON = stringPreferencesKey("custom_alert_rules_json")
        const val DEFAULT_ATTACK_THRESHOLD = 25
    }
}
