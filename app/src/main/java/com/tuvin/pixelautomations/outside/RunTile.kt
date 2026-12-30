package com.tuvin.pixelautomations.outside

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.engine.launchCatching
import com.tuvin.pixelautomations.setup.t

/**
 * The tile in Quick Settings. It runs the one shortcut that was chosen for it. Of that it shows only the name and the symbol, because it can also be
 * seen on a locked phone.
 */
class RunTile : TileService() {
    /** Android asks after a tap, or when [Outside] says that something has changed. */
    override fun onStartListening() {
        Engine.scope.launchCatching {
            val face = Outside.onTile(this)
            val tile = qsTile ?: return@launchCatching
            tile.label = face?.name ?: t("Choose a shortcut")
            tile.icon = face?.icon ?: Icon.createWithResource(this, R.drawable.ic_automation)
            tile.state = Tile.STATE_INACTIVE // a grey one can be tapped, too: it isn't something that is on
            tile.updateTile()
        }
    }

    /** It is right before anybody looks. */
    override fun onTileAdded() {
        Outside.placed(this, true)
        onStartListening()
    }

    override fun onClick() {
        // Anybody could hold a locked phone.
        if (isLocked) unlockAndRun(::open) else open()
    }

    /** Through an activity, as an icon does it: only then may the run open an app or use the camera. */
    private fun open() {
        Engine.scope.launchCatching {
            startActivityAndCollapse(Outside.onTile(this)?.let { RunActivity.byTile(this, it.id) } ?: Notifications.openApp(this))
        }
    }

    override fun onTileRemoved() = Outside.placed(this, false)
}
