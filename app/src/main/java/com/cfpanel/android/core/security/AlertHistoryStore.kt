package com.cfpanel.android.core.security

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class AlertHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val profileId: String = "",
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

    @Synchronized
    fun append(
        context: Context,
        profileId: String,
        category: String,
        title: String,
        body: String,
    ) {
        if (profileId.isBlank()) return
        val newEntry = AlertHistoryEntry(
            profileId = profileId,
            category = category,
            title = title,
            body = body,
        )
        val updated = appendEntryForProfile(loadAll(context), newEntry, MAX_ENTRIES)
        saveAll(context, updated)
    }

    @Synchronized
    fun loadForProfile(context: Context, profileId: String?): List<AlertHistoryEntry> =
        filterEntriesForProfile(loadAll(context), profileId)

    @Synchronized
    fun clearForProfile(context: Context, profileId: String?) {
        val current = loadAll(context)
        val remaining = if (profileId.isNullOrBlank()) {
            current.filterNot { it.profileId.isBlank() }
        } else {
            removeEntriesForProfile(current, profileId)
        }
        saveAll(context, remaining)
    }

    @Synchronized
    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ENTRIES)
            .apply()
    }

    internal fun filterEntriesForProfile(
        entries: List<AlertHistoryEntry>,
        profileId: String?,
    ): List<AlertHistoryEntry> {
        if (profileId.isNullOrBlank()) return emptyList()
        return entries.filter { it.profileId == profileId }
    }

    internal fun appendEntryForProfile(
        entries: List<AlertHistoryEntry>,
        newEntry: AlertHistoryEntry,
        maxPerProfile: Int = MAX_ENTRIES,
    ): List<AlertHistoryEntry> {
        if (newEntry.profileId.isBlank()) return entries
        val forProfile = (listOf(newEntry) + entries.filter { it.profileId == newEntry.profileId })
            .take(maxPerProfile)
        val otherProfiles = entries.filter { it.profileId != newEntry.profileId && it.profileId.isNotBlank() }
        return forProfile + otherProfiles
    }

    internal fun removeEntriesForProfile(
        entries: List<AlertHistoryEntry>,
        profileId: String,
    ): List<AlertHistoryEntry> =
        entries.filterNot { it.profileId == profileId || it.profileId.isBlank() }

    private fun loadAll(context: Context): List<AlertHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
            ?: return emptyList()
        return runCatching { json.decodeFromString<List<AlertHistoryEntry>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun saveAll(context: Context, entries: List<AlertHistoryEntry>) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (entries.isEmpty()) {
            editor.remove(KEY_ENTRIES)
        } else {
            editor.putString(KEY_ENTRIES, json.encodeToString(entries))
        }
        editor.apply()
    }
}
