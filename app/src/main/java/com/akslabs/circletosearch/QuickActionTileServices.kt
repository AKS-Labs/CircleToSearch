/*
 *
 *  * Copyright (C) 2025 AKS-Labs (original author)
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.akslabs.circletosearch

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * Quick Settings tiles that invoke the overlay bottom bar's actions from
 * anywhere: Translate (captured translate), Screen Translate (live screen over
 * the interactive display) and Camera (the module's live camera). Each tile
 * launches [TileTriggerActivity] with its mode extra — the activity waits for
 * the shade to collapse, then dispatches (see its mode table).
 *
 * These three replace the OCR-translation module's own tiles, which were
 * removed along with the module's separate popup/capture entry points.
 */
private fun TileService.launchTileTriggerActivity(mode: String) {
    val intent = Intent(this, TileTriggerActivity::class.java)
        .putExtra(TileTriggerActivity.EXTRA_TILE_MODE, mode)
    // The PendingIntent overload exists only from API 34; below that the Intent
    // overload is the only way to launch, though the API-34 stubs mark it
    // deprecated — hence the explicit lint suppression on that branch.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pi = PendingIntent.getActivity(
            this,
            mode.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pi)
    } else {
        @SuppressLint("StartActivityAndCollapseDeprecated")
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}

/** Translate tile: captures the current screen and runs the translator overlay. */
class TranslateTileService : TileService() {
    override fun onClick() {
        super.onClick()
        launchTileTriggerActivity(TileTriggerActivity.MODE_TRANSLATE)
    }
}

/** Screen Translate tile: captures the screen and runs the live screen translate. */
class ScreenTranslateTileService : TileService() {
    override fun onClick() {
        super.onClick()
        launchTileTriggerActivity(TileTriggerActivity.MODE_SCREEN_TRANSLATE)
    }
}

/** Camera tile: deep-links straight into the module's live camera. */
class CameraTileService : TileService() {
    override fun onClick() {
        super.onClick()
        launchTileTriggerActivity(TileTriggerActivity.MODE_CAMERA)
    }
}
