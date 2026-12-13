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

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.akslabs.circletosearch.data.BitmapRepository
import com.akslabs.circletosearch.ui.CircleToSearchScreen
import com.akslabs.circletosearch.ui.theme.CircleToSearchTheme

class OverlayActivity : ComponentActivity() {
    
    private val screenshotBitmap = androidx.compose.runtime.mutableStateOf<android.graphics.Bitmap?>(null)
    private val searchModeOverride = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
    private var translateBridge: AssistantTranslateOverlayBridge? = null

    // Full-kill close: closeOverlay parks this task instead of finishing it
    // (finishing while front-most is what surfaced the launcher). But the parked
    // instance keeps its last rendered frame, so the next trigger resumed the
    // OLD capture for a frame before onNewIntent swapped it — a visible flash.
    // Once the close has fully hidden us (onStop), finish for real so the next
    // trigger starts from a fresh onCreate, whose first frame already carries
    // the new capture. Cancelled if we are re-triggered before it fires.
    private var killWhenHidden = false
    private val killHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val finishWhenHidden = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Share the app's Google Sans Flex typography with the embedded
        // translator module's own theme (its screens use TranslatorTheme).
        dev.davidv.translator.ui.theme.typographyOverride =
            com.akslabs.circletosearch.ui.theme.AppFlexTypography
        android.util.Log.d("CircleToSearch", "OverlayActivity onCreate")
        
