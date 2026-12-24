package com.cfpanel.android.core.security

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class AlertHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val category: String, // ATTACK, TUNNEL, SSL, TOKEN
    val title: String,
    val body: String,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

object AlertHistoryStore {
    private const val PREFS_NAME = "cfpanel_alert_history"
    private const val KEY_ENTRIES = "entries_json"
    private const val MAX_ENTRIES = 50
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun append(context: Context, category: String, title: String, body: String) {
        val current = load(context).toMutableList()
        current.add(0, AlertHistoryEntry(category = category, title = title, body = body))
        val trimmed = current.take(MAX_ENTRIES)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, json.encodeToString(trimmed))
            .apply()
    }

    fun load(context: Context): List<AlertHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
            ?: return emptyList()
        return runCatching { json.decodeFromString<List<AlertHistoryEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ENTRIES)
            .apply()
    }
}
