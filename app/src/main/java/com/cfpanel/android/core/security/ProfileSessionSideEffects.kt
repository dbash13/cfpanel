package com.cfpanel.android.core.security

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.cfpanel.android.widget.CfPanelStatusWidgetProvider
import com.cfpanel.android.widget.CfPanelWidgetSnapshotStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface ProfileSessionSideEffects {
    fun onProfileSelected(profileId: String)
    fun onProfileDeleted(profileId: String, hasRemainingProfiles: Boolean)
}

@Singleton
class AndroidProfileSessionSideEffects @Inject constructor(
    @ApplicationContext private val context: Context,
) : ProfileSessionSideEffects {

    override fun onProfileSelected(profileId: String) {
        CfPanelWidgetSnapshotStore.clear(context)
        CfPanelStatusWidgetProvider.updateAllWidgets(context)
        NotificationManagerCompat.from(context).cancelAll()
        if (CfPanelStatusWidgetProvider.hasActiveWidgets(context)) {
            CfPanelStatusWidgetProvider.enqueueWidgetRefresh(context, replaceExisting = true)
        }
    }

    override fun onProfileDeleted(profileId: String, hasRemainingProfiles: Boolean) {
        AlertHistoryStore.clearForProfile(context, profileId)
        AlertStateStore.clearForProfile(context, profileId)
        NotificationManagerCompat.from(context).cancelAll()
        CfPanelWidgetSnapshotStore.clear(context)
        CfPanelStatusWidgetProvider.updateAllWidgets(context)
        if (!hasRemainingProfiles) {
            MonitoringAlertScheduler.cancel(context)
            CfPanelStatusWidgetProvider.cancelWidgetRefresh(context)
        } else if (CfPanelStatusWidgetProvider.hasActiveWidgets(context)) {
            CfPanelStatusWidgetProvider.enqueueWidgetRefresh(context, replaceExisting = true)
        }
    }
}