        // Allow chrome://inspect attachment for diagnosing engine tabs (debug builds only)
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        }

        // Fresh cookie jar each session (Incognito-equivalent): Google cookies
        // accumulated across challenged/failed sessions may be trust-flagged,
        // which breaks Lens ("image not associated with your account") while a
        // clean Incognito profile loads the same URL fine.
        try {
            val cm = android.webkit.CookieManager.getInstance()
            // Bing phase guide §3.5: preserve Bing's consent cookies (BCP/MSCC)
            // so its banner doesn't reappear every session; everything else is
            // wiped exactly as before — Google's accumulated cookies stay gone.
            val consentCookies = cm.getCookie("https://www.bing.com/")
                ?.split(';')
                ?.map { it.trim() }
                ?.filter { it.startsWith("BCP=") || it.startsWith("MSCC=") }
                .orEmpty()
            cm.removeAllCookies { cm.flush() }
            consentCookies.forEach { pair ->
                cm.setCookie(
                    "https://www.bing.com/",
                    "$pair; Path=/; Max-Age=31536000; Secure",
                )
            }
            cm.flush()
            android.util.Log.d("LensDiag", "COOKIES_CLEARED (bing consent kept: ${consentCookies.size})")
        } catch (e: Exception) {
            android.util.Log.e("LensDiag", "cookie clear failed: $e")
        }
        
        // Ensure the activity can receive touches and focus properly
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        
        com.akslabs.circletosearch.AssistSessionService.registerOverlayActivity(this)

        loadScreenshot()
        updateOverride(intent)

        setContent {
            CircleToSearchTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    tonalElevation = 0.dp
                ) {
                    CircleToSearchScreen(
                        capturedScreenshot = screenshotBitmap.value,
                        searchModeOverride = searchModeOverride.value,
                        onClose = {
                            BitmapRepository.clear()
                            com.akslabs.circletosearch.utils.InstantOcrStore.clear()
                            com.akslabs.circletosearch.utils.InstantOcrStore.releaseEngine(this@OverlayActivity)
                            killWhenHidden = true
                            // Kill only the overlay: park this task behind the
                            // app in use (instant reveal, no launch animation),
                            // then verify what surfaced and repair to the seeded
                            // app if the stack beneath was wrong (see
                            // closeOverlay). Never finish — the parked task is
                            // reused via onNewIntent on the next trigger.
                            val svc = com.akslabs.circletosearch.CircleToSearchAccessibilityService.instance
                            if (svc != null) {
                                svc.closeOverlay(this@OverlayActivity)
                            } else {
                                // Accessibility service not running: we have no
                                // seeded target — park only, never finish.
                                moveTaskToBack(true)
                            }
                        }
                    )
                }
            }
        }

        // Activity-hosted translate overlay: reuses the exact same OverlayUI chrome the
        // accessibility path uses, hosted in this activity's window (no a11y permission
        // needed for the OCR/translation — only the window type differed).
        // NOTE: must be created AFTER setContent — setContent installs the ComposeView
        // via setContentView, which removes any previously added content views (including
        // the bridge's container), detaching the translate chrome from the window.
        translateBridge = AssistantTranslateOverlayBridge(this).also { it.start() }
        AssistantTranslateOverlay.attach(translateBridge!!)
    }


    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        android.util.Log.d("CircleToSearch", "OverlayActivity onNewIntent - Resetting state")
        setIntent(intent)

        // Re-triggered before the pending kill fired: this instance stays.
        killWhenHidden = false
        killHandler.removeCallbacks(finishWhenHidden)
        
        // IMMEDIATE NULLING to prevent flash of previous screen
        screenshotBitmap.value = null
        searchModeOverride.value = null
        
        loadScreenshot()
        updateOverride(intent)
    }

    private fun updateOverride(intent: android.content.Intent) {
        if (intent.hasExtra("EXTRA_SEARCH_MODE_OVERRIDE")) {
            searchModeOverride.value = intent.getBooleanExtra("EXTRA_SEARCH_MODE_OVERRIDE", false)
        } else {
            searchModeOverride.value = null
        }
    }

    private fun loadScreenshot() {
        val bitmap = BitmapRepository.getScreenshot()
        if (bitmap != null) {
            android.util.Log.d("CircleToSearch", "Bitmap loaded from Repository. Size: ${bitmap.width}x${bitmap.height}")
            screenshotBitmap.value = bitmap
        } else {
            android.util.Log.e("CircleToSearch", "No bitmap in Repository")
        }
    }
    
    override fun onStart() {
        super.onStart()
        // While Circle to Search is in front, park the bottom-edge long-press
        // triggers: they are TYPE_ACCESSIBILITY_OVERLAY windows that float above
        // this activity and their corner arcs overlap the bottom bar's outer
        // buttons, swallowing taps (the trigger is pointless while CTS is open).
        com.akslabs.circletosearch.CircleToSearchAccessibilityService.instance
            ?.setBottomEdgeHidden(true)
    }

    override fun onStop() {
        super.onStop()
        // Overlay left the foreground (closed or backgrounded): bring the triggers
        // back so they work again over regular apps.
        com.akslabs.circletosearch.CircleToSearchAccessibilityService.instance
            ?.setBottomEdgeHidden(false)

        // The close has fully hidden us: nobody can see the task end, so kill
        // the parked instance (a beat past the task transition) instead of
        // keeping it around — the next trigger then starts fresh instead of
        // flashing this session's capture. Removing a background task cannot
        // surface the launcher over the app just brought to front.
        if (killWhenHidden) {
            killWhenHidden = false
            killHandler.postDelayed(finishWhenHidden, KILL_AFTER_HIDE_DELAY_MS)
        }
    }

    override fun onResume() {
        super.onResume()
        // Belt-and-braces alongside onNewIntent: if we are visible again the
        // parked kill must never fire.
        killWhenHidden = false
        killHandler.removeCallbacks(finishWhenHidden)
    }

    override fun onDestroy() {
        super.onDestroy()
        killHandler.removeCallbacks(finishWhenHidden)
        translateBridge?.let {
            AssistantTranslateOverlay.detach(it)
            it.destroy()
        }
        translateBridge = null
        if (isFinishing) {
             com.akslabs.circletosearch.data.BitmapRepository.clear()
             com.akslabs.circletosearch.utils.InstantOcrStore.clear()
             com.akslabs.circletosearch.utils.InstantOcrStore.releaseEngine(this)
             com.akslabs.circletosearch.utils.StorageUtils.clearAppCache(this)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The system is short on memory: drop the OCR engine rather than wait for
        // lmkd to kill the whole process (and the launcher with it).
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            com.akslabs.circletosearch.utils.InstantOcrStore.releaseEngine(this)
        }
    }

    companion object {
        /** Grace after being hidden before the parked task is finished, so the
         *  kill never lands mid task-transition. */
        private const val KILL_AFTER_HIDE_DELAY_MS = 500L
    }
}
