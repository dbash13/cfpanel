package com.cfpanel.android.core.security

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class AlertTransition {
    NONE,
    FIRING,
    REPEAT_FIRING,
    RESOLVED,
}

@Serializable
data class AlertDeliveryState(
    val isFiring: Boolean = false,
    val firedAtEpochMs: Long = 0L,
    val lastNotifiedAtEpochMs: Long = 0L,
)

/**
 * Grafana-style stateful alert transition store.
 * Prevents notification spam by firing once on transition OK -> FIRING, optionally repeating
 * after [repeatIntervalMinutes] (0 = never repeat), and emitting RESOLVED on FIRING -> OK.
 */
object AlertStateStore {
    private const val PREFS_NAME = "cfpanel_alert_state"
    private const val KEY_STATES_JSON = "states_json"
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun evaluateTransition(
        context: Context,
        alertKey: String,
        isConditionMet: Boolean,
        notifyOnResolved: Boolean,
        repeatIntervalMinutes: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): AlertTransition {
        val states = loadAll(context).toMutableMap()
        val prev = states[alertKey] ?: AlertDeliveryState()
        val transition = computeTransition(
            previous = prev,
            isConditionMet = isConditionMet,
            notifyOnResolved = notifyOnResolved,
            repeatIntervalMinutes = repeatIntervalMinutes,
            nowMs = nowMs,
        )
        when (transition) {
            AlertTransition.FIRING -> {
                states[alertKey] = AlertDeliveryState(
                    isFiring = true,
                    firedAtEpochMs = nowMs,
                    lastNotifiedAtEpochMs = nowMs,
                )
            }
            AlertTransition.REPEAT_FIRING -> {
                states[alertKey] = prev.copy(
                    isFiring = true,
                    lastNotifiedAtEpochMs = nowMs,
                )
            }
            AlertTransition.RESOLVED -> {
                states.remove(alertKey)
            }
            AlertTransition.NONE -> {
                if (!isConditionMet && prev.isFiring) {
                    states.remove(alertKey)
                }
            }
        }
        saveAll(context, states)
        return transition
    }

    internal fun computeTransition(
        previous: AlertDeliveryState,
        isConditionMet: Boolean,
        notifyOnResolved: Boolean,
        repeatIntervalMinutes: Int,
        nowMs: Long,
    ): AlertTransition {
        if (isConditionMet) {
            if (!previous.isFiring) {
                return AlertTransition.FIRING
            }
            if (repeatIntervalMinutes > 0) {
                val intervalMs = repeatIntervalMinutes.toLong() * 60_000L
                if ((nowMs - previous.lastNotifiedAtEpochMs) >= intervalMs) {
                    return AlertTransition.REPEAT_FIRING
                }
            }
            return AlertTransition.NONE
        }
        return if (previous.isFiring && notifyOnResolved) {
            AlertTransition.RESOLVED
        } else {
            AlertTransition.NONE
        }
    }

    @Synchronized
    fun clearForProfile(context: Context, profileId: String) {
        if (profileId.isBlank()) return
        val current = loadAll(context)
        val remaining = removeProfileKeys(current, profileId)
        if (remaining.isEmpty()) {
            clearAll(context)
        } else {
            saveAll(context, remaining)
        }
    }

    internal fun removeProfileKeys(
        states: Map<String, AlertDeliveryState>,
        profileId: String,
    ): Map<String, AlertDeliveryState> {
        if (profileId.isBlank()) return states
        return states.filterKeys { key ->
            !(key.endsWith(":$profileId") || key.contains(":$profileId:"))
        }
    }

    @Synchronized
    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_STATES_JSON)
            .apply()
    }

    private fun loadAll(context: Context): Map<String, AlertDeliveryState> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STATES_JSON, null)
            ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, AlertDeliveryState>>(raw)
        }.getOrDefault(emptyMap())
    }

    private fun saveAll(context: Context, states: Map<String, AlertDeliveryState>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATES_JSON, json.encodeToString(states))
            .apply()
    }
}
