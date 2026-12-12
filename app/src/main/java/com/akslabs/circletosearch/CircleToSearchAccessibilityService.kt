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

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.animation.ValueAnimator
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.Matrix
import androidx.core.graphics.drawable.toBitmap
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import com.akslabs.circletosearch.R
import com.akslabs.circletosearch.data.ActionType
import com.akslabs.circletosearch.data.BitmapRepository
import com.akslabs.circletosearch.data.GestureType
import com.akslabs.circletosearch.data.OverlayConfigurationManager
import com.akslabs.circletosearch.data.OverlaySegment
import com.akslabs.circletosearch.utils.ImageUtils
import com.akslabs.circletosearch.utils.InstantOcrScanner
import com.akslabs.circletosearch.utils.InstantOcrStore
import com.akslabs.circletosearch.utils.UIPreferences
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Corner radius for pinned stickers: never smaller than 16dp, and proportional
 * to the sticker size (12.7% of the short side) so enlarged stickers keep a
 * visually equivalent roundness instead of reading as square.
 */
private fun stickerCornerRadius(width: Int, height: Int, density: Float): Float =
    maxOf(16f * density, minOf(width, height) * 0.127f)

// --- Hardware button trigger prefs (all in app_prefs, default off) ---
// NOTE: only volume keys can be observed — the power key is intercepted by the
// system before any app or accessibility service sees it, so power-based
// triggers (double power, power + volume) are not possible and are not offered.
private const val KEY_TRIGGER_DOUBLE_VOL_UP = "trigger_double_vol_up"

/** Opacity of the floating bubble while it is docked (half hidden behind a screen edge). */
private const val DOCKED_BUBBLE_ALPHA = 0.45f
private const val KEY_TRIGGER_DOUBLE_VOL_DOWN = "trigger_double_vol_down"
private const val KEY_TRIGGER_LONG_VOL_UP = "trigger_long_vol_up"
private const val KEY_TRIGGER_LONG_VOL_DOWN = "trigger_long_vol_down"
private const val KEY_TRIGGER_VOL_UP_DOWN = "trigger_vol_up_down"

// Two presses of a single button within this window count as a double-tap.
// Reference remapper apps (Button Mapper & friends) default to ~400-450ms
// with a tunable range; 350ms made detection feel flaky for slower taps.
private const val KEY_DOUBLE_TAP_MS = 450L
// After a trigger fires, ignore presses for this long so one gesture can't
// fire twice (e.g. the second tap of a double-tap counting again later)
private const val KEY_TRIGGER_COOLDOWN_MS = 900L
// Holding a volume key counts as long-press after this many ms
private const val KEY_VOL_LONG_PRESS_MS = 600L

// Shape variants for the bottom-edge long-press overlays.
private enum class BottomEdgeShape { ARC_LEFT, ARC_RIGHT, SEMICIRCLE }

class CircleToSearchAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private val overlayViews = mutableListOf<View>() // Track all added segment views
    private var statusBarView: View? = null // Dedicated status-bar double-tap strip (independent of segments)
    private val bottomEdgeViews = mutableListOf<BottomEdgeOverlayView>() // Track bottom-edge corner/mid overlays
    private val notchViews = mutableListOf<View>() // One overlay per display-cutout rect (notch double-tap, off by default)
    private var bottomEdgeHidden = false // Suppressed while Circle to Search is in front
    private val executor: Executor = Executors.newSingleThreadExecutor()
    private lateinit var configManager: OverlayConfigurationManager

    private var translatorBridge: TranslatorOverlayBridge? = null
    
    // Bubble related - Keeping existing logic but refactoring slightly if needed
    // For now, keeping bubble separate as requested in prompt "statusbar overlay customization... but it should work normally like now"
    // The prompt asks to disable statusbar overlay in landscape but keep it working normally.
    
    private var bubbleView: View? = null
    private val prefs by lazy { getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    private val overlayPrefs by lazy { getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE) } // Watch overlay prefs too
    
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "bubble_enabled") {
            updateBubbleState()
        }
        if (key == "trigger_double_tap_notch" || key == "notch_gesture" || key == "notch_preview") {
            updateNotchOverlay()
        }
    }
    
    private val overlayPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        // On any overlay config change, rebuild the overlay
        updateOverlay()
        updateBottomEdgeOverlays()
        updateStatusBarOverlay()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        configManager = OverlayConfigurationManager(this)
        
        // node info from other windows without touching AndroidManifest.xml.
        // Also enable enhanced web accessibility for better WebView coverage.
        val info = serviceInfo
        info.flags = info.flags or 
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_ENHANCED_WEB_ACCESSIBILITY or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
            // Route volume/power keys through onKeyEvent so hardware triggers work
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        serviceInfo = info
        
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        overlayPrefs.registerOnSharedPreferenceChangeListener(overlayPrefsListener)

        val wm = windowManager
        if (wm != null) {
            runCatching {
                TranslatorOverlayBridge(this, wm).also {
                    translatorBridge = it
                    it.start()
                }
            }.onFailure {
                android.util.Log.e("CircleToSearch", "Translator overlay bridge failed to start", it)
                translatorBridge = null
            }
        }

        updateBubbleState()
        updateOverlay()
        updateBottomEdgeOverlays()
        updateStatusBarOverlay()
        updateNotchOverlay()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOverlay()
        updateBottomEdgeOverlays()
        updateStatusBarOverlay()
        updateNotchOverlay()
    }

    private fun updateBubbleState() {
        if (prefs.getBoolean("bubble_enabled", false)) {
            showBubble()
        } else {
            hideBubble()
        }
    }

    private fun showBubble() {
        if (bubbleView != null) return // Already shown

        val params = WindowManager.LayoutParams(
            100, 100,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        // Start docked at the left edge: half the bubble hidden, dimmed — it only
        // takes half its footprint of visible screen space while at rest.
        params.x = -(params.width / 2)
        params.y = 200

        bubbleView = View(this).apply {
            setBackgroundResource(R.mipmap.ic_launcher)
            elevation = 10f
            alpha = DOCKED_BUBBLE_ALPHA

            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var dragged = false
            var screenW = 0
            var screenH = 0
            var dockAnimator: ValueAnimator? = null

            fun screenBounds(): Pair<Int, Int> {
                val dm = resources.displayMetrics
                val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    windowManager?.maximumWindowMetrics?.bounds
                } else {
                    null
                }
                return (bounds?.width() ?: dm.widthPixels) to (bounds?.height() ?: dm.heightPixels)
            }

            fun updateLayout() {
                runCatching { windowManager?.updateViewLayout(this, params) }
            }

            // Slide to the nearest side edge, half hidden behind it, dimmed.
            fun dockToNearestEdge(animate: Boolean) {
                if (screenW <= 0) {
                    val (w, h) = screenBounds()
                    screenW = w
                    screenH = h
                }
                val half = params.width / 2
                val targetX = if (params.x + params.width / 2 < screenW / 2) -half else screenW - half
                val targetY = params.y.coerceIn(0, (screenH - params.height).coerceAtLeast(0))
                alpha = DOCKED_BUBBLE_ALPHA
                dockAnimator?.cancel()
                if (!animate || (params.x == targetX && params.y == targetY)) {
                    params.x = targetX
                    params.y = targetY
                    updateLayout()
                    return
                }
                val startX = params.x
                val startY = params.y
                dockAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 180
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        params.x = (startX + (targetX - startX) * it.animatedFraction).toInt()
                        params.y = (startY + (targetY - startY) * it.animatedFraction).toInt()
                        updateLayout()
                    }
                    start()
                }
            }

            @SuppressLint("ClickableViewAccessibility")
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dockAnimator?.cancel()
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        dragged = false
                        val (w, h) = screenBounds()
                        screenW = w
                        screenH = h
                        alpha = 1f
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (!dragged && (Math.abs(dx) >= 10 || Math.abs(dy) >= 10)) dragged = true
                        val half = params.width / 2
                        params.x = (initialX + dx.toInt()).coerceIn(-half, screenW - half)
                        params.y = (initialY + dy.toInt())
                            .coerceIn(0, (screenH - params.height).coerceAtLeast(0))
                        updateLayout()
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            performCapture()
                        }
                        // Never leave it floating mid-screen: after every release it
                        // ends up docked at the nearest side edge (half hidden, dimmed).
                        dockToNearestEdge(animate = true)
                        true
                    }
                    else -> false
                }
            }
        }

        try {
            windowManager?.addView(bubbleView, params)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun hideBubble() {
        if (bubbleView != null) {
            try {
                windowManager?.removeView(bubbleView)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            bubbleView = null
        }
    }

    /** Force a rebuild/redraw from the latest saved config (called by the settings UI). */
    fun refreshOverlays() {
        if (!::configManager.isInitialized) return
        updateOverlay()
        updateBottomEdgeOverlays()
        updateStatusBarOverlay()
        updateNotchOverlay()
    }

    private fun statusBarPrimaryColor(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getColor(android.R.color.system_accent1_500)
        } else {
            Color.parseColor("#FF6200EE") // Default Material Primary
        }

    /**
     * Dedicated, always-on status-bar double-tap strip (Circle to Search),
     * configured from the home screen's status-bar section. Fully independent
     * from the user-defined Custom overlay segments: neither its existence nor
     * its visibility is affected by OverlayConfig.segments or the "Show overlay"
     * switch, and vice versa. Transparent while running; tinted only while the
     * home dropdown preview is open.
     */
    private fun updateStatusBarOverlay() {
        val wm = windowManager ?: return
        if (!::configManager.isInitialized) return
        val cfg = configManager.getStatusBarConfig()

        // Landscape gate: the Custom overlay screen's "Landscape Mode" switch
        // (OverlayConfig.isEnabledInLandscape) disables every overlay in
        // landscape when off; an open home preview still shows the strip so it
        // can be adjusted on-device.
        val landscapeBlocked =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                !configManager.getConfig().isEnabledInLandscape && !cfg.previewVisible

        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        val width = if (cfg.widthPx > 0) cfg.widthPx else screenWidth
        val height = if (cfg.heightPx > 0) cfg.heightPx else (24 * density).toInt()
        val yOffset = (3 * density).toInt() + cfg.yOffsetPx
        fun buildSegment() = OverlaySegment(
            width = width,
            height = height,
            xOffset = 0,
            yOffset = cfg.yOffsetPx,
            gestures = mutableMapOf(GestureType.DOUBLE_TAP to ActionType.CTS_AUTO)
        )

        if ((!cfg.isEnabled && !cfg.previewVisible) || landscapeBlocked) {
            statusBarView?.let { view ->
                try { wm.removeView(view) } catch (_: Exception) {}
            }
            statusBarView = null
            return
        }

        val existing = statusBarView
        if (existing != null) {
            val params = existing.layoutParams as WindowManager.LayoutParams
            var changed = false
            if (params.width != width) { params.width = width; changed = true }
            if (params.height != height) { params.height = height; changed = true }
            if (params.y != yOffset) { params.y = yOffset; changed = true }
            if (changed) {
                try { wm.updateViewLayout(existing, params) } catch (_: Exception) {}
                // Re-attach so the full-width smart-swipe check uses the new width.
                attachTouchListener(existing, buildSegment(), 0)
            }
            applyStatusBarTint(existing, cfg.previewVisible)
            return
        }
        val view = View(this)
        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = yOffset
        attachTouchListener(view, buildSegment(), 0)
        applyStatusBarTint(view, cfg.previewVisible)
        try {
            wm.addView(view, params)
            statusBarView = view
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyStatusBarTint(view: View, tinted: Boolean) {
        if (tinted) {
            val drawable = GradientDrawable().apply {
                setColor(statusBarPrimaryColor())
                cornerRadius = 3 * resources.displayMetrics.density
            }
            view.background = drawable
        } else {
            view.background = null
            view.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    /**
     * Double-tap-the-notch trigger (off by default). The OS reports every display
     * cutout with a screen-space bounding rect (DisplayCutout.getBoundingRects), which
     * gives the notch's exact position and side — no guessing. One small touchable
     * overlay per cutout rect reuses the status-strip touch contract: double-tap
     * launches Circle to Search, while single taps / long-presses / drags on the
     * strip are forwarded to the system UI beneath. Devices without a cutout simply
     * have nothing to attach (the system returns no rects).
     */
    private fun notchTriggerEnabled(): Boolean =
        prefs.getBoolean("trigger_double_tap_notch", false)

    /** Display cutout rects + side classification, reported by the OS. */
    private fun notchCutoutRects(): List<Pair<android.graphics.Rect, String>> {
        val wm = windowManager ?: return emptyList()
        val screenBounds = android.graphics.Rect()
        val cutout: android.view.DisplayCutout?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.maximumWindowMetrics
            screenBounds.set(metrics.bounds)
            cutout = metrics.windowInsets.displayCutout
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val display = wm.defaultDisplay ?: return emptyList()
            val real = android.util.DisplayMetrics()
            display.getRealMetrics(real)
            screenBounds.set(0, 0, real.widthPixels, real.heightPixels)
            cutout = display.cutout
        } else {
            return emptyList()
        }
        val rects = cutout?.boundingRects ?: return emptyList()
        val half = screenBounds.width() / 2f
        return rects.map { rect ->
            val side = when {
                rect.top <= 0 && rect.width() >= screenBounds.width() -> "top-wide"
                rect.top <= 0 && rect.left <= 0 && rect.centerX() < half -> "top-left"
                rect.top <= 0 && rect.right >= screenBounds.width() && rect.centerX() > half -> "top-right"
                rect.top <= 0 -> "top-center"
                rect.left <= 0 -> "left"
                rect.right >= screenBounds.width() -> "right"
                rect.bottom >= screenBounds.height() -> "bottom"
                else -> "floating"
            }
            android.graphics.Rect(rect) to side
        }
    }

    private fun updateNotchOverlay() {
        val wm = windowManager ?: return
        notchViews.forEach { view ->
            try { wm.removeView(view) } catch (_: Exception) {}
        }
        notchViews.clear()
        val preview = prefs.getBoolean("notch_preview", false)
        if (!notchTriggerEnabled() && !preview) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return

        val expand = (6 * resources.displayMetrics.density).toInt()
        val cutouts = notchCutoutRects()
        if (cutouts.isEmpty()) {
            android.util.Log.d("CTS_Notch", "no display cutouts reported — notch trigger idle")
            return
        }
        // Selected gesture → action mapping (double tap default; long press fires via
        // onLongPress, triple tap via the tap counter in the strip's touch listener).
        val gestures = when (prefs.getString("notch_gesture", "double_tap")) {
            "long_press" -> mutableMapOf(GestureType.LONG_PRESS to ActionType.CTS_AUTO)
            "triple_tap" -> mutableMapOf(GestureType.TRIPLE_TAP to ActionType.CTS_AUTO)
            else -> mutableMapOf(GestureType.DOUBLE_TAP to ActionType.CTS_AUTO)
        }
        cutouts.forEach { (rect, side) ->
            android.util.Log.d("CTS_Notch", "notch $side at $rect")
            val view = View(this)
            val params = WindowManager.LayoutParams(
                rect.width() + expand * 2,
                rect.height() + expand * 2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = rect.left - expand
            params.y = rect.top - expand
            val segment = OverlaySegment(
                width = params.width,
                height = params.height,
                xOffset = params.x,
                yOffset = params.y,
                gestures = gestures,
            )
            try {
                wm.addView(view, params)
                notchViews.add(view)
                attachTouchListener(view, segment, -1)
                applyStatusBarTint(view, preview)
            } catch (e: Exception) {
                e.printStackTrace()
                notchViews.remove(view)
            }
        }
    }

    private fun updateOverlay() {
        val config = configManager.getConfig()

        // Keep strips alive while their settings dropdown is open (preview), even
        // when the master switch is off, and tint them so slider adjustments are
        // visible live (normal running strips are fully transparent).
        val previewing = config.previewVisible
        // "Show overlay" or an open segment preview forces the strips to exist and
        // tint — including in landscape, so position can be adjusted on-device.
        val forceShow = config.isVisible || previewing
        if (!config.isEnabled && !forceShow) {
            overlayViews.forEach { 
                try { windowManager?.removeView(it) } catch(e: Exception) {} 
            }
            overlayViews.clear()
            return
        }

        // --- Resolution of Colors ---
        val primaryColor = statusBarPrimaryColor()
        
        // Landscape check
        val currentOrientation = resources.configuration.orientation
        if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE && !config.isEnabledInLandscape && !forceShow) {
             overlayViews.forEach { 
                try { windowManager?.removeView(it) } catch(e: Exception) {} 
            }
            overlayViews.clear()
            return
        }

        // --- OPTIMIZATION: Diff Update to prevent flashing ---
        // If the number of segments matches, we try to update existing views' LayoutParams
        // If not, we rebuild.
        
        if (overlayViews.size == config.segments.size) {
            // Update mode
            config.segments.forEachIndexed { index, segment ->
                val view = overlayViews[index]
                val params = view.layoutParams as WindowManager.LayoutParams
                
                // Update params
                var changed = false
                if (params.width != segment.width) { params.width = segment.width; changed = true }
                if (params.height != segment.height) { params.height = segment.height; changed = true }
                if (params.x != segment.xOffset) { params.x = segment.xOffset; changed = true }
                // Keep strips that sit at the very top (status-bar trigger) 3dp below the edge.
                val targetY = segment.yOffset +
                        if (segment.yOffset == 0) (3 * resources.displayMetrics.density).toInt() else 0
                if (params.y != targetY) { params.y = targetY; changed = true }
                
                if (changed) {
                    try {
                        windowManager?.updateViewLayout(view, params)
                    } catch (e: Exception) {
                        // Fallback implies view might be detached, shouldn't happen commonly
                    }
                }
                
                // Update Color (Debug / dropdown preview)
                if (config.isVisible || previewing) {
                    val drawable = GradientDrawable().apply {
                        setColor(primaryColor)
                        cornerRadius = 6 * resources.displayMetrics.density
                    }
                    view.background = drawable
                    view.elevation = 0f
                } else {
                    view.background = null
                    view.setBackgroundColor(Color.TRANSPARENT)
                    view.elevation = 0f
                }
                
                // Update gesture listener
                // Since we created the detector in the loop, we can't easily "update" its inner logic if it closes over the *old* segment.
                // WE MUST re-attach the listener or make the listener dynamic.
                // The cleanest way is to just attach a NEW listener wrapper that reads the LATEST segment config.
                // But `segment` here is from the new config.
                // Creating a new detector is cheap.
                attachTouchListener(view, segment, index)
            }
        } else {
            // Rebuild mode (Count changed)
            overlayViews.forEach { 
                try { windowManager?.removeView(it) } catch(e: Exception) {} 
            }
            overlayViews.clear()
            
            config.segments.forEachIndexed { index, segment ->
                val view = View(this)
                val params = WindowManager.LayoutParams(
                    segment.width,
                    segment.height,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                )
                
                params.gravity = Gravity.TOP or Gravity.START
                params.x = segment.xOffset
                // Keep strips that sit at the very top (status-bar trigger) 3dp below the edge.
                params.y = segment.yOffset +
                        if (segment.yOffset == 0) (3 * resources.displayMetrics.density).toInt() else 0
                
                 if (config.isVisible || previewing) {
                    val drawable = GradientDrawable().apply {
                        setColor(primaryColor)
                        cornerRadius = 6 * resources.displayMetrics.density
                    }
                    view.background = drawable
                    view.elevation = 0f
                } else {
                    view.background = null
                    view.setBackgroundColor(Color.TRANSPARENT)
                    view.elevation = 0f
                }

                attachTouchListener(view, segment, index)
                
                try {
                    windowManager?.addView(view, params)
                    overlayViews.add(view)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    /**
     * Suppress or restore the bottom-edge long-press triggers. Circle to Search calls
     * this from its overlay activity's onStart/onStop: while the overlay is in front
     * the corner arcs would sit on top of its own bottom-bar buttons and eat their
     * taps, and the trigger itself is pointless when Circle to Search is already open.
     */
    fun setBottomEdgeHidden(hidden: Boolean) {
        if (bottomEdgeHidden == hidden) return
        bottomEdgeHidden = hidden
        updateBottomEdgeOverlays()
    }

    /**
     * Bottom-edge long-press triggers (two corner arcs + optional bottom-centre semicircle).
     * Deliberately kept in their own list and NOT gated by [OverlayConfig.isEnabled], so
     * toggling the status-bar overlay can never add/remove them (previously they shared the
     * segment list and got wiped together).
     */
    private fun updateBottomEdgeOverlays() {
        val wm = windowManager ?: return
        val cfg = configManager.getBottomEdgeConfig()

        // Drop everything and rebuild: simplest correct approach for max 3 views.
        bottomEdgeViews.forEach { view ->
            try { wm.removeView(view) } catch (_: Exception) {}
        }
        bottomEdgeViews.clear()

        // Hidden while Circle to Search is in front (its bottom bar sits where the
        // corner arcs are, and the arcs' synthetic tap forwarding is unreliable
        // against the overlay's own windows — taps must go through natively).
        if (bottomEdgeHidden) return

        val dm = resources.displayMetrics
        val density = dm.density
        // Full display bounds (displayMetrics can exclude bars, which made the overlays
        // float or sit off-screen, clipping the right corner's border).
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.maximumWindowMetrics.bounds
        } else {
            null
        }
        val screenW = bounds?.width() ?: dm.widthPixels
        val screenH = bounds?.height() ?: dm.heightPixels

        val accent = statusBarPrimaryColor()

        fun addView(view: BottomEdgeOverlayView, w: Int, h: Int, x: Int, y: Int) {
            val params = WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = x
            params.y = y
            try {
                wm.addView(view, params)
                bottomEdgeViews.add(view)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val cornerSizePx = (cfg.cornerSizeDp * density).toInt().coerceAtLeast(48)
        val midSizePx = (cfg.midSizeDp * density).toInt().coerceAtLeast(48)
        // Flush with the very bottom of the screen (no nav-bar inset).
        val bottomBase = screenH

        if (cfg.leftEnabled) {
            addView(
                BottomEdgeOverlayView(this, BottomEdgeShape.ARC_LEFT, cfg.previewVisible, accent),
                cornerSizePx, cornerSizePx, 0, bottomBase - cornerSizePx,
            )
        }
        if (cfg.rightEnabled) {
            addView(
                BottomEdgeOverlayView(this, BottomEdgeShape.ARC_RIGHT, cfg.previewVisible, accent),
                cornerSizePx, cornerSizePx, screenW - cornerSizePx, bottomBase - cornerSizePx,
            )
        }
        if (cfg.midEnabled) {
            addView(
                BottomEdgeOverlayView(this, BottomEdgeShape.SEMICIRCLE, cfg.previewVisible, accent),
                midSizePx * 2, midSizePx, (screenW - midSizePx * 2) / 2, bottomBase - midSizePx,
            )
        }
    }
    
    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouchListener(view: View, segment: OverlaySegment, segmentIndex: Int) {
        // Slow drags and taps on an overlay must still reach the system UI below
        // (notification shade / quick settings on the status bar, the app under a strip).
        var lastScrollForwardAt = 0L
        var scrollForwardedThisGesture = false
        var shadeOpenedThisGesture = false
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val action = segment.gestures[GestureType.DOUBLE_TAP] ?: ActionType.NONE
                if (action != ActionType.NONE) { performAction(action, segment); return true }
                return false
            }
            
            override fun onLongPress(e: MotionEvent) {
                val action = segment.gestures[GestureType.LONG_PRESS] ?: ActionType.NONE
                if (action != ActionType.NONE) {
                    performAction(action, segment)
                } else {
                    // No long-press action configured on this strip: forward the hold to the
                    // system below so native status-bar long-presses still work (recorder
                    // controls, media chip options, etc.). A held synthetic stroke at the
                    // point reads as a long-press to the element underneath.
                    forwardPassthroughGesture(
                        view,
                        android.graphics.Path().apply {
                            moveTo(e.rawX, e.rawY)
                            lineTo(e.rawX + 1f, e.rawY)
                        },
                        550,
                    )
                }
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.rawX - e1.rawX
                val dy = e2.rawY - e1.rawY
                // Only treat this as a real drag once the finger has clearly moved — tiny
                // jitter during a tap/double-tap must NOT be forwarded (forwarding briefly
                // makes the window untouchable and swallows the second tap).
                val minForwardDist = 40 * resources.displayMetrics.density
                if (Math.abs(dx) < minForwardDist && Math.abs(dy) < minForwardDist) return false
                val mostlyVertical = Math.abs(dy) > Math.abs(dx)
                val direction = when {
                    mostlyVertical && dy > 0 -> GestureType.SWIPE_DOWN
                    mostlyVertical && dy < 0 -> GestureType.SWIPE_UP
                    dx > 0 -> GestureType.SWIPE_RIGHT
                    else -> GestureType.SWIPE_LEFT
                }
                // A configured custom action wins: don't forward, let the fling handler trigger it.
                val custom = segment.gestures[direction]
                if (custom != null && custom != ActionType.NONE) return false
                // Status-bar strip: a drag here IS the shade pull. Forwarding only replays a
                // short synthetic stroke — the flag flip cancels the real touch stream, so slow
                // pulls died mid-way and the shade felt blocked. Open the shade directly
                // instead (same split as the Smart Swipe fling), once per gesture.
                val screenWidth = resources.displayMetrics.widthPixels
                if (direction == GestureType.SWIPE_DOWN && segmentIndex == 0 && segment.width >= screenWidth) {
                    if (!shadeOpenedThisGesture) {
                        shadeOpenedThisGesture = true
                        scrollForwardedThisGesture = true
                        if (e1.rawX < screenWidth / 2) {
                            performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                        } else {
                            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                        }
                    }
                    return true
                }
                // Otherwise forward the drag so the system below still tracks it
                // (e.g. pulling down the notification shade / quick settings on the status bar).
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastScrollForwardAt < 180L) return true
                lastScrollForwardAt = now
                scrollForwardedThisGesture = true
                val path = android.graphics.Path().apply {
                    moveTo(e1.rawX, e1.rawY)
                    lineTo(e2.rawX, e2.rawY)
                }
                forwardPassthroughGesture(view, path, 140)
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                 // User wants "buttons behind to be clickable" 
                 // We temporarily disable touch on our window and dispatch the click through.
                 propagateSingleTap(view, e.rawX, e.rawY)
                 return false
            }
            
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                // This drag was already forwarded to the system below; don't also fire
                // a global action (would open the shade a second time).
                if (scrollForwardedThisGesture) return true
                val diffY = e2.y - e1.y
                val diffX = e2.x - e1.x
                
                if (Math.abs(diffX) > Math.abs(diffY)) {
                    if (Math.abs(diffX) > 100 && Math.abs(velocityX) > 100) {
                        if (diffX > 0) {
                             // Swipe Right
                             val action = segment.gestures[GestureType.SWIPE_RIGHT] ?: ActionType.NONE
                             if (action != ActionType.NONE) { performAction(action, segment); return true }
                        } else {
                            // Swipe Left
                            val action = segment.gestures[GestureType.SWIPE_LEFT] ?: ActionType.NONE
                             if (action != ActionType.NONE) { performAction(action, segment); return true }
                        }
                    }
                } else {
                    // Reduced threshold for vertical swipes to work with smaller overlay heights
                    if (Math.abs(diffY) > 50 && Math.abs(velocityY) > 100) {
                        if (diffY > 0) {
                             // Swipe Down
                             android.util.Log.d("CTS_Swipe", "Swipe DOWN detected - segmentIndex=$segmentIndex, diffY=$diffY, velocityY=$velocityY")
                             val action = segment.gestures[GestureType.SWIPE_DOWN] ?: ActionType.NONE
                             if (action != ActionType.NONE) {
                                 android.util.Log.d("CTS_Swipe", "Custom action assigned: $action")
                                 performAction(action, segment) 
                             } else {
                                 // Smart Swipe Logic: Only apply for first overlay (index 0) when it's full width
                                 val screenWidth = resources.displayMetrics.widthPixels
                                 val isFirstOverlay = segmentIndex == 0
                                 val isFullWidth = segment.width >= screenWidth
                                 
                                 android.util.Log.d("CTS_Swipe", "Smart swipe check - isFirstOverlay=$isFirstOverlay, isFullWidth=$isFullWidth (width=${segment.width}, screenWidth=$screenWidth)")
                                 
                                 if (isFirstOverlay && isFullWidth) {
                                     // Smart logic: Check where user actually swiped (touch X position)
                                     // Left half of screen = Notifications, Right half = Quick Settings
                                     val touchX = e1.rawX
                                     android.util.Log.d("CTS_Swipe", "Smart swipe active - touchX=$touchX, screenWidth/2=${screenWidth/2}")
                                     if (touchX < (screenWidth / 2)) {
                                         android.util.Log.d("CTS_Swipe", "Opening NOTIFICATIONS (left half)")
                                         performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                                     } else {
                                         android.util.Log.d("CTS_Swipe", "Opening QUICK_SETTINGS (right half)")
                                         performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                                     }
                                 } else {
                                     // Default: Always open notification shade
                                     android.util.Log.d("CTS_Swipe", "Default behavior - Opening NOTIFICATIONS")
                                     performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                                 }
                             }
                             return true
                        } else {
                            // Swipe Up
                             val action = segment.gestures[GestureType.SWIPE_UP] ?: ActionType.NONE
                             if (action != ActionType.NONE) { performAction(action, segment); return true }
                        }
                    }
                }
                return false
            }
        }).apply {
             setOnDoubleTapListener(object : GestureDetector.OnDoubleTapListener {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    // Forward single taps so status-bar taps still reach the system UI below.
                    propagateSingleTap(view, e.rawX, e.rawY)
                    return false
                }
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val action = segment.gestures[GestureType.DOUBLE_TAP] ?: ActionType.NONE
                    if (action != ActionType.NONE) { performAction(action, segment); return true }
                    return false
                }
                override fun onDoubleTapEvent(e: MotionEvent): Boolean = false
            })
        }
        
        var lastTapTime: Long = 0
        var tapCount = 0
        
        view.setOnTouchListener { _, event ->
             if (event.action == MotionEvent.ACTION_DOWN) {
                scrollForwardedThisGesture = false
                shadeOpenedThisGesture = false
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastTapTime < 400) {
                    tapCount++
                } else {
                    tapCount = 1
                }
                lastTapTime = currentTime
                
                if (tapCount == 3) {
                     val action = segment.gestures[GestureType.TRIPLE_TAP] ?: ActionType.NONE
                     if (action != ActionType.NONE) {
                         performAction(action, segment)
                         tapCount = 0 
                         return@setOnTouchListener true
                     }
                }
            }
            gestureDetector.onTouchEvent(event)
            true
        }
    }
    
    private fun performAction(action: ActionType, segment: OverlaySegment) {
        if (action == ActionType.NONE) return
        
        // Haptic feedback for action trigger
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        } else {
             @Suppress("DEPRECATION")
            vibrator.vibrate(10)
        }

        when(action) {
            ActionType.SCREENSHOT -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            ActionType.FLASHLIGHT -> toggleFlashlight()
            ActionType.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            ActionType.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            ActionType.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            ActionType.LOCK_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
            ActionType.OPEN_NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            ActionType.OPEN_QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            ActionType.OPEN_APP -> {
                // Open App Logic
                val packageName = segment.gestureData[findGestureForAction(segment, ActionType.OPEN_APP)]
                if (!packageName.isNullOrEmpty()) {
                    val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(launchIntent)
                    }
                }
            }
            ActionType.CTS_AUTO -> {
                 // Respect Global Preference
                 performCapture(null)
            }
            ActionType.CTS_LENS -> {
                 // Force Lens Mode for this session only
                 performCapture(true)
            }
            ActionType.CTS_MULTI -> {
                 // Force Multi Mode for this session only
                 performCapture(false)
            }
            ActionType.SPLIT_SCREEN -> {
                 val success = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
                 if (!success) {
                     android.widget.Toast.makeText(this, getString(R.string.toast_split_screen_failed), android.widget.Toast.LENGTH_SHORT).show()
                 }
            }
            ActionType.SCROLL_TOP -> performScroll(true)
            ActionType.SCROLL_BOTTOM -> performScroll(false)
            ActionType.SCREEN_OFF -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                } else {
                     android.widget.Toast.makeText(this, getString(R.string.toast_screen_off_requires_api), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            ActionType.TOGGLE_AUTO_ROTATE -> toggleAutoRotate()
            ActionType.MEDIA_PLAY_PAUSE -> injectMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ActionType.MEDIA_NEXT -> injectMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            ActionType.MEDIA_PREVIOUS -> injectMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            else -> {}
        }
    }
    
    // Helpers for new actions
    
    private fun performScroll(toTop: Boolean) {
        android.util.Log.d("CTS_Scroll", "performScroll called - toTop=$toTop")
        
        // We simulate multiple quick swipes instead of one long one
        // This is more reliable and less likely to be cancelled
        val displayMetrics = resources.displayMetrics
        val centerX = displayMetrics.widthPixels / 2f
        
        // Perform 3 quick swipes with delays
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        
        for (i in 0..2) {
            handler.postDelayed({
                // Scroll To Top = Swipe DOWN (drag content down, revealing top)
                // Scroll To Bottom = Swipe UP (drag content up, revealing bottom)
                val startY = if (toTop) displayMetrics.heightPixels * 0.3f else displayMetrics.heightPixels * 0.7f
                val endY = if (toTop) displayMetrics.heightPixels * 0.7f else displayMetrics.heightPixels * 0.3f
                
                android.util.Log.d("CTS_Scroll", "Scroll swipe #${i+1} - toTop=$toTop, centerX=$centerX, startY=$startY, endY=$endY")
                
                val path = android.graphics.Path().apply {
                    moveTo(centerX, startY)
                    lineTo(centerX, endY)
                }
                // Shorter, faster swipes (200ms each)
                val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 200)
                val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
                
                val success = dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.d("CTS_Scroll", "Scroll swipe #${i+1} COMPLETED")
                    }
                    
                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        android.util.Log.e("CTS_Scroll", "Scroll swipe #${i+1} CANCELLED")
                    }
                }, null)
                
                android.util.Log.d("CTS_Scroll", "Scroll swipe #${i+1} dispatched: $success")
            }, i * 250L) // 250ms delay between each swipe
        }
    }
    
    private fun injectMediaKey(keyCode: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val eventTime = android.os.SystemClock.uptimeMillis()
        
        val downEvent = android.view.KeyEvent(eventTime, eventTime, android.view.KeyEvent.ACTION_DOWN, keyCode, 0)
        val upEvent = android.view.KeyEvent(eventTime, eventTime, android.view.KeyEvent.ACTION_UP, keyCode, 0)
        
        audioManager.dispatchMediaKeyEvent(downEvent)
        audioManager.dispatchMediaKeyEvent(upEvent)
    }
    
    private fun toggleAutoRotate() {
        if (android.provider.Settings.System.canWrite(this)) {
            val current = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0)
            val next = if (current == 1) 0 else 1
            android.provider.Settings.System.putInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, next)
            android.widget.Toast.makeText(this, getString(R.string.toast_auto_rotate, if (next == 1) getString(R.string.status_on) else getString(R.string.status_off)), android.widget.Toast.LENGTH_SHORT).show()
        } else {
             android.widget.Toast.makeText(this, getString(R.string.toast_auto_rotate_permission), android.widget.Toast.LENGTH_SHORT).show()
             val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                 data = android.net.Uri.parse("package:$packageName")
                 addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
             }
             startActivity(intent)
        }
    }
    
    private fun findGestureForAction(segment: OverlaySegment, action: ActionType): GestureType {
        return segment.gestures.entries.firstOrNull { it.value == action }?.key ?: GestureType.DOUBLE_TAP
    }
    
    // Pass-through Logic for Single Tap
    // Temporarily makes the window untouchable, injects the tap, and (via
    // forwardPassthroughGesture) guarantees the window is restored even if the
    // dispatch fails — a missing restore would leave the overlay dead.
    private fun propagateSingleTap(view: View, x: Float, y: Float) {
        val path = android.graphics.Path().apply { moveTo(x, y) }
        forwardPassthroughGesture(view, path, 50)
    }
    
    private fun toggleFlashlight() {
         try {
            val cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList[0]
            // This is tricky because we don't know current state easily without callback.
            // For now, let's assume valid flash.
            // A robust implementation needs a callback to track state.
            // We'll just try to turn it on for a second for testing or we need a tracked state.
            // Let's implement a simple tracking using static var or prefs?
            // Or just ignore toggle for now and just turn ON? No, user expects toggle.
            // Let's use a static state?
            if (isFlashlightOn) {
                cameraManager.setTorchMode(cameraId, false)
                isFlashlightOn = false
            } else {
                cameraManager.setTorchMode(cameraId, true)
                isFlashlightOn = true
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun performCapture(searchModeOverride: Boolean? = null) {
        android.util.Log.d("CircleToSearch", "performCapture called. hasWindowManager=${windowManager != null}")
        
        // Clear repository at the source to prevent any "ghost" flash of old data
        BitmapRepository.clear()

        takeScreenshotNow(searchModeOverride)
    }

    private fun takeScreenshotNow(searchModeOverride: Boolean?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                         try {
                            val hardwareBuffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            
                            val bitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            if (bitmap == null) {
                                hardwareBuffer.close()
                                return
                            }

                            // Copy to software bitmap
                            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                            hardwareBuffer.close() // Close buffer after copy

                            if (copy == null) {
                                return
                            }
                            
                            // Store in Repository (In-Memory)
                            BitmapRepository.setScreenshot(copy)

                            // Pre-scan: start the instant OCR NOW, in parallel
                            // with the overlay launch — the overlay adopts it
                            // through InstantOcrStore when it composes.
                            val ocrScanState = InstantOcrStore.beginScan(copy)
                            instantScanJob?.cancel()
                            instantScanJob = instantOcrScope.launch {
                                try {
                                    val output = InstantOcrScanner.scan(
                                        applicationContext,
                                        copy,
                                    ) { ocrScanState.regions = it }
                                    // Detection must be stored too: the translate path
                                    // reuses it through InstantOcrStore.detectionForCrop.
                                    output?.let { ocrScanState.detection = it.detection }
                                    ocrScanState.words = output?.words
                                } finally {
                                    // Also on cancel, so a translate waiting on this
                                    // scan never hangs.
                                    ocrScanState.finish()
                                }
                            }
                            // Launch Overlay Immediately
                            launchOverlay(searchModeOverride)
                            
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        android.util.Log.e("CircleToSearch", "Screenshot failed with error code: $errorCode")
                    }
                }
            )
        }
    }

    fun launchOverlay(searchModeOverride: Boolean? = null) {
        android.util.Log.d("CircleToSearchAccess", "AccessibilityService launching OverlayActivity")
        // The active window right now is the app the overlay will cover —
        // snapshot it so close can bring that exact app back.
        seedForegroundPackageFromActiveWindow()
        val intent = Intent(this, OverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION) // Disable animation for faster feel
            searchModeOverride?.let { putExtra("EXTRA_SEARCH_MODE_OVERRIDE", it) }
        }
        startActivity(intent)
    }

    // Custom ImageView that clips to rounded corners on the Canvas level.
    // Draws the sticker into a content rect inset from the view bounds: the window
    // carries headroom margin during transforms (hold/drag/pinch/entrance springs)
    // so the fixed window surface never square-crops the rounded corners; at rest
    // the content rect equals the full window.
    private class RoundedImageView(context: android.content.Context) : android.widget.ImageView(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val matrix = Matrix()

        // Content size (px) drawn centered in the view. Derived at draw time from
        // the view's own bounds — never a stored offset — so a window relayout and
        // a redraw can never disagree: grow/shrink preserves the center, which makes
        // every intermediate draw pixel-identical to the settled state.
        var contentWidth = -1
        var contentHeight = -1

        fun setContentSize(w: Int, h: Int) {
            contentWidth = w
            contentHeight = h
            invalidateOutline()
            invalidate()
        }

        private fun contentLeft() = (width - minOf(contentWidth, width)) / 2
        private fun contentTop() = (height - minOf(contentHeight, height)) / 2
        private fun contentDrawW() = if (contentWidth <= 0) width else minOf(contentWidth, width)
        private fun contentDrawH() = if (contentHeight <= 0) height else minOf(contentHeight, height)

        override fun onDraw(canvas: android.graphics.Canvas) {
            val drawable = drawable ?: return
            if (contentWidth <= 0 || contentHeight <= 0) return
            val bitmap = try {
                drawable.toBitmap()
            } catch (e: Exception) {
                return
            }

            val cw = contentDrawW()
            val ch = contentDrawH()
            val left = contentLeft()
            val top = contentTop()

            val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

            matrix.reset()
            matrix.setScale(cw.toFloat() / bitmap.width, ch.toFloat() / bitmap.height)
            matrix.postTranslate(left.toFloat(), top.toFloat())
            shader.setLocalMatrix(matrix)

            paint.shader = shader
            rect.set(
                left.toFloat(),
                top.toFloat(),
                (left + cw).toFloat(),
                (top + ch).toFloat()
            )

            val radius = stickerCornerRadius(cw, ch, context.resources.displayMetrics.density)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    private val stickerAnimScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Capture-time instant-OCR scan: started the moment the screenshot lands so
    // it overlaps the overlay's launch animation instead of starting from zero
    // after the overlay composes. Results flow through InstantOcrStore into the
    // screen; cancelled on the next capture and at overlay close.
    private val instantOcrScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var instantScanJob: Job? = null
    private val stickerFrameClock = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
            suspendCoroutine { cont ->
                android.view.Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                    cont.resume(onFrame(frameTimeNanos))
                }
            }
    }

    /**
     * Drives Compose animation springs on plain Views (no Composition needed): the
     * Choreographer-backed frame clock lets [animate] run against WindowManager views.
     * [expressive] uses the M3 MotionScheme.expressive() spatial spring spec.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    private fun springAnim(
        from: Float,
        to: Float,
        dampingRatio: Float,
        stiffness: Float,
        expressive: Boolean = false,
        onEnd: (() -> Unit)? = null,
        onFrame: (Float) -> Unit
    ): Job =
        stickerAnimScope.launch(stickerFrameClock) {
            val spec: androidx.compose.animation.core.AnimationSpec<Float> =
                if (expressive) MotionScheme.expressive().defaultSpatialSpec()
                else spring(dampingRatio = dampingRatio, stiffness = stiffness)
            animate(from, to, animationSpec = spec) { value, _ -> onFrame(value) }
            onEnd?.invoke()
        }

    /**
     * Bakes rounded corners into the sticker bitmap itself so the crop survives
     * any expansion (grab/pinch springs) or renderer-side clipping: the corners
     * are transparent pixels, not a per-frame drawing decision.
     */
    private fun cropBitmapToRoundedCorners(src: Bitmap, radiusPx: Float): Bitmap {
        if (radiusPx <= 0f) return src
        return try {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(
                RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()),
                radiusPx, radiusPx, paint
            )
            out
        } catch (e: Exception) {
            src
        }
    }

    /**
     * Headroom (px) to add around the sticker content so scale/rotation transforms
     * (grab spring, drag tilt, entrance/pinch overshoot) stay fully inside the window
     * surface instead of being square-cropped at its fixed bounds.
     */
    private fun stickerMargins(cw: Int, ch: Int, sMax: Float, thetaDeg: Float): Pair<Int, Int> {
        if (sMax <= 0f) return 0 to 0
        val th = Math.toRadians(thetaDeg.toDouble())
        val ct = Math.abs(Math.cos(th)).toFloat()
        val st = Math.abs(Math.sin(th)).toFloat()
        val ex = sMax * (cw / 2f * ct + ch / 2f * st)
        val ey = sMax * (cw / 2f * st + ch / 2f * ct)
        val mx = (ex - cw / 2f).toInt() + 8
        val my = (ey - ch / 2f).toInt() + 8
        return mx.coerceAtLeast(0) to my.coerceAtLeast(0)
    }

    private fun showPinnedArea(bitmap: Bitmap, rect: android.graphics.Rect) {
        android.util.Log.d("CircleToSearch", "showPinnedArea called for rect: $rect")
        
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels

        // Initial Position: Center of the selection
        val centerX = rect.centerX()
        val centerY = rect.centerY()
        
        // --- Phase 32: 1:1 Scaling ---
        // Use natural dimensions of the cropped bitmap (match what user saw in lens)
        val width = bitmap.width
        val height = bitmap.height

        val params = WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = centerX - width / 2
        params.y = centerY - height / 2

        var entranceScaleXJob: Job? = null
        var entranceScaleYJob: Job? = null
        var scaleJob: Job? = null
        var rotJob: Job? = null
        var alphaJob: Job? = null
        var lastTiltRawX = 0f
        var lastTiltTime = 0L
        var contentW = width
        var contentH = height
        var targetTilt = 0f
        var tiltSmoothJob: Job? = null

        // --- Two-window architecture ---
        // The window surface clips at its fixed bounds, and any window RESIZE
        // during motion start/stop flashes on this OEM (surface transition). So
        // the sticker is split into two windows that are created once and then
        // only ever moved together:
        //   V (visual) = RoundedImageView grown with transform headroom,
        //                FLAG_NOT_TOUCHABLE, added first; carries all springs.
        //   T (touch)  = plain content-sized transparent View that owns every
        //                touch handler, added on top; exactly the sticker
        //                content, so there is no invisible ring around it.
        // Drag start / release / fling start-end perform ZERO window resizes —
        // the only resize left is a live pinch, which the user is driving anyway.
        val headroomScale = 1.35f
        val headroomTilt = 15f
        var marginX = 0
        var marginY = 0
        run {
            val (mx, my) = stickerMargins(width, height, headroomScale, headroomTilt)
            marginX = mx
            marginY = my
        }

        val visualParams = WindowManager.LayoutParams(
            width + 2 * marginX,
            height + 2 * marginY,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        visualParams.gravity = Gravity.TOP or Gravity.START
        visualParams.x = params.x - marginX
        visualParams.y = params.y - marginY

        lateinit var pinnedView: RoundedImageView
        lateinit var touchView: View

        // V is always centered on T: one call keeps both windows in sync.
        fun moveWindows(x: Int, y: Int) {
            params.x = x
            params.y = y
            visualParams.x = x - marginX
            visualParams.y = y - marginY
            try {
                if (touchView.isAttachedToWindow) windowManager?.updateViewLayout(touchView, params)
                if (pinnedView.isAttachedToWindow) windowManager?.updateViewLayout(pinnedView, visualParams)
            } catch (e: Exception) {}
        }

        // Crop corners into the bitmap (view is 1:1 with bitmap, so radius maps directly)
        val stickerRadiusPx = stickerCornerRadius(bitmap.width, bitmap.height, displayMetrics.density)
        val stickerBitmap = cropBitmapToRoundedCorners(bitmap, stickerRadiusPx)

        pinnedView = RoundedImageView(this).apply {
            setImageBitmap(stickerBitmap)
            setContentSize(bitmap.width, bitmap.height)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            elevation = 0f
            // Round-rect clip on the content rect (not the window): with headroom
            // margin the clip transforms with the view, so no expansion can square it.
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) {
                    if (v.width <= 0 || v.height <= 0 || contentWidth <= 0 || contentHeight <= 0) return
                    val cw = minOf(contentWidth, v.width)
                    val ch = minOf(contentHeight, v.height)
                    val l = (v.width - cw) / 2
                    val t = (v.height - ch) / 2
                    o.setRoundRect(
                        l, t, l + cw, t + ch,
                        stickerCornerRadius(cw, ch, resources.displayMetrics.density)
                    )
                }
            }
            clipToOutline = true
        }

        // --- Touch window (T): content-sized, transparent, owns every gesture ---
        touchView = View(this).apply {
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false
            var isScaling = false
            var currentMenu: View? = null
            
            // --- Phase 45: Sticker Physics ---
            var velocityTracker: android.view.VelocityTracker? = null
            var flingAnimator: android.animation.ValueAnimator? = null
            
            val stopFling = {
                flingAnimator?.cancel()
                flingAnimator = null
            }

            // --- Phase 33: ScaleGestureDetector for pinch zoom ---
            val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    isScaling = true
                    val scaleFactor = detector.scaleFactor

                    val newContentW = (contentW * scaleFactor).toInt()
                    val newContentH = (contentH * scaleFactor).toInt()

                    // Constraints: 15% to 95% of screen
                    val minDim = (screenWidth * 0.15f).toInt()
                    val maxDim = (screenWidth * 0.95f).toInt()

                    if (newContentW in minDim..maxDim && newContentH in minDim..maxDim) {
                        // Keep the point under the pinch focus fixed on screen
                        val focusX = detector.focusX
                        val focusY = detector.focusY
                        val oldW = params.width
                        val oldH = params.height

                        val (nmx, nmy) = stickerMargins(newContentW, newContentH, headroomScale, headroomTilt)

                        params.x -= ((newContentW - oldW) * (focusX / oldW)).toInt()
                        params.y -= ((newContentH - oldH) * (focusY / oldH)).toInt()

                        contentW = newContentW
                        contentH = newContentH
                        marginX = nmx
                        marginY = nmy
                        params.width = newContentW
                        params.height = newContentH
                        visualParams.width = newContentW + 2 * nmx
                        visualParams.height = newContentH + 2 * nmy
                        visualParams.x = params.x - marginX
                        visualParams.y = params.y - marginY
                        pinnedView.setContentSize(newContentW, newContentH)
                        try {
                            windowManager?.updateViewLayout(this@apply, params)
                            windowManager?.updateViewLayout(pinnedView, visualParams)
                        } catch (e: Exception) {}
                    }
                    return true
                }
            })

            // --- Phase 31: GestureDetector for reliable long-press ---
            val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                override fun onLongPress(e: MotionEvent) {
                    if (!isDragging) {
                        // Show actions
                        if (currentMenu == null) {
                            showPinnedActions(pinnedView, touchView, bitmap, params, params.y, contentH) { menu ->
                                currentMenu = menu
                            }
                        }
                    }
                }
            })

            // Dead zone: the sticker only moves/tilts once the finger exceeds the
            // system touch slop, so a trembling hold still reaches the long-press
            // menu instead of creeping or entering drag mode.
            val dragSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

            @SuppressLint("ClickableViewAccessibility")
            setOnTouchListener { v, event ->
                // Feed both detectors
                scaleDetector.onTouchEvent(event)
                gestureDetector.onTouchEvent(event)
                
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        tiltSmoothJob?.cancel()
                        tiltSmoothJob = null
                        targetTilt = 0f
                        // A bare touch must be completely inert: no window resize,
                        // no scale pop, no position change. Every reaction starts
                        // only after the drag dead zone is crossed; the long-press
                        // menu comes from the gesture detector.
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        lastTiltRawX = event.rawX
                        lastTiltTime = event.eventTime
                        isDragging = false
                        isScaling = false
                        stopFling()
                        velocityTracker?.recycle()
                        velocityTracker = android.view.VelocityTracker.obtain()
                        velocityTracker?.addMovement(event)
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        isScaling = true
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isScaling) return@setOnTouchListener true

                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (!isDragging && (Math.abs(dx) > dragSlop || Math.abs(dy) > dragSlop)) {
                            isDragging = true
                            // Dead zone crossed: rebase so the sticker doesn't jump
                            // by the slop amount when the drag actually starts.
                            // No window operations here at all — V already carries
                            // permanent headroom, so motion start can't flicker.
                            initialX = params.x
                            initialY = params.y
                            initialTouchX = event.rawX
                            initialTouchY = event.rawY
                            // If dragging, dismiss menu
                            currentMenu?.let { try { windowManager?.removeView(it) } catch(e: Exception) {} }
                            currentMenu = null
                            // Take over from any entrance springs (UP settles scale
                            // back to 1). No grab-pop: the sticker must not visually
                            // jump when a drag starts or when it's released.
                            entranceScaleXJob?.cancel()
                            entranceScaleYJob?.cancel()
                            scaleJob?.cancel()
                            rotJob?.cancel()
                        }

                        velocityTracker?.addMovement(event)
                        if (isDragging) {
                            moveWindows(
                                initialX + (event.rawX - initialTouchX).toInt(),
                                initialY + (event.rawY - initialTouchY).toInt()
                            )
                            // Playful lean toward the drag direction. The per-event
                            // velocity is noisy, so it only nudges a target value
                            // (low-pass); a per-frame smoothing loop eases rotation
                            // toward that target so the tilt flows instead of flickers.
                            val tiltDt = (event.eventTime - lastTiltTime).coerceAtLeast(1L)
                            val tiltVx = (event.rawX - lastTiltRawX) / tiltDt * 1000f
                            lastTiltRawX = event.rawX
                            lastTiltTime = event.eventTime
                            val rawTilt = (tiltVx * 0.006f).coerceIn(-8f, 8f)
                            targetTilt += (rawTilt - targetTilt) * 0.3f
                            if (tiltSmoothJob == null) {
                                tiltSmoothJob = stickerAnimScope.launch(stickerFrameClock) {
                                    while (true) {
                                        stickerFrameClock.withFrameNanos {
                                            // Finger resting: ease back toward upright
                                            if (android.os.SystemClock.uptimeMillis() - lastTiltTime > 150) {
                                                targetTilt *= 0.82f
                                            }
                                            pinnedView.rotation += (targetTilt - pinnedView.rotation) * 0.3f
                                        }
                                    }
                                }
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isScaling = false
                        tiltSmoothJob?.cancel()
                        tiltSmoothJob = null
                        // Settle: bouncy springs back to rest (scale + tilt).
                        // No window resize on release — V keeps its headroom forever.
                        scaleJob?.cancel()
                        rotJob?.cancel()
                        scaleJob = springAnim(pinnedView.scaleX, 1f, 0.5f, 300f) {
                            pinnedView.scaleX = it
                            pinnedView.scaleY = it
                        }
                        rotJob = springAnim(pinnedView.rotation, 0f, 0.4f, 260f) { pinnedView.rotation = it }
                        if (isDragging) {
                            velocityTracker?.computeCurrentVelocity(1000)
                            val vx = velocityTracker?.xVelocity ?: 0f
                            val vy = velocityTracker?.yVelocity ?: 0f
                            
                            if (Math.abs(vx) > 150 || Math.abs(vy) > 150) {
                                // Physics fling: real-time friction + bouncy edge restitution
                                flingAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                                    duration = 4000
                                    interpolator = android.view.animation.LinearInterpolator()
                                    var lastPlayMs = 0L
                                    var posXf = params.x.toFloat()
                                    var posYf = params.y.toFloat()
                                    var currVx = vx * 1.5f
                                    var currVy = vy * 1.5f
                                    val display = resources.displayMetrics

                                    addUpdateListener { anim ->
                                        val nowMs = anim.currentPlayTime
                                        val dt = ((nowMs - lastPlayMs).coerceIn(0L, 50L)) / 1000f
                                        lastPlayMs = nowMs

                                        posXf += currVx * dt
                                        posYf += currVy * dt

                                        // Bounce off screen edges (restitution), but not forever
                                        if (posXf < 0f) {
                                            posXf = -posXf
                                            currVx = if (Math.abs(currVx) < 180f) 0f else -currVx * 0.8f
                                        } else if (posXf + contentW > display.widthPixels) {
                                            posXf = 2f * (display.widthPixels - contentW) - posXf
                                            currVx = if (Math.abs(currVx) < 180f) 0f else -currVx * 0.8f
                                        }
                                        if (posYf < 0f) {
                                            posYf = -posYf
                                            currVy = if (Math.abs(currVy) < 180f) 0f else -currVy * 0.8f
                                        } else if (posYf + contentH > display.heightPixels) {
                                            posYf = 2f * (display.heightPixels - contentH) - posYf
                                            currVy = if (Math.abs(currVy) < 180f) 0f else -currVy * 0.8f
                                        }

                                        // Air friction (frame-rate independent)
                                        val decay = Math.exp(-1.1 * dt).toFloat()
                                        currVx *= decay
                                        currVy *= decay

                                        moveWindows(posXf.toInt(), posYf.toInt())

                                        if (Math.hypot(currVx.toDouble(), currVy.toDouble()) < 50.0) {
                                            anim.cancel()
                                            flingAnimator = null
                                        }
                                    }
                                    addListener(object : android.animation.AnimatorListenerAdapter() {
                                        override fun onAnimationEnd(animation: android.animation.Animator) {
                                            flingAnimator = null
                                        }
                                        override fun onAnimationCancel(animation: android.animation.Animator) {
                                            flingAnimator = null
                                        }
                                    })
                                    start()
                                }
                            }
                        }
                        velocityTracker?.recycle()
                        velocityTracker = null
                        true
                    }
                    else -> false
                }
            }
        }

        try {
            // V first (below), T on top: V carries permanent headroom so the
            // entrance springs (overshoot + -15° rotation) are never square-cropped;
            // T is the exact content size so touches never land on an invisible ring.
            windowManager?.addView(pinnedView, visualParams)
            windowManager?.addView(touchView, params)

            // --- Beautiful Pin Animation: expressive springs (jelly squash & stretch) ---
            pinnedView.scaleX = 0f
            pinnedView.scaleY = 0f
            pinnedView.rotation = -15f
            pinnedView.alpha = 0f
            entranceScaleXJob = springAnim(0f, 1f, 0.55f, 240f, expressive = true) { pinnedView.scaleX = it }
            entranceScaleYJob = springAnim(0f, 1f, 0.5f, 430f, expressive = true) { pinnedView.scaleY = it }
            rotJob = springAnim(0f, 1f, 0.5f, 300f, expressive = true) { pinnedView.rotation = -15f + 15f * it }
            alphaJob = springAnim(0f, 1f, 1f, 1200f) { pinnedView.alpha = it.coerceIn(0f, 1f) }

        } catch (e: Exception) {
            android.util.Log.e("CircleToSearch", "Failed to add pinned view", e)
        }
    }

    private fun showPinnedActions(anchorView: View, touchView: View, bitmap: Bitmap, anchorParams: WindowManager.LayoutParams, contentTop: Int, contentHeight: Int, onMenuCreated: (View) -> Unit) {
        val displayMetrics = resources.displayMetrics
        val menuPadding = (10 * displayMetrics.density).toInt()
        val cornerRadius = 32f * displayMetrics.density

        // --- Matches the Share/Save/Pin selection toolbar: pill surface + plain text buttons ---
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val toolbarBgColor = try { getColor(if (isNight) android.R.color.system_surface_container_dark else android.R.color.system_surface_container_light) } catch(e: Exception) { if (isNight) Color.parseColor("#FF1C1C1C") else Color.parseColor("#FFF3EDF7") }
        val contentColor = if (isNight) Color.parseColor("#FFE6E0E9") else Color.parseColor("#FF1C1B1F")
        val rippleColor = android.content.res.ColorStateList.valueOf(if (isNight) 0x2FFFFFFF else 0x1F000000)

        val menuLayout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            // Breathing room at start/end so labels aren't flush with the pill edge
            val edgePad = (8 * displayMetrics.density).toInt()
            setPadding(edgePad, 0, edgePad, 0)
            elevation = 24f
            
            val background = GradientDrawable().apply {
                setColor(toolbarBgColor)
                setCornerRadius(cornerRadius)
            }
            setBackground(background)
            
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
                }
            }
            clipToOutline = true
        }

        fun createTextActionButton(label: String, onClick: () -> Unit) = android.widget.Button(this).apply {
            text = label
            transformationMethod = null
            setTextColor(contentColor)
            setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 14f
            gravity = Gravity.CENTER
            // Platform Button style enforces ~64dp minWidth/minHeight which stretches
            // WRAP_CONTENT buttons and blows up the gaps between labels.
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0

            // Transparent background with a shaped ripple, like the selection toolbar buttons
            background = android.graphics.drawable.RippleDrawable(
                rippleColor,
                null,
                GradientDrawable().apply { setCornerRadius(24f * displayMetrics.density) }
            )
            stateListAnimator = null
            elevation = 0f

            setPadding((8 * displayMetrics.density).toInt(), 0, (8 * displayMetrics.density).toInt(), 0)

            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                (48 * displayMetrics.density).toInt()
            )
            setOnClickListener { onClick() }
        }

        // --- Action: Share ---
        menuLayout.addView(createTextActionButton(getString(R.string.pinned_btn_share)) {
            try {
                val fileName = "share_pin_${java.util.UUID.randomUUID()}.png"
                val path = ImageUtils.saveBitmap(this@CircleToSearchAccessibilityService, bitmap, fileName)
                val file = java.io.File(path)
                val uri = androidx.core.content.FileProvider.getUriForFile(this@CircleToSearchAccessibilityService, "com.akslabs.circletosearch.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.share_chooser_pin)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            } catch (e: Exception) {
                android.util.Log.e("CircleToSearch", "Failed to share pinned image", e)
            }
            try { windowManager?.removeView(menuLayout) } catch (e: Exception) {}
        })

        // --- Action: Save ---
        menuLayout.addView(createTextActionButton(getString(R.string.pinned_btn_save)) {
            val success = ImageUtils.saveToGallery(this@CircleToSearchAccessibilityService, bitmap)
            android.widget.Toast.makeText(this@CircleToSearchAccessibilityService, if (success) getString(R.string.toast_saved_to_gallery) else getString(R.string.toast_save_failed), android.widget.Toast.LENGTH_SHORT).show()
            try { windowManager?.removeView(menuLayout) } catch (e: Exception) {}
        })

        // --- Action: Delete (destructive, last) ---
        menuLayout.addView(createTextActionButton(getString(R.string.pinned_btn_delete)) {
            try { windowManager?.removeView(menuLayout) } catch (e: Exception) {}
            // The touch window goes first so the disappearing sticker can't be grabbed
            try { windowManager?.removeView(touchView) } catch (e: Exception) {}
            // Playful shrink-spin-out before the visual window is removed
            springAnim(1f, 0f, 1f, 900f,
                onEnd = {
                    try { windowManager?.removeView(anchorView) } catch (e: Exception) {}
                }
            ) { p ->
                anchorView.scaleX = 0.15f + 0.85f * p
                anchorView.scaleY = 0.15f + 0.85f * p
                anchorView.rotation = 35f * (1f - p)
                anchorView.alpha = (p * 1.5f).coerceAtMost(1f)
            }
        })

        // Measure properly and clamp to screen bounds to avoid cutoff
        menuLayout.measure(View.MeasureSpec.makeMeasureSpec(displayMetrics.widthPixels, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        val measuredMenuWidth = menuLayout.measuredWidth
        val measuredMenuHeight = menuLayout.measuredHeight
        android.util.Log.d("PinnedMenu", "pill=$measuredMenuWidth buttons=" + (0 until menuLayout.childCount).joinToString { i ->
            val c = menuLayout.getChildAt(i)
            "${c}:w=${c.measuredWidth},minW=${(c as? android.widget.Button)?.minimumWidth},pad=${c.paddingLeft}/${c.paddingRight}"
        })

        val menuParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        menuParams.gravity = Gravity.TOP or Gravity.START
        
        // Perfectly center the menu above the sticker
        // anchorParams.x is start of sticker, add stickerWidth/2 to get center, then subtract menuWidth/2
        var targetX = anchorParams.x + (anchorParams.width / 2) - (measuredMenuWidth / 2)
        
        // Clamp to screen edges to prevent cutoff on left/right
        if (targetX < menuPadding) targetX = (menuPadding).toInt()
        if (targetX + measuredMenuWidth > displayMetrics.widthPixels - menuPadding) {
            targetX = (displayMetrics.widthPixels - measuredMenuWidth - menuPadding).toInt()
        }
        menuParams.x = targetX.toInt()
        
        val yPadding = (12 * displayMetrics.density).toInt()
        menuParams.y = if (contentTop > measuredMenuHeight + yPadding) {
            contentTop - measuredMenuHeight - yPadding
        } else {
            contentTop + contentHeight + yPadding
        }

        try {
            windowManager?.addView(menuLayout, menuParams)
            // Pop in with a playful overshoot
            menuLayout.alpha = 0f
            menuLayout.scaleX = 0.85f
            menuLayout.scaleY = 0.85f
            menuLayout.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
                .start()
            onMenuCreated(menuLayout)
        } catch (e: Exception) {
            android.util.Log.e("CircleToSearch", "Failed to add menu view", e)
        }
    }

    /**
     * Last app (other than our own package or SystemUI) whose window came to the
     * foreground, tracked from window-state events. The assist pipeline parks the
     * launcher task directly beneath the overlay's own task, so "back the task out"
     * alone always lands on the home screen — close instead reorders this app's
     * existing task back to the front (see [closeOverlay]).
     */
    var lastForegroundPackage: String? = null
        private set

    /**
     * Last foreground activity of OUR OWN package (e.g. the translator module
     * screens, which ship inside this APK), tracked from activity lifecycle
     * callbacks. Window events can't be used here: both the tracking and the
     * seeding skip our own package so the overlay itself never pollutes them —
     * but that also meant triggering CTS from the module left a stale cross-app
     * value, and close then reordered that other app over the module, "closing"
     * it. The overlay activity itself is excluded so this always names the
     * screen the user was actually on.
     */
    var lastForegroundComponent: android.content.ComponentName? = null
        private set

    /**
     * Sees ONLY this package's activities (the process-local lifecycle): records
     * the exact screen to return to on close. The overlay activity itself is
     * excluded so this always names the screen the user was actually on.
     */
    private val ownActivityTracker = object : android.app.Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: android.app.Activity) {
            if (activity is OverlayActivity) return
            // Mid-session own-activity launches (the camera deep link into the
            // translator module) must not repoint the close target: the seed
            // captured at trigger is the source of truth for the whole session
            // — the same reason window events are gated on sessionActive below.
            // Recording the module screen here made close reorder the module's
            // (already finished) task back over the overlay after a camera
            // detour — relaunching the module or its download screen instead of
            // the app the user started from.
            if (!sessionActive) {
                lastForegroundComponent = android.content.ComponentName(activity as android.content.Context, activity::class.java)
            }
        }
        override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
        override fun onActivityStarted(activity: android.app.Activity) {}
        override fun onActivityPaused(activity: android.app.Activity) {}
        override fun onActivityStopped(activity: android.app.Activity) {}
        override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
        override fun onActivityDestroyed(activity: android.app.Activity) {}
    }

    /**
     * True while an overlay session is open (set at trigger, cleared at close).
     * Window events are ignored for the duration: launcher/task-transition
     * flashes fired WHILE THE OVERLAY IS OPEN were overwriting the
     * trigger-time seed mid-session, so close refused the correct reorder and
     * fell back to landing on the home screen. The seed captured at trigger is
     * the source of truth for that whole session.
     */
    private var sessionActive = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        translatorBridge?.onHostAccessibilityEvent(event)
        if (event != null &&
            event.eventType == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            val pkg = event.packageName?.toString()
            if (pkg != null && pkg != packageName && pkg != "com.android.systemui" && !sessionActive) {
                lastForegroundPackage = pkg
            }
        }
    }

    /**
     * Snapshots the app the user is currently using into the close-return
     * tracking, called right before the overlay is launched. Event tracking
     * alone is racy: a freshly (re)started service has no event history, and
     * launcher flashes during task transitions can overwrite a real app — both
     * made close fall back to moveTaskToBack and land on the home screen. At
     * trigger time the active window IS the app being used, so seed from it;
     * the event-tracked value only remains as fallback when there is no active
     * window. Our own overlay window is ignored (pkg == packageName) so a
     * re-trigger over the open overlay keeps the previous seed.
     */
    fun seedForegroundPackageFromActiveWindow() {
        sessionActive = true
        val pkg = rootInActiveWindow?.packageName?.toString() ?: return
        if (pkg == packageName) {
            // Own package (e.g. the translator module screens which ship inside
            // this APK): a package-level value can't name which of our activities
            // the user is on, so rely on the lifecycle-tracked component (never
            // the overlay itself) and clear the stale cross-app value — keeping
            // it made close reorder that other app over the module, "closing" it.
            android.util.Log.d("CircleToSearch", "seedForeground: own $lastForegroundComponent (was pkg=$lastForegroundPackage)")
            lastForegroundPackage = null
            return
        }
        if (pkg != "com.android.systemui") {
            android.util.Log.d("CircleToSearch", "seedForeground: $pkg (was $lastForegroundPackage)")
            lastForegroundPackage = pkg
            lastForegroundComponent = null
        }
    }

    override fun onInterrupt() {}

    /**
     * The a11y service keeps this process alive in the background, so anything the
     * overlay used stays resident unless we release it. React to system pressure:
     * drop the retained capture and the instant-OCR state.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            BitmapRepository.clear()
            InstantOcrStore.clear()
        }
    }

    // --- Hardware button triggers ---
    // Volume-key triggers consume ONLY the events that belong to a trigger
    // gesture. A double-tap-enabled key holds its first tap for the double-tap
    // window: a second tap fires the trigger (no panel, clean screenshot), but
    // an unresolved single tap is replayed as a completely normal volume press
    // (panel included) via AudioManager. Keys with only a hold trigger keep
    // taps fully normal and fire on the hold. Keys with no trigger configured
    // pass everything straight to the system. The power key is intercepted by
    // the system before any app sees it, so power-based triggers are impossible
    // and not offered. HOME is the one exception: a long-press is claimed by
    // us (the release is consumed) because this ROM routes long-press-home
    // into the launcher's contextual search, which fails silently, instead of
    // dispatching assist — so we detect the hold ourselves and a consumed UP
    // prevents the stray "go home".
    private var lastTriggerFiredAt = 0L
    private val keysCurrentlyDown = mutableSetOf<Int>()
    // Long-press volume: timer-based (like HOME) so it works even when the
    // OEM never delivers repeat events. volLongKey is the key currently held
    // (or -1); volLongFired stops further volume ramping once the hold has
    // fired the trigger.
    private var volLongKey = -1
    private var volLongFired = false
    // Double-tap detection: a consumed first DOWN waits out the double-tap
    // window. If a second tap arrives it's a trigger; if the window expires
    // the press is replayed as a NORMAL volume press (panel included), so an
    // ordinary single tap is never swallowed. Maps are keyed by keyCode.
    private val volPendingDownAt = mutableMapOf<Int, Long>()
    private val volResolveRunnables = mutableMapOf<Int, Runnable>()
    private val triggerHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }
    private val volLongRunnable = Runnable {
        if (volLongKey == -1) return@Runnable
        volLongFired = true
        android.util.Log.d("CircleToSearch", "Volume long-press fired")
        fireHardwareTrigger()
    }
    private val homeKeyHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var homeDownEventTime = 0L
    private var homeLongPressTriggered = false
    private val homeLongPressRunnable = Runnable {
        if (homeDownEventTime == 0L) return@Runnable
        homeLongPressTriggered = true
        android.util.Log.d("CircleToSearch", "Home long-press fired (threshold while held)")
        fireHardwareTrigger()
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        // Diagnostic: proves whether key events reach the service at all. Only the
        // trigger-relevant keys are logged to keep logcat readable (tag: CTS-HW).
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == android.view.KeyEvent.KEYCODE_HOME
        ) {
            android.util.Log.d(
                "CTS-HW",
                "onKeyEvent code=$code action=${event.action} repeat=${event.repeatCount} " +
                    "hasTriggers=${keyHasTriggers(code)} long=${longTriggerFor(code)} " +
                    "double=${doubleTapTriggerFor(code)} combo=${prefs.getBoolean(KEY_TRIGGER_VOL_UP_DOWN, false)}",
            )
        }
        when (event.action) {
            android.view.KeyEvent.ACTION_DOWN -> {
                val now = android.os.SystemClock.uptimeMillis()
                // Repeats of a held key.
                if (event.repeatCount != 0) {
                    if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
                        code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                    ) {
                        if (!keyHasTriggers(code)) return false
                        if (volLongFired) return true // hold fired; stop here
                        if (volPendingDownAt.containsKey(code)) {
                            // Holding: this can't be a double-tap anymore.
                            cancelVolPending(code)
                            if (!longTriggerFor(code)) {
                                // No hold trigger on this key → behave like a
                                // normal hold: keep ramping with the panel.
                                replayVolumeStep(code)
                            }
                            // Hold trigger on: wait silently for its timer.
                            return true
                        }
                        // Long-only key: the system owns the repeats (we only
                        // consumed the initial DOWN and replayed it).
                        return false
                    }
                    return false
                }
                if (code == android.view.KeyEvent.KEYCODE_HOME) {
                    homeDownEventTime = event.eventTime
                    homeLongPressTriggered = false
                    homeKeyHandler.removeCallbacks(homeLongPressRunnable)
                    homeKeyHandler.postDelayed(
                        homeLongPressRunnable,
                        android.view.ViewConfiguration.getLongPressTimeout().toLong(),
                    )
                    android.util.Log.d("CircleToSearch", "HOME down observed by a11y filter")
                    return false // short tap must still behave like the Home button
                }
                if (code != android.view.KeyEvent.KEYCODE_VOLUME_UP &&
                    code != android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                ) return false

                // This key has no triggers configured → completely normal.
                if (!keyHasTriggers(code)) return false
                // Right after a trigger, keep everything normal for a moment.
                if (now - lastTriggerFiredAt < KEY_TRIGGER_COOLDOWN_MS) return false

                // Self-heal: this key being still marked down means its UP was
                // missed (screen off mid-press, OEM quirks) — stale state would
                // poison combo detection and the long-press swallow flag.
                if (code in keysCurrentlyDown) {
                    cancelVolPending(code)
                    if (code == volLongKey) {
                        triggerHandler.removeCallbacks(volLongRunnable)
                        volLongKey = -1
                    }
                    volLongFired = false
                }
                keysCurrentlyDown.add(code)

                // Gesture already complete?
                var fire = false
                if (prefs.getBoolean(KEY_TRIGGER_VOL_UP_DOWN, false)) {
                    val other = if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) {
                        android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                    } else {
                        android.view.KeyEvent.KEYCODE_VOLUME_UP
                    }
                    if (other in keysCurrentlyDown) fire = true
                }
                if (!fire && doubleTapTriggerFor(code) && volPendingDownAt.containsKey(code)) {
                    fire = true
                }
                if (fire) {
                    cancelVolPending(code)
                    val other = if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) {
                        android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                    } else {
                        android.view.KeyEvent.KEYCODE_VOLUME_UP
                    }
                    cancelVolPending(other)
                    triggerHandler.removeCallbacks(volLongRunnable)
                    volLongKey = -1
                    fireHardwareTrigger()
                    return true
                }

                if (tapTriggerFor(code)) {
                    // Possibly the first tap of a double-tap: hold the press and
                    // decide after the window (trigger, or replay as normal).
                    scheduleVolResolve(code)
                    if (longTriggerFor(code)) armVolLongPress(code)
                    return true
                }
                // Long-press trigger only: the tap itself must stay normal.
                replayVolumeStep(code)
                armVolLongPress(code)
                return true
            }
            android.view.KeyEvent.ACTION_UP -> {
                if (code == android.view.KeyEvent.KEYCODE_HOME) {
                    homeKeyHandler.removeCallbacks(homeLongPressRunnable)
                    val sawDown = homeDownEventTime != 0L
                    val held = if (sawDown) event.eventTime - homeDownEventTime else 0L
                    val wasLongPress = sawDown &&
                        (homeLongPressTriggered ||
                            held >= android.view.ViewConfiguration.getLongPressTimeout())
                    homeDownEventTime = 0L
                    if (wasLongPress) {
                        if (!homeLongPressTriggered) fireHardwareTrigger()
                        // Consume the release: we handled this press, so the system
                        // must not also run its "go home" on key-up.
                        android.util.Log.d("CircleToSearch", "HOME long-press release consumed")
                        return true
                    }
                    return false // normal short tap → Home behaves as usual
                }
                if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
                    code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                ) {
                    if (code == volLongKey) {
                        triggerHandler.removeCallbacks(volLongRunnable)
                        volLongKey = -1
                    }
                    keysCurrentlyDown.remove(code)
                    // Re-arm long-press only once neither volume key is held anymore.
                    if (android.view.KeyEvent.KEYCODE_VOLUME_UP !in keysCurrentlyDown &&
                        android.view.KeyEvent.KEYCODE_VOLUME_DOWN !in keysCurrentlyDown
                    ) volLongFired = false
                    if (!keyHasTriggers(code)) return false
                    // A pending first tap keeps waiting for its possible second
                    // tap (the resolve timer replays it as normal if none).
                    if (volPendingDownAt.containsKey(code)) return true
                    // Long-only key: pass the release through — the tap itself
                    // was already replayed as a normal press.
                    return false
                }
            }
        }
        // Never consume: system keeps full normal button behavior
        return false
    }

    /** True while at least one trigger toggle exists for this specific key. */
    private fun keyHasTriggers(code: Int): Boolean =
        tapTriggerFor(code) || longTriggerFor(code)

    /** Double-tap (or the both-keys combo, which uses this key as a tap). */
    private fun tapTriggerFor(code: Int): Boolean =
        doubleTapTriggerFor(code) || prefs.getBoolean(KEY_TRIGGER_VOL_UP_DOWN, false)

    private fun doubleTapTriggerFor(code: Int): Boolean =
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) prefs.getBoolean(KEY_TRIGGER_DOUBLE_VOL_UP, false)
        else prefs.getBoolean(KEY_TRIGGER_DOUBLE_VOL_DOWN, false)

    private fun longTriggerFor(code: Int): Boolean =
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) prefs.getBoolean(KEY_TRIGGER_LONG_VOL_UP, false)
        else prefs.getBoolean(KEY_TRIGGER_LONG_VOL_DOWN, false)

    /**
     * Replays a volume step exactly like the physical key would: volume changes
     * AND the system panel appears (FLAG_SHOW_UI). Used for taps/holds that
     * turned out not to be a trigger gesture, so the user loses nothing.
     */
    private fun replayVolumeStep(code: Int) {
        // AOSP signature is (direction, suggestedStreamType, flags) — the two
        // trailing args were once swapped here, which dropped FLAG_SHOW_UI
        // (invisible adjustment on the wrong stream = "tap does nothing").
        audioManager.adjustSuggestedStreamVolume(
            if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP) android.media.AudioManager.ADJUST_RAISE
            else android.media.AudioManager.ADJUST_LOWER,
            android.media.AudioManager.USE_DEFAULT_STREAM_TYPE,
            android.media.AudioManager.FLAG_SHOW_UI or android.media.AudioManager.FLAG_PLAY_SOUND,
        )
    }

    /** Consumes the first tap and waits out the double-tap window. */
    private fun scheduleVolResolve(code: Int) {
        cancelVolPending(code)
        volPendingDownAt[code] = android.os.SystemClock.uptimeMillis()
        val runnable = Runnable {
            volPendingDownAt.remove(code)
            // No second tap arrived → this was a normal single tap: replay it
            // as a regular volume press so the panel and volume behave stock.
            replayVolumeStep(code)
        }
        volResolveRunnables[code] = runnable
        triggerHandler.postDelayed(runnable, KEY_DOUBLE_TAP_MS)
    }

    private fun cancelVolPending(code: Int) {
        volResolveRunnables.remove(code)?.let { triggerHandler.removeCallbacks(it) }
        volPendingDownAt.remove(code)
    }

    private fun armVolLongPress(code: Int) {
        triggerHandler.removeCallbacks(volLongRunnable)
        volLongKey = code
        triggerHandler.postDelayed(volLongRunnable, KEY_VOL_LONG_PRESS_MS)
    }

    /** Distinct click so a fired trigger never feels silent or ambiguous. */
    private fun hapticTriggerFeedback() {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(20)
            }
        } catch (_: Exception) {}
    }

    private fun fireHardwareTrigger() {
        lastTriggerFiredAt = android.os.SystemClock.uptimeMillis()
        // Reset double-tap state so this gesture can't fire a second time
        cancelVolPending(android.view.KeyEvent.KEYCODE_VOLUME_UP)
        cancelVolPending(android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
        hapticTriggerFeedback()
        android.util.Log.d("CircleToSearch", "Hardware button trigger fired")
        performCapture(null)
    }

    /**
     * Translates the screenshot captured when Circle to Search launched using the
     * translator module's overlay (same path as its floating bubble). OCR and
     * translation start immediately; the overlay chrome is drawn after [uiDelayMs],
     * once the caller's UI has been hidden. [onClosed] is invoked when the overlay is
     * dismissed (toolbar close / back press) so the caller can restore its UI. Returns
     * false if the overlay bridge is not running. [tapToCopy] — false when the live
     * screen stays interactive underneath (long-press translate); the result overlay
     * then passes taps through instead of consuming them for word selection.
     */
    fun translateCapturedScreen(
        screenshot: Bitmap,
        uiDelayMs: Long = 0L,
        onClosed: (() -> Unit)? = null,
        tapToCopy: Boolean = true,
    ): Boolean {
        val bridge = translatorBridge ?: return false
        bridge.startCapturedTranslation(screenshot, uiDelayMs, onClosed, tapToCopy)
        return true
    }

    /** Dismisses the translator overlay if active, notifying its return callback. */
    fun closeTranslateOverlay() {
        translatorBridge?.deactivate()
    }

    /**
     * Captures the current screen through the accessibility screenshot API and
     * hands the software bitmap to [onCaptured] (callback thread = the capture
     * executor — callers must hop to the main thread for UI work). No-op below
     * API 30 — callers must handle the callback never arriving.
     */
    fun captureScreenThen(onCaptured: (Bitmap) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            android.util.Log.w("CircleToSearch", "captureScreenThen needs API 30+")
            return
        }
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            executor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    try {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val bitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
                        if (bitmap == null) {
                            hardwareBuffer.close()
                            return
                        }
                        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                        hardwareBuffer.close()
                        if (copy != null) onCaptured(copy)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                override fun onFailure(errorCode: Int) {
                    android.util.Log.e("CircleToSearch", "captureScreenThen failed: $errorCode")
                }
            },
        )
    }

    private var returnToAppSuppressed = false

    /**
     * Set by flows that deliberately launch another app right before closing the
     * overlay (the Lens buttons): the close must not reorder the previous app
     * back over the app that was just launched. Consumed by the next close.
     */
    fun suppressNextReturnToApp() {
        returnToAppSuppressed = true
    }

    /**
     * Closes the overlay by bringing the app in use to the front — never by
     * parking first: on this device moveTaskToBack revealed the LAUNCHER in
     * 5/5 observed closes (whatever the stack, home ends up directly beneath
     * the parked overlay), forcing a home flash plus a repair slide that felt
     * like an app relaunch. Reordering the app's existing task (state intact)
     * with the open animation suppressed makes the app's last frame replace
     * the overlay instantly — "kill the overlay only". The overlay task simply
     * ends up beneath the app, reused via onNewIntent on the next trigger.
     */
    fun closeOverlay(overlay: android.app.Activity) {
        sessionActive = false
        // The overlay is going away: stop an in-flight capture-time OCR scan.
        instantScanJob?.cancel()
        val own = lastForegroundComponent
        val pkg = own?.packageName ?: lastForegroundPackage
        if (returnToAppSuppressed) {
            // A deliberate external launch (Lens) is coming up: never pull the
            // previous app back over it.
            returnToAppSuppressed = false
            overlay.moveTaskToBack(true)
            android.util.Log.d("CircleToSearch", "close: parked (external launch takes precedence)")
            return
        }
        android.util.Log.d("CircleToSearch", "close: target=$pkg own=$own")
        val homePkg = overlay.packageManager
            .resolveActivity(
                android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName
        if (pkg == null || pkg == homePkg) {
            // Opened from the home screen (or nothing tracked): home is the
            // correct destination — just get out of the way.
            overlay.moveTaskToBack(true)
            android.util.Log.d("CircleToSearch", "close: no target, parked")
            return
        }
        // From the overlay's own activity context (proven working for both our
        // own screens and other apps); reorder alone finds the EXISTING task.
        val launch = if (own != null) {
            android.content.Intent().setComponent(own)
        } else {
            overlay.packageManager.getLaunchIntentForPackage(pkg)
        }
        if (launch == null) {
            android.util.Log.w("CircleToSearch", "close: no launch intent for $pkg, parked")
            overlay.moveTaskToBack(true)
            return
        }
        launch.addFlags(
            android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION,
        )
        try {
            // Three layers to kill the task-swap transition (the system plays an
            // app-opening animation on reorder by default, which reads as the
            // app "relaunching" even though the very same instance resumes):
            //  1. FLAG_ACTIVITY_NO_ANIMATION on the intent,
            //  2. ActivityOptions (handled above),
            //  3. transition overrides (API 34+ replacement + classic fallback),
            //     set both before and after the start since OEMs differ on the
            //     honoured call timing.
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                overlay.overrideActivityTransition(
                    android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0,
                )
            }
            overlay.startActivity(
                launch,
                android.app.ActivityOptions.makeCustomAnimation(overlay, 0, 0).toBundle(),
            )
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                overlay.overrideActivityTransition(
                    android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0,
                )
            } else {
                @Suppress("DEPRECATION")
                overlay.overridePendingTransition(0, 0)
            }
            android.util.Log.d("CircleToSearch", "close: brought $pkg to front (no-anim)")
        } catch (e: Exception) {
            android.util.Log.e("CircleToSearch", "close: failed to return to $pkg", e)
            overlay.moveTaskToBack(true)
        }
    }

    /** Fades translator overlay windows during the system back gesture so the
     *  predictive back arrow (drawn below accessibility overlays) stays visible. */
    fun setTranslatorGestureAlpha(alpha: Float) {
        translatorBridge?.setGestureAlpha(alpha)
    }

    /** The default target language for OCR-only plans (no translation rendered). */
    fun defaultTargetLanguage(): dev.davidv.translator.Language? =
        translatorBridge?.defaultTargetLanguage()

    companion object {
        var instance: CircleToSearchAccessibilityService? = null
            private set
            
        private var isFlashlightOn = false // Simple static state tracking
        
        fun triggerCapture() {
            android.util.Log.d("CircleToSearch", "triggerCapture static called. instance=${instance != null}")
            instance?.performCapture(null)
        }

        fun pinArea(bitmap: Bitmap, rect: android.graphics.Rect): Boolean {
            android.util.Log.d("CircleToSearch", "pinArea static called. instance=${instance != null}")
            if (instance == null) return false
            instance?.showPinnedArea(bitmap, rect)
            return true
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        application.registerActivityLifecycleCallbacks(ownActivityTracker)
        // configManager init moved to onServiceConnected or safe lazy? 
        // WindowManager is needed for views which happens in onServiceConnected mostly.
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        runCatching { application.unregisterActivityLifecycleCallbacks(ownActivityTracker) }
        triggerHandler.removeCallbacksAndMessages(null)
        runCatching { translatorBridge?.destroy() }
        translatorBridge = null
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        overlayPrefs.unregisterOnSharedPreferenceChangeListener(overlayPrefsListener)
        
        overlayViews.forEach { view ->
             try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        statusBarView?.let { view ->
            try { windowManager?.removeView(view) } catch (_: Exception) {}
        }
        statusBarView = null
        bottomEdgeViews.forEach { view ->
            try { windowManager?.removeView(view) } catch (_: Exception) {}
        }
        bottomEdgeViews.clear()
        hideBubble()
    }

    /**
     * Forwards a synthetic gesture (tap or swipe) to whatever is underneath an overlay window.
     * The overlay is temporarily made FLAG_NOT_TOUCHABLE so the dispatched stroke reaches the app
     * below instead of being swallowed by our own window.
     */
    private fun forwardPassthroughGesture(
        view: View,
        path: android.graphics.Path,
        durationMs: Long,
    ) {
        val params = view.layoutParams as WindowManager.LayoutParams
        val originalFlags = params.flags
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}

        val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
        val handler = android.os.Handler(android.os.Looper.getMainLooper())

        // The window MUST become touchable again no matter what: if it stayed
        // FLAG_NOT_TOUCHABLE the overlay would silently stop receiving touches and
        // long-press would appear dead until the service rebuilt the views.
        var restored = false
        fun restore() {
            if (restored) return
            restored = true
            handler.post {
                params.flags = originalFlags
                try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
            }
        }

        handler.postDelayed({
            val dispatched = try {
                dispatchGesture(
                    gesture,
                    object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(g: android.accessibilityservice.GestureDescription?) { restore() }
                        override fun onCancelled(g: android.accessibilityservice.GestureDescription?) { restore() }
                    },
                    null,
                )
            } catch (e: Exception) {
                false
            }
            // dispatchGesture returns false when a gesture is already running (or the
            // service can't dispatch): restore immediately instead of waiting forever.
            if (!dispatched) restore()
            // Safety net: never leave the window untouchable for more than a moment.
            handler.postDelayed({ restore() }, durationMs + 600L)
        }, 40)
    }

    /**
     * A transparent trigger zone that sits at a bottom corner (arc) or bottom-centre
     * (semicircle). It is a PURE long-press trigger: every touch inside its box is
     * consumed and nothing is forwarded to the app underneath — forwarding made the
     * window briefly untouchable, which transferred long-presses to whatever was
     * beneath and made the trigger unreliable. When [isPreview] is true it draws a
     * translucent filled shape so the user can see/size it.
     */
    private inner class BottomEdgeOverlayView(
        context: android.content.Context,
        private val shape: BottomEdgeShape,
        private var isPreview: Boolean,
        private val accent: Int,
    ) : android.view.View(context) {

        private val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }

        private val handler = android.os.Handler(android.os.Looper.getMainLooper())
        private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        // Long-press is the FIRST priority of the arcs: a stationary 500ms hold always
        // triggers, and drift within tolerance keeps it alive. Only a decisive drag
        // (beyond swipeHandoffThreshold) hands the gesture to the app beneath — swipes
        // deliberately lose to the long-press.
        private val longPressSlop = touchSlop * 2.5f
        private val swipeHandoffThreshold = touchSlop * 7f
        private val longPressTimeoutMs = 500L
        // Minimum gap between forwarded scroll segments (each one briefly makes the
        // window untouchable and dispatches a synthetic gesture).
        private val scrollForwardIntervalMs = 180L

        private var downX = 0f
        private var downY = 0f
        private var lastScrollRawX = 0f
        private var lastScrollRawY = 0f
        private var lastScrollForwardAt = 0L
        private var longPressConsumed = false
        private var scrollForwarded = false

        private val longPressRunnable = Runnable {
            if (longPressConsumed || scrollForwarded) return@Runnable
            longPressConsumed = true
            hapticClick()
            performCapture(null)
        }

        private fun hapticClick() {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION") vibrator.vibrate(20)
            }
        }

        private fun forwardPath(path: android.graphics.Path, durationMs: Long) {
            forwardPassthroughGesture(this@BottomEdgeOverlayView, path, durationMs)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacksAndMessages(null)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            if (!isPreview) return
            val w = width.toFloat()
            val h = height.toFloat()

            fun buildPath(inset: Float): android.graphics.Path {
                val path = android.graphics.Path()
                when (shape) {
                    BottomEdgeShape.ARC_LEFT -> {
                        // Quarter disc centred on the bottom-left corner of the view.
                        val r = minOf(w, h) - inset
                        path.moveTo(inset, h - inset)
                        path.lineTo(inset, h - inset - r)
                        path.arcTo(
                            android.graphics.RectF(inset - r, h - inset - r, inset + r, h - inset + r),
                            270f, 90f,
                        )
                        path.close()
                    }
                    BottomEdgeShape.ARC_RIGHT -> {
                        // Quarter disc centred on the bottom-right corner of the view.
                        val r = minOf(w, h) - inset
                        path.moveTo(w - inset, h - inset)
                        path.lineTo(w - inset, h - inset - r)
                        path.arcTo(
                            android.graphics.RectF(w - inset - r, h - inset - r, w - inset + r, h - inset + r),
                            270f, -90f,
                        )
                        path.close()
                    }
                    BottomEdgeShape.SEMICIRCLE -> {
                        // Upper half disc centred on the bottom-centre of the view.
                        val r = minOf(w / 2f, h) - inset
                        path.moveTo(w / 2f - r, h - inset)
                        path.arcTo(
                            android.graphics.RectF(w / 2f - r, h - inset - r, w / 2f + r, h - inset + r),
                            180f, 180f,
                        )
                        path.close()
                    }
                }
                return path
            }

            fillPaint.color = android.graphics.Color.argb(
                255, android.graphics.Color.red(accent), android.graphics.Color.green(accent), android.graphics.Color.blue(accent),
            )
            canvas.drawPath(buildPath(0f), fillPaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // Consume the WHOLE bounding box and arm the long-press — it has
                    // first priority: a stationary 500ms hold always triggers.
                    downX = event.x
                    downY = event.y
                    lastScrollRawX = event.rawX
                    lastScrollRawY = event.rawY
                    lastScrollForwardAt = 0L
                    longPressConsumed = false
                    scrollForwarded = false
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressConsumed) return true
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val dist = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                    if (dist > swipeHandoffThreshold && !scrollForwarded) {
                        // Decisive drag (faster/wider than any long-press wobble): cancel
                        // the trigger and hand the gesture to the app beneath so it scrolls.
                        scrollForwarded = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (scrollForwarded) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastScrollForwardAt >= scrollForwardIntervalMs) {
                            lastScrollForwardAt = now
                            val path = android.graphics.Path().apply {
                                moveTo(lastScrollRawX, lastScrollRawY)
                                lineTo(event.rawX, event.rawY)
                            }
                            lastScrollRawX = event.rawX
                            lastScrollRawY = event.rawY
                            forwardPath(path, 120)
                        }
                        return true
                    }
                    if (dist > longPressSlop) {
                        // Drift while holding: re-anchor and keep waiting — long-press wins.
                        downX = event.x
                        downY = event.y
                        lastScrollRawX = event.rawX
                        lastScrollRawY = event.rawY
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (!longPressConsumed && !scrollForwarded) {
                        // Tap: forward so buttons beneath stay clickable.
                        forwardPath(android.graphics.Path().apply { moveTo(event.rawX, event.rawY) }, 50)
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    return true
                }
                else -> return true
            }
        }

        fun setPreview(value: Boolean) {
            if (isPreview != value) {
                isPreview = value
                invalidate()
            }
        }
    }
}

