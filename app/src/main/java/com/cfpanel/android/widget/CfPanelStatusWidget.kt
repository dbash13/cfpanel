package com.cfpanel.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.cfpanel.android.MainActivity
import com.cfpanel.android.R
import com.cfpanel.android.core.security.MonitoringAlertWorker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WidgetStatusSnapshot(
    val profileId: String = "",
    val profileName: String,
    val zonesCount: Int,
    val tunnelsHealthy: Int,
    val tunnelsTotal: Int,
    val wafBlocked1h: Long,
    val updatedAtEpochMs: Long,
)

object CfPanelWidgetSnapshotStore {
    private const val PREFS_NAME = "cfpanel_widget_snapshot"
    private const val KEY_PROFILE_ID = "profile_id"
    private const val KEY_PROFILE = "profile_name"
    private const val KEY_ZONES = "zones_count"
    private const val KEY_TUNNELS_HEALTHY = "tunnels_healthy"
    private const val KEY_TUNNELS_TOTAL = "tunnels_total"
    private const val KEY_WAF_1H = "waf_blocked_1h"
    private const val KEY_UPDATED_AT = "updated_at_ms"
    private const val KEY_LAST_REFRESH_TRIGGER_MS = "last_refresh_trigger_ms"

    @Synchronized
    fun save(context: Context, snapshot: WidgetStatusSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE_ID, snapshot.profileId)
            .putString(KEY_PROFILE, snapshot.profileName)
            .putInt(KEY_ZONES, snapshot.zonesCount)
            .putInt(KEY_TUNNELS_HEALTHY, snapshot.tunnelsHealthy)
            .putInt(KEY_TUNNELS_TOTAL, snapshot.tunnelsTotal)
            .putLong(KEY_WAF_1H, snapshot.wafBlocked1h)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAtEpochMs)
            .apply()
    }

    @Synchronized
    fun load(context: Context): WidgetStatusSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = prefs.getLong(KEY_UPDATED_AT, 0L)
        if (updated == 0L) return null
        return WidgetStatusSnapshot(
            profileId = prefs.getString(KEY_PROFILE_ID, "").orEmpty(),
            profileName = prefs.getString(KEY_PROFILE, "Primary").orEmpty(),
            zonesCount = prefs.getInt(KEY_ZONES, 0),
            tunnelsHealthy = prefs.getInt(KEY_TUNNELS_HEALTHY, 0),
            tunnelsTotal = prefs.getInt(KEY_TUNNELS_TOTAL, 0),
            wafBlocked1h = prefs.getLong(KEY_WAF_1H, 0L),
            updatedAtEpochMs = updated,
        )
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PROFILE_ID)
            .remove(KEY_PROFILE)
            .remove(KEY_ZONES)
            .remove(KEY_TUNNELS_HEALTHY)
            .remove(KEY_TUNNELS_TOTAL)
            .remove(KEY_WAF_1H)
            .remove(KEY_UPDATED_AT)
            .remove(KEY_LAST_REFRESH_TRIGGER_MS)
            .apply()
    }

    @Synchronized
    fun tryAcquireRefreshWindow(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        cooldownMs: Long = CfPanelWidgetRefreshReceiver.MIN_REFRESH_COOLDOWN_MS,
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastTriggerMs = prefs.getLong(KEY_LAST_REFRESH_TRIGGER_MS, 0L)
        if (!shouldAllowRefresh(lastTriggerMs, nowMs, cooldownMs)) {
            return false
        }
        prefs.edit().putLong(KEY_LAST_REFRESH_TRIGGER_MS, nowMs).apply()
        return true
    }

    internal fun shouldAllowRefresh(
        lastTriggerMs: Long,
        nowMs: Long,
        cooldownMs: Long,
    ): Boolean = lastTriggerMs <= 0L || nowMs < lastTriggerMs || (nowMs - lastTriggerMs) >= cooldownMs
}

class CfPanelWidgetRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != CfPanelStatusWidgetProvider.ACTION_REFRESH_WIDGET) return
        if (!CfPanelWidgetSnapshotStore.tryAcquireRefreshWindow(context)) return
        CfPanelStatusWidgetProvider.enqueueWidgetRefresh(context, replaceExisting = false)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "cfpanel_widget_refresh"
        const val MIN_REFRESH_COOLDOWN_MS = 30_000L
    }
}

class CfPanelStatusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.cfpanel.android.widget.ACTION_REFRESH_WIDGET"

        fun hasActiveWidgets(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            val component = ComponentName(context, CfPanelStatusWidgetProvider::class.java)
            return manager.getAppWidgetIds(component).isNotEmpty()
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, CfPanelStatusWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { id -> updateWidget(context, manager, id) }
        }

        fun enqueueWidgetRefresh(context: Context, replaceExisting: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<MonitoringAlertWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                CfPanelWidgetRefreshReceiver.UNIQUE_WORK_NAME,
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelWidgetRefresh(context: Context) {
            WorkManager.getInstance(context)
                .cancelUniqueWork(CfPanelWidgetRefreshReceiver.UNIQUE_WORK_NAME)
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_cfpanel_status)
            val snapshot = CfPanelWidgetSnapshotStore.load(context)

            if (snapshot == null) {
                views.setTextViewText(R.id.widget_profile_name, context.getString(R.string.app_name))
                views.setTextViewText(R.id.widget_zones_value, "--")
                views.setTextViewText(R.id.widget_tunnels_value, "--")
                views.setTextViewText(R.id.widget_waf_value, "--")
                views.setTextViewText(R.id.widget_updated_at, context.getString(R.string.widget_tap_to_sync))
            } else {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault())
                    .format(Date(snapshot.updatedAtEpochMs))
                views.setTextViewText(R.id.widget_profile_name, snapshot.profileName)
                views.setTextViewText(R.id.widget_zones_value, snapshot.zonesCount.toString())
                val tunnelsLabel = if (snapshot.tunnelsTotal > 0) {
                    "${snapshot.tunnelsHealthy}/${snapshot.tunnelsTotal}"
                } else {
                    "0"
                }
                views.setTextViewText(R.id.widget_tunnels_value, tunnelsLabel)
                views.setTextViewText(R.id.widget_waf_value, snapshot.wafBlocked1h.toString())
                views.setTextViewText(
                    R.id.widget_updated_at,
                    context.getString(R.string.widget_updated_label, timeStr),
                )
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPending = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPending)

            val refreshIntent = Intent(context, CfPanelWidgetRefreshReceiver::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
