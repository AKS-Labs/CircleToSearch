/*
 * Copyright (C) 2025 AKS-Labs
 */

package com.akslabs.circletosearch

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.widget.Toast

/**
 * A transparent activity launched from the Quick Settings tiles.
 * Launching an activity from TileService automatically collapses the notification shade.
 *
 * The [EXTRA_TILE_MODE] extra selects what the tile does:
 *  - "cts" (default): capture the current screen and open Circle to Search.
 *  - "translate": capture the current screen and run the translator overlay on it
 *    (the overlay bottom bar's Translate short-press behavior).
 *  - "screen_translate": capture the current screen and run the live screen
 *    translate over the interactive screen (tap-through, the long-press behavior).
 *  - "camera": deep-link straight into the module's live camera — the overlay
 *    bottom bar's Camera path (no accessibility required).
 */
class TileTriggerActivity : Activity() {

    private val tileMode: String
        get() = intent?.getStringExtra(EXTRA_TILE_MODE) ?: "cts"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Hide from recents and UI
        // Theme is set in manifest (Translucent/Transparent)

        // Disable window animations for this activity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        android.util.Log.d("CircleToSearchTile", "TileTriggerActivity started (mode=$tileMode)")

        // Wait 500ms for the quick settings panel to collapse cleanly across all Android OEM skins (OneUI, MIUI/HyperOS, ColorOS)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            when (tileMode) {
                MODE_TRANSLATE, MODE_SCREEN_TRANSLATE -> {
                    val service = CircleToSearchAccessibilityService.instance
                    if (service == null) {
                        Toast.makeText(this, getString(R.string.toast_enable_accessibility_tile), Toast.LENGTH_LONG).show()
                    } else {
                        // Capture the current screen through the accessibility
                        // service, then hand it to the requested translate flow.
                        // BOTH flows go through the a11y service's translator
                        // bridge — the activity-hosted AssistantTranslateOverlay
                        // is only attached while the CTS overlay session is open,
                        // which is never the case for a tile.
                        service.captureScreenThen { bmp ->
                            runOnUiThread {
                                val tapToCopy = tileMode == MODE_TRANSLATE
                                val started = service.translateCapturedScreen(
                                    bmp,
                                    if (tapToCopy) 150L else 400L,
                                    null,
                                    tapToCopy,
                                )
                                if (!started) {
                                    Toast.makeText(
                                        this,
                                        getString(R.string.toast_translate_unavailable),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    }
                }
                MODE_CAMERA -> {
                    // Camera tile: deep-link straight into the module's live camera
                    // (the overlay bottom bar's Camera path with camera permission
                    // already granted). Any lingering translator overlay windows are
                    // closed first when accessibility is up.
                    CircleToSearchAccessibilityService.instance?.closeTranslateOverlay()
                    val cameraIntent = android.content.Intent(this, dev.davidv.translator.MainActivity::class.java)
                        .putExtra(dev.davidv.translator.MainActivity.EXTRA_OPEN_LIVE_CAMERA, true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching {
                        startActivity(cameraIntent)
                    }.onFailure {
                        Toast.makeText(this, getString(R.string.toast_translate_unavailable), Toast.LENGTH_SHORT).show()
                    }
                }
                else -> CircleToSearchAccessibilityService.triggerCapture()
            }
            finish()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }, 500L)
    }

    companion object {
        const val EXTRA_TILE_MODE = "tile_mode"

        const val MODE_TRANSLATE = "translate"
        const val MODE_SCREEN_TRANSLATE = "screen_translate"
        const val MODE_CAMERA = "camera"
    }
}
