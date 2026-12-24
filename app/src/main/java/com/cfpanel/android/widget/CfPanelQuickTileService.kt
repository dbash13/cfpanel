package com.cfpanel.android.widget

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cfpanel.android.MainActivity

/**
 * Android Quick Settings Tile that opens CF Panel directly into the Incident / Panic Sheet
 * for rapid Under Attack Mode and Cache Purge access.
 */
class CfPanelQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_INCIDENT
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pendingIntent)
    }

    companion object {
        const val ACTION_OPEN_INCIDENT = "com.cfpanel.android.ACTION_OPEN_INCIDENT"
    }
}
