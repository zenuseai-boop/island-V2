package com.apex.island

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: tap to open the clipboard drawer. */
class ClipTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; label = "Clipboard"; updateTile() }
    }

    override fun onClick() {
        val isl = IslandService.inst?.island
        if (isl != null) isl.openClipboard()
        else runCatching {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
