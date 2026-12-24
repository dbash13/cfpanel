package com.cfpanel.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.Constraints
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
    val profileName: String,
    val zonesCount: Int,
    val tunnelsHealthy: Int,
    val tunnelsTotal: Int,
    val wafBlocked1h: Long,
    val updatedAtEpochMs: Long,
)

object CfPanelWidgetSnapshotStore {
    private const val PREFS_NAME = "cfpanel_widget_snapshot"
    private const val KEY_PROFILE = "profile_name"
    private const val KEY_ZONES = "zones_count"
    private const val KEY_TUNNELS_HEALTHY = "tunnels_healthy"
    private const val KEY_TUNNELS_TOTAL = "tunnels_total"
    private const val KEY_WAF_1H = "waf_blocked_1h"
    private const val KEY_UPDATED_AT = "updated_at_ms"

    fun save(context: Context, snapshot: WidgetStatusSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE, snapshot.profileName)
            .putInt(KEY_ZONES, snapshot.zonesCount)
            .putInt(KEY_TUNNELS_HEALTHY, snapshot.tunnelsHealthy)
            .putInt(KEY_TUNNELS_TOTAL, snapshot.tunnelsTotal)
            .putLong(KEY_WAF_1H, snapshot.wafBlocked1h)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAtEpochMs)
            .apply()
    }

    fun load(context: Context): WidgetStatusSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = prefs.getLong(KEY_UPDATED_AT, 0L)
        if (updated == 0L) return null
        return WidgetStatusSnapshot(
            profileName = prefs.getString(KEY_PROFILE, "Primary").orEmpty(),
            zonesCount = prefs.getInt(KEY_ZONES, 0),
            tunnelsHealthy = prefs.getInt(KEY_TUNNELS_HEALTHY, 0),
            tunnelsTotal = prefs.getInt(KEY_TUNNELS_TOTAL, 0),
            wafBlocked1h = prefs.getLong(KEY_WAF_1H, 0L),
            updatedAtEpochMs = updated,
        )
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

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val request = OneTimeWorkRequestBuilder<MonitoringAlertWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.cfpanel.android.widget.ACTION_REFRESH_WIDGET"

        fun hasActiveWidgets(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CfPanelStatusWidgetProvider::class.java)
            return manager.getAppWidgetIds(component).isNotEmpty()
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CfPanelStatusWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { id -> updateWidget(context, manager, id) }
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

            val refreshIntent = Intent(context, CfPanelStatusWidgetProvider::class.java).apply {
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
