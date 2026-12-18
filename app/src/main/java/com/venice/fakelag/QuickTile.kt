package com.venice.fakelag

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class QuickTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = if (LagVpnService.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        LagVpnService.instance?.trigger()
        qsTile?.apply { state = Tile.STATE_ACTIVE; updateTile() }
    }
}
