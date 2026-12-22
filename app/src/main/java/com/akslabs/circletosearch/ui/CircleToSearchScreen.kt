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

package com.akslabs.circletosearch.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Rect
import com.akslabs.circletosearch.AssistSessionService
import com.akslabs.circletosearch.CircleToSearchAccessibilityService
import android.util.Base64
import android.view.Display
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.automirrored.filled.FormatTextdirectionRToL
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.akslabs.circletosearch.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.webkit.WebSettingsCompat
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.key
import com.akslabs.circletosearch.data.PrivacySearchEngine
import com.akslabs.circletosearch.data.SearchEngine
import com.akslabs.circletosearch.ui.components.FriendlyMessageBubble
import com.akslabs.circletosearch.ui.components.searchWithGoogleLens
import com.akslabs.circletosearch.ui.theme.OverlayGradientColors
import com.akslabs.circletosearch.utils.FriendlyMessageManager
import com.akslabs.circletosearch.utils.ImageSearchUploader
import com.akslabs.circletosearch.utils.ImageUtils
import com.akslabs.circletosearch.utils.QrResult
import com.akslabs.circletosearch.utils.QrResultWithBounds
import dev.davidv.translator.localizedName
import com.akslabs.circletosearch.utils.QrScanner
import com.akslabs.circletosearch.ui.qrResultShortLabel
import com.akslabs.circletosearch.utils.InstantOcrScanner
import com.akslabs.circletosearch.utils.InstantOcrStore
import com.akslabs.circletosearch.utils.CameraCaptureContract
import com.akslabs.circletosearch.utils.OcrLanguagePreferences
import com.akslabs.circletosearch.utils.PendingCameraCapture
import com.akslabs.circletosearch.utils.UIPreferences
import com.akslabs.circletosearch.ui.components.MoreAppsBottomSheet
import com.akslabs.circletosearch.ui.components.DonateBottomSheet
import com.akslabs.circletosearch.ui.components.ImageSourceSheet
import dev.davidv.translator.TranslatorApplication
import dev.davidv.translator.ui.components.DetectedRegions
import dev.davidv.translator.ui.components.ImageWordSelection
import dev.davidv.translator.ui.components.ScanAnimationOverlay
import dev.davidv.translator.ui.components.WordSelectionOverlay
import android.net.Uri
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import androidx.webkit.WebViewFeature
import androidx.webkit.UserAgentMetadata
import com.akslabs.circletosearch.utils.AiChatUploader
import com.akslabs.circletosearch.utils.EncodedImage
import kotlin.math.max
import kotlin.math.min
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.PushPin

/** Lets the Circle to Search UI finish closing before the translator overlay draws. */
private const val TRANSLATE_TRIGGER_DELAY_MS = 400L

/** Lets the Circle to Search chrome hide before the translator overlay draws. */
private const val TRANSLATE_HIDE_DELAY_MS = 150L

/**
 * How long a launched camera capture is waited on for bytes.
 *
 * Generous on purpose: cameras that show a close/check preview keep the shot in
 * memory and only write it to our URI when the user taps check, which is easily a
 * minute after launch. Giving up early is what used to drop the photo — and the wait
 * is cheap, because a poll that ends without bytes now leaves the slot intact for
 * the next resume instead of destroying it.
 */
private const val CAPTURE_WAIT_MS = 120_000L

/**
 * Fit (contain) mapping for a bitmap centered in a view — the app-side mirror of the
 * module's internal fitTransform, which the word/scan overlays use. Unit-agnostic: pass
 * view/image sizes in px (crop path) or dp (chip path) consistently for both.
 */
private class FitMapping(val scale: Float, val offsetX: Float, val offsetY: Float) {
    fun unmapX(x: Float) = (x - offsetX) / scale
    fun unmapY(y: Float) = (y - offsetY) / scale
}

private fun fitMapping(viewW: Float, viewH: Float, imageW: Float, imageH: Float): FitMapping {
    val scale = min(viewW / imageW, viewH / imageH)
    return FitMapping(scale, (viewW - imageW * scale) / 2f, (viewH - imageH * scale) / 2f)
}

/**
 * Maps a screen-space rect into bitmap space for the ContentScale.Fit display, clamping to
 * the bitmap. For screen captures (bitmap size == view size) this is the identity.
 */
private fun fitCrop(
    rect: android.graphics.Rect,
    t: FitMapping,
    imageW: Int,
    imageH: Int,
): android.graphics.Rect =
    android.graphics.Rect(
        t.unmapX(rect.left.toFloat()).toInt().coerceIn(0, imageW),
        t.unmapY(rect.top.toFloat()).toInt().coerceIn(0, imageH),
        t.unmapX(rect.right.toFloat()).toInt().coerceIn(0, imageW),
        t.unmapY(rect.bottom.toFloat()).toInt().coerceIn(0, imageH),
    )

/**
 * Smooths raw pointer samples into a flowing curve (Catmull-Rom → cubic bezier),
 * so the drawn circle reads as a soft neon stroke instead of a jagged polyline.
 * With fewer than 3 points it falls back to straight segments.
 */
private fun buildSmoothPath(points: List<Offset>): Path {
    val path = Path()
    val n = points.size
    if (n == 0) return path
    if (n < 3) {
        path.moveTo(points[0].x, points[0].y)
        for (i in 1 until n) path.lineTo(points[i].x, points[i].y)
        return path
    }
    path.moveTo(points[0].x, points[0].y)
    for (i in 0 until n - 1) {
        val p0 = points[if (i - 1 < 0) 0 else i - 1]
        val p1 = points[i]
        val p2 = points[i + 1]
        val p3 = points[if (i + 2 >= n) n - 1 else i + 2]
        val c1x = p1.x + (p2.x - p0.x) / 6f
        val c1y = p1.y + (p2.y - p0.y) / 6f
        val c2x = p2.x - (p3.x - p1.x) / 6f
        val c2y = p2.y - (p3.y - p1.y) / 6f
        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
    return path
}

/**
 * Cyclic interpolation over the Google palette for a flowing border gradient:
 * t wraps at 1.0 and the palette starts/ends on blue, so the loop is seamless.
 */
private fun flowingGoogleColor(t: Float): Color {
    val p = OverlayGradientColors
    val x = (((t % 1f) + 1f) % 1f) * (p.size - 1)
    val i = x.toInt().coerceAtMost(p.size - 2)
    val f = x - i
    val a = p[i]
    val b = p[i + 1]
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f
    )
}

/**
 * Screen-edge border: the classic thin 2dp Google-gradient line over a thin
 * blurred neon glow whose colors FLOW around the border and breathe in
 * brightness. Isolated composable so the per-frame animation only
 * recomputes itself, not the whole overlay screen.
 */
@Composable
private fun AnimatedNeonBorder(
    visible: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(animationSpec = tween(700))
    ) {
        val transition = rememberInfiniteTransition(label = "BorderGlow")
        // Colors travel around the border — one full loop every 7s.
        val flowPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(7000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "BorderFlow"
        )
        // White light-chase racing around the edge, one lap every 2.6s.
        val chasePhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "BorderChase"
        )
        // Glow brightness breathes. Read inside graphicsLayer = draw phase
        // only, so the pulse never triggers recomposition by itself.
        val glowAlpha by transition.animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = androidx.compose.animation.core.EaseInOut),
                repeatMode = RepeatMode.Reverse
            ),
            label = "BorderPulse"
        )
        // 33 stops for smooth angular interpolation (17 banded visibly); each
        // stop blends its flowing Google color toward white under the chase, so
        // the light reads on BOTH the crisp line and the blurred glow.
        val borderBrush = Brush.sweepGradient(
            *Array(33) { i ->
                val t = i / 32f
                val base = flowingGoogleColor(t + flowPhase)
                val raw = kotlin.math.abs(t - chasePhase)
                val d = minOf(raw, 1f - raw)
                val c = (1f - d / 0.09f).coerceIn(0f, 1f)
                val smooth = c * c
                t to (if (smooth <= 0.001f) base else Color(
                    red = base.red + (1f - base.red) * smooth,
                    green = base.green + (1f - base.green) * smooth,
                    blue = base.blue + (1f - base.blue) * smooth,
                    alpha = base.alpha + (1f - base.alpha) * smooth
                ))
            }
        )
        Box(modifier = Modifier.fillMaxSize()) {
            // Blurred thin glow (API 31+): light emitting from the border line
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = glowAlpha
                            renderEffect = android.graphics.RenderEffect
                                .createBlurEffect(12f, 12f, android.graphics.Shader.TileMode.CLAMP)
                                .asComposeRenderEffect()
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        }
                        .border(width = 3.dp, brush = borderBrush, shape = shape)
                )
            }
            // Same old thin crisp line on top, flowing with the same colors
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(width = 2.dp, brush = borderBrush, shape = shape)
            )
        }
    }
}

/**
 * The device's physical screen corner radii in px: upper-left, upper-right,
 * lower-right, lower-left. `Display.getRoundedCorner` (Android 12+) reports the
 * real bezel radius per corner and returns null where the screen is rectangular;
 * older OEM builds usually expose the physical radius as an `android` framework
 * dimen. Every unresolved path yields 0, so the overlay border follows the true
 * screen shape on any device.
 */
private fun deviceCornerRadiiPx(context: android.content.Context): FloatArray {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val display = context.display
            ?: (context as? android.app.Activity)?.windowManager?.let {
                @Suppress("DEPRECATION")
                it.defaultDisplay
            }
        if (display != null) {
            fun radiusAt(position: Int): Float =
                display.getRoundedCorner(position)?.radius?.toFloat() ?: 0f
            return floatArrayOf(
                radiusAt(android.view.RoundedCorner.POSITION_TOP_LEFT),
                radiusAt(android.view.RoundedCorner.POSITION_TOP_RIGHT),
                radiusAt(android.view.RoundedCorner.POSITION_BOTTOM_RIGHT),
                radiusAt(android.view.RoundedCorner.POSITION_BOTTOM_LEFT),
            )
        }
    }
    val id = context.resources.getIdentifier("rounded_corner_radius", "dimen", "android")
    val r = if (id != 0) context.resources.getDimension(id) else 0f
    return floatArrayOf(r, r, r, r)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CircleToSearchScreen(
    capturedScreenshot: Bitmap?,
    onClose: () -> Unit,
    searchModeOverride: Boolean? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Border shape follows the physical screen corners (rounded bezel vs.
    // rectangular) so the overlay outline matches the device on any screen ratio.
    val density = LocalDensity.current
    val deviceCornerShape = remember(density, context) {
        val radii = deviceCornerRadiiPx(context)
        with(density) {
            RoundedCornerShape(
                topStart = radii[0].toDp(),
                topEnd = radii[1].toDp(),
                bottomEnd = radii[2].toDp(),
                bottomStart = radii[3].toDp(),
            )
        }
    }

    // Upload flow: the user can swap the canvas for a gallery image and run Circle to
    // Search on it. Keyed on the capture param so a fresh capture supersedes a pick.
    var uploadedImage by remember(capturedScreenshot) { mutableStateOf<Bitmap?>(null) }
    val screenshot = uploadedImage ?: capturedScreenshot

    // Pixel size of the canvas layer — the image-fit mapping (crop-to-search, chips) needs it.
    var canvasSizePx by remember { mutableStateOf(IntSize.Zero) }

    // Camera-or-gallery sheet behind the Gallery button.
    var showImageSource by remember { mutableStateOf(false) }

    /** Decodes a picked/captured image into the canvas. Shared by the sheet, the
     *  system picker and the camera so all three behave identically.
     *  [deleteAfter] is the camera's temp file: released once decoded, since the
     *  bitmap is already in memory and the file would otherwise linger in cache. */
    fun loadPickedImage(uri: android.net.Uri, deleteAfter: java.io.File? = null) {
        val maxPixels = 12 * 1000 * 1000
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val picked = ImageUtils.loadImageUri(context, uri, maxPixels)
            deleteAfter?.delete()
            if (picked != null) {
                withContext(Dispatchers.Main) {
                    showImageSource = false
                    uploadedImage = picked
                }
            } else {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.toast_image_load_failed),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            loadPickedImage(uri)
        }
    }

    // The APK declares CAMERA — inherited from the bundled translator module's
    // CameraX live camera — so the row-2 Camera button can only use the module's
    // live camera once that grant exists.
    fun hasCameraPermission(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    // True once a capture has reached the canvas. A camera can deliver its photo
    // through two channels (the file it wrote, or the result intent); this keeps
    // the first one from being replaced by the second.
    var captureDelivered by remember { mutableStateOf(false) }

    // Guards against two poll loops racing over the same slot (resume fires often:
    // the camera covers this window and hands it back through a stop/start cycle).
    // An AtomicBoolean rather than Compose state: this is bookkeeping, and flipping it
    // must not schedule a recomposition from a background thread.
    val capturePollActive = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    /**
     * Collects the photo the camera wrote into our FileProvider slot.
     *
     * This overlay is `singleInstance`, so the platform starts the camera in a task
     * of its own and answers the result request immediately with `RESULT_CANCELED`,
     * before any photo exists (see `ActivityStarter.sendNewTaskResultRequestIfNeeded`).
     * The file is therefore the only channel, and it is written *very* late on some
     * cameras: the LineageOS camera keeps the shot in memory and only copies it into
     * our URI when the user taps the check button, which can be a minute after launch
     * and long after this overlay resumed.
     *
     * Two things follow, and both are load-bearing:
     *
     *  - The slot must be re-granted while waiting. The URI grant is what lets the
     *    camera open our FileProvider at all, and it does not survive the overlay
     *    being recreated in the background. Without the re-grant the camera crashes
     *    on confirm with `Permission Denial: writing ...fileprovider...`.
     *  - The slot must NOT be torn down for being empty. 0 bytes is the normal state
     *    until the user confirms; deleting it then is what silently lost the photo
     *    and dropped the user back on the image-source sheet.
     *
     * So: poll while a capture is in flight, re-granting each tick, and only stop when
     * bytes appear (decode them) or the wait expires (leave the slot alone — a later
     * resume picks it up again).
     */
    fun collectPendingCapture() {
        val (uri, file) = PendingCameraCapture.peek(context) ?: return
        if (file == null) return
        // Another poll loop may already be waiting on this same slot.
        if (!capturePollActive.compareAndSet(false, true)) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // Poll until the file stops growing: a camera that is still saving
                // produces a lengthening file, a settled one is safe to decode. The
                // slot is left untouched throughout, so the camera never loses its
                // target.
                var lastLength = -1L
                var stablePolls = 0
                val deadline = System.currentTimeMillis() + CAPTURE_WAIT_MS
                while (System.currentTimeMillis() < deadline) {
                    // Abandon if the slot was consumed or replaced (a second capture
                    // was started while this one was still waiting) — the newer one
                    // owns the slot.
                    if (PendingCameraCapture.peek(context)?.first?.toString() != uri.toString()) return@launch
                    // Keep the camera's write access alive: it may not save for a
                    // minute, and this overlay was recreated in the meantime.
                    PendingCameraCapture.regrant(context)
                    val length = file.length()
                    if (length > 0L) {
                        if (length == lastLength) {
                            if (++stablePolls >= 2) break
                        } else {
                            stablePolls = 0
                        }
                        lastLength = length
                    }
                    kotlinx.coroutines.delay(200)
                }
                val written = PendingCameraCapture.takeWritten(context)
                if (written == null) {
                    // Not a failure — the camera simply has not written yet. Keep the
                    // slot so the photo is still collected once it lands (this loop
                    // or the next resume will find it).
                    android.util.Log.d(
                        "CircleToSearch",
                        "Camera capture still empty at ${file.absolutePath}; keeping slot",
                    )
                    return@launch
                }
                android.util.Log.d(
                    "CircleToSearch",
                    "Camera capture collected from disk: ${written.second.length()} bytes",
                )
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    // A capture means the picker is done; make sure the sheet can't be
                    // sitting on screen over the new image.
                    showImageSource = false
                    captureDelivered = true
                    loadPickedImage(Uri.fromFile(written.second), deleteAfter = written.second)
                }
            } finally {
                capturePollActive.set(false)
            }
        }
    }

    // Runs on every return to the foreground (the camera covers this window and hands
    // it back through a stop/start cycle) and once when the overlay is first composed
    // — which also covers the activity being recreated while the camera was up.
    //
    // The grant is re-applied FIRST, before anything looks at the file: recreation
    // drops it, and the camera cannot save without it (it crashes on confirm with
    // `Permission Denial: writing ...fileprovider...`). Doing this on resume means the
    // window is reopened before the user can even reach the camera's check button.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (PendingCameraCapture.hasPending(context)) {
            PendingCameraCapture.regrant(context)
            collectPendingCapture()
        }
        onPauseOrDispose { }
    }

    // Held outside the launcher so the permission answer can resume the capture the
    // user asked for, in the same tap.
    var captureAfterPermission by remember { mutableStateOf(false) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            captureAfterPermission = true
        } else {
            showImageSource = false
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.picker_camera_permission_denied),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // The output URI/file live in PendingCameraCapture, NOT in remember: launching a
    // camera app puts this bitmap-heavy overlay in the background and the activity is
    // routinely recreated while the user frames the shot. A `remember`-ed URI would
    // die with that recreation, so the slot is persisted instead.
    //
    // This launcher can never be the main path here: because the overlay is
    // `singleInstance`, the platform starts the camera in its own task and answers
    // this request with RESULT_CANCELED *immediately*, while the camera is still on
    // screen and has written nothing. Consuming the slot on that answer — which an
    // earlier version did — unlinked the 0-byte temp file a moment before the camera
    // saved into it, so the photo vanished and the user only saw the picker again.
    // A non-OK answer therefore never touches the slot; only [collectPendingCapture]
    // reads it, once there are bytes on disk. What remains here is the RESULT_OK
    // path for cameras that do return a result and for photos returned in the intent.
    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        showImageSource = false
        if (bitmap != null) {
            uploadedImage = bitmap
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.toast_image_load_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /** Starts the system camera to capture a preview bitmap. */
    fun launchSystemCapture() {
        showImageSource = false
        try {
            cameraPreviewLauncher.launch(null)
        } catch (e: SecurityException) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } catch (e: ActivityNotFoundException) {
            showImageSource = false
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.picker_no_camera),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            pickImageLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (e: Exception) {
            showImageSource = false
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.picker_camera_unavailable),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    LaunchedEffect(captureAfterPermission) {
        if (captureAfterPermission) {
            captureAfterPermission = false
            launchSystemCapture()
        }
    }

    
    // Initialize preferences
    val uiPreferences = remember { UIPreferences(context) }
    
    // Reactive search method state — observed via flow so it is always in sync
    // with whatever set it (home screen, settings sheet, or accessibility actions).
    // Reading from the flow avoids the SharedPreferences in-memory cache lag
    // that occurs when a write comes from a different activity instance.
    val isGoogleLensOnly by uiPreferences.observeUseGoogleLensOnly()
        .collectAsState(initial = uiPreferences.isUseGoogleLensOnly())

    // Visual search method: "multi" | "lens" | "ask" | "off" (see UIPreferences).
    val searchMethodPref by uiPreferences.observeSearchMethod()
        .collectAsState(initial = uiPreferences.getSearchMethod())
    val askEveryTime by uiPreferences.observeAskEveryTime()
        .collectAsState(initial = uiPreferences.isAskEveryTime())
    val visualSearchOff by uiPreferences.observeVisualSearchOff()
        .collectAsState(initial = uiPreferences.isVisualSearchOff())


    // New Sheet States
    var showMoreAppsSheet by remember { mutableStateOf(false) }
    var showDonateSheet by remember { mutableStateOf(false) }

    // Circle to Search's OCR language whitelist (empty = auto-detect all).
    // Read once per overlay open; writes from the sheet land in the pref store
    // and this state, so the next screenshot OCR picks them up immediately.
    var showOcrLangDialog by remember { mutableStateOf(false) }
    var ocrCheckedLanguages by remember { mutableStateOf(OcrLanguagePreferences.getChecked(context)) }
    // Bumped when the user closes the language picker with a changed selection:
    // the instant OCR must re-run over the current capture with the new
    // whitelist instead of keeping words recognized under the old one.
    var ocrScanGeneration by remember { mutableStateOf(0) }

    // Material You logic for colors
    val isDark = isSystemInDarkTheme()
    val dynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        dynamicColor && isDark -> dynamicDarkColorScheme(context)
        dynamicColor && !isDark -> dynamicLightColorScheme(context)
        else -> MaterialTheme.colorScheme // Fallback standard
    }
    //Colors for dark theme
    val barBgColor = if (isDark) Color(0xFF0D0D0D) else colorScheme.surface
    val bubbleColor = if (isDark) Color(0xFF1F1F1F) else colorScheme.secondaryContainer.copy(alpha = 0.9f)
    val contentColor = if (isDark) Color.White else colorScheme.onSecondaryContainer

    // Publish the exact CTS bottom-bar colors so the translate toolbar matches them
    // pixel-for-pixel (the overlay can't read the Compose theme directly).
    androidx.compose.runtime.SideEffect {
        dev.davidv.translator.overlayChrome.OverlayChromeFactory.appBarContainerColor =
            colorScheme.surfaceContainerLow.toArgb()
        dev.davidv.translator.overlayChrome.OverlayChromeFactory.appPillColor =
            colorScheme.surfaceContainerLowest.toArgb()
    }

    //Haptic feedback
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    //Slide-in animation
    var isUIVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isUIVisible = true // Déclenche l'animation à l'ouverture
    }

    // Search Engines Order Logic
    val preferredOrder = remember(uiPreferences.getSearchEngineOrder()) {
        val allEngines = SearchEngine.values()
        val orderString = uiPreferences.getSearchEngineOrder()
        if (orderString == null) allEngines
        else {
            val preferredNames = orderString.split(",")
            val ordered = mutableListOf<SearchEngine>()
            preferredNames.forEach { name ->
                allEngines.find { it.name == name }?.let { ordered.add(it) }
            }
            allEngines.forEach { if (!ordered.contains(it)) ordered.add(it) }
            ordered
        }
    }
    val searchEngines = preferredOrder
    
    // Support Settings Sheet
    var showSettingsScreen by remember { mutableStateOf(false) }

    // Friendly Message State
    var friendlyMessage by remember { mutableStateOf("") }
    var isMessageVisible by remember { mutableStateOf(false) }
    
    // Resizing state
    var isResizing by remember { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf<String?>(null) } // "tl", "tr", "bl", "br"
    
    // QR Scanner state
    var showQrSheet by remember { mutableStateOf(false) }
    var qrScanBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var detectedQrCodes by remember { mutableStateOf<List<QrResultWithBounds>>(emptyList()) }
    var selectedQrResult by remember { mutableStateOf<QrResultWithBounds?>(null) }
    
    // Phase 44: Smart Entity Extractor
    // SmartScan runs automatically: when the instant OCR for a capture finishes, its
    // words are handed to the entity extractor (see LaunchedEffect below) and chips
    // appear over the capture. isEntityExtractMode itself stays the MANUAL focused
    // mode (bottom-bar button, currently commented out) that hides the other UI and
    // exits on tap — the automatic chips do not need it.
    var isEntityExtractMode by remember { mutableStateOf(false) }
    var detectedEntities by remember { mutableStateOf<List<SmartEntity>>(emptyList()) }
    var isExtractingEntities by remember { mutableStateOf(false) }
    // Bumped whenever the canvas image changes so an in-flight SmartScan can't deliver
    // entities extracted for the previous image.
    var entityScanGeneration by remember { mutableStateOf(0) }
    
    LaunchedEffect(Unit) {
        if (uiPreferences.isShowFriendlyMessages()) {
            val manager = FriendlyMessageManager(context)
            friendlyMessage = manager.getNextMessage()
            delay(500) // Small delay for smooth entrance
            isMessageVisible = true
            delay(4000) // Show for 4 seconds
            isMessageVisible = false
        }
    }

    // Search State
    var selectedEngine by remember(searchEngines) { mutableStateOf<SearchEngine>(searchEngines.first()) }
    var searchUrl by remember { mutableStateOf<String?>(null) }
    var pageBackgroundColor by remember { mutableStateOf(Color.White) }
    var refreshingEngine by remember { mutableStateOf<SearchEngine?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    
    // Desktop Mode - Per Tab
    // We use a set to track which engines are in desktop mode
    val initialDesktopMode = uiPreferences.isDesktopMode() // Global default
    var desktopModeEngines by remember { mutableStateOf<Set<SearchEngine>>(if(initialDesktopMode) searchEngines.toSet() else emptySet()) }
    
    var isDarkMode by remember { mutableStateOf(uiPreferences.isDarkMode()) }
    var showGradientBorder by remember { mutableStateOf(uiPreferences.isShowGradientBorder()) }
    
    // Back gesture handler for QR sheet
    // We use a high-priority check or ensure it's at the very top of the hierarchy
    BackHandler(enabled = showQrSheet) {
        showQrSheet = false
        selectedQrResult = null
    }

    // Track initialized engines for Smart Loading
    val initializedEngines = remember { mutableStateListOf<SearchEngine>() }

    // Multi-search preloading: engines the user turned off don't auto-load —
    // their tab shows a manual-load placeholder instead. Mirrored in state so
    // toggling from the placeholder updates the sheet immediately.
    var preloadEnabled by remember(searchEngines) {
        mutableStateOf(searchEngines.associateWith { uiPreferences.isPreloadEnabled(it) })
    }

    // Search-time snapshot of which engines auto-load this session, so a
    // mid-session preference flip can't leave a pending tab hanging on the
    // loader with nothing ever initializing it.
    var autoLoadEngines by remember { mutableStateOf(emptySet<SearchEngine>()) }

    // Keep the tab strip background equal to the webpage's own background so
    // the sheet never shows a Material color that clashes with the page.
    fun samplePageBackgroundColor(view: WebView?) {
        if (view == null) return
        val js = "(function(){var b=getComputedStyle(document.body).backgroundColor;" +
            "if(b==='rgba(0, 0, 0, 0)'||b==='transparent'){b=getComputedStyle(document.documentElement).backgroundColor;}" +
            "return b;})()"
        val parse: (String) -> Unit = { raw ->
            val m = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\s*\)""").find(raw.trim('"'))
            if (m != null) {
                val a = m.groupValues[4].toFloatOrNull() ?: 1f
                if (a > 0f) {
                    val r = m.groupValues[1].toInt() / 255f
                    val g = m.groupValues[2].toInt() / 255f
                    val b = m.groupValues[3].toInt() / 255f
                    val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    // Accept the page's own color only when it's clearly white or
                    // clearly dark. Mid-tones (the "greyish header" cases) fall
                    // back to a clean white chrome.
                    pageBackgroundColor = if (luminance > 0.88f || luminance < 0.18f) {
                        Color(red = r, green = g, blue = b)
                    } else {
                        Color.White
                    }
                }
            }
        }
        try {
            view.evaluateJavascript(js) { raw -> parse(raw ?: "") }
            view.postDelayed({
                try { view.evaluateJavascript(js) { raw -> parse(raw ?: "") } } catch (_: Exception) {}
            }, 800L)
        } catch (_: Exception) {}
    }
    
    // Save global preference if user toggles it for the MAIN engine (Google) - Optional choice, 
    // or we just keep it per session. Let's keep it simple: no auto-save of per-tab state to verify complex persistence yet.
    // simpler: If user toggles, we just update the state.
    
    // Shared browser-style actions for the search WebViews (visual search + privacy
    // web search): clipboard, external browser, sharing, image download, and the
    // positioned long-press menu itself.
    fun copyText(text: String) {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("url", text))
    }

    fun openExternally(url: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun shareUrl(url: String) {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, url)
        }
        runCatching {
            context.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun downloadImage(url: String, userAgent: String) {
        val name = url.substringAfterLast('/').substringBefore('?')
            .ifBlank { "image.jpg" }
            .let { if ('.' in it) it else "$it.jpg" }
        val request = android.app.DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setDescription("Circle to Search")
            .setNotificationVisibility(
                android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
            )
            .setDestinationInExternalPublicDir(
                android.os.Environment.DIRECTORY_PICTURES,
                "CircleToSearch/$name",
            )
        android.webkit.CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
        request.addRequestHeader("User-Agent", userAgent)
        (context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager)
            ?.enqueue(request)
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.web_menu_image_saved),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    fun showWebViewMenu(
        anchor: android.view.View,
        touchX: Int,
        touchY: Int,
        actions: List<Pair<String, () -> Unit>>,
        onOpenInWebView: (String) -> Unit,
    ) {
        val popup = android.widget.ListPopupWindow(context)
        popup.anchorView = anchor
        popup.horizontalOffset = touchX
        popup.verticalOffset = touchY
        val longest = actions.maxOfOrNull { it.first } ?: ""
        val item = android.view.LayoutInflater.from(context)
            .inflate(android.R.layout.simple_list_item_1, null)
        (item as? android.widget.TextView)?.text = longest
        item.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
        )
        val density = context.resources.displayMetrics.density
        // Deliberately wider than the longest label (+50% + 48dp): the popup's own
        // background insets eat into the measured width, and users prefer generous
        // over truncated.
        val width = item.measuredWidth +
            (item.measuredWidth * 0.5f).toInt() +
            (48 * density).toInt()
        popup.setContentWidth(width)
        // Clamp near the right screen edge so the menu never clips off-screen.
        popup.horizontalOffset =
            (touchX + width)
                .coerceAtMost(context.resources.displayMetrics.widthPixels - width - 8)
                .coerceAtLeast(0)
        popup.setAdapter(
            android.widget.ArrayAdapter(
                context,
                android.R.layout.simple_list_item_1,
                actions.map { it.first },
            )
        )
        popup.setOnItemClickListener { _, _, position, _ ->
            popup.dismiss()
            actions[position].second()
        }
        runCatching { popup.show() }
    }

    // Helper to check desktop mode. Brave Leo always wants the desktop UA: the
    // mobile-UA /ask serves a composer-less landing state (device-tested —
    // autopost died at attach-failed on a "blank home page"), while the desktop
    // layout is what the autopost selectors were verified against.
    fun isDesktop(engine: SearchEngine) =
        desktopModeEngines.contains(engine) || engine is SearchEngine.BraveLeo
    
    // Removed auto-save of isDesktopMode for now as it is complex with per-tab
    // We could save "If ALL are desktop" or just the active one? 
    // User requested "depending on opened tab", so per-session state is safer.
    
    LaunchedEffect(isDarkMode) {
        uiPreferences.setDarkMode(isDarkMode)
    }
    
    LaunchedEffect(showGradientBorder) {
        uiPreferences.setShowGradientBorder(showGradientBorder)
    }
    
    // Cache for preloaded URLs to avoid re-uploading/re-generating
    val preloadedUrls = remember { mutableMapOf<SearchEngine, String>() }

    // AI-chat engines (aiChatUrl != null, Phase 1: Duck.ai) don't take a hosted
    // URL — they take the encoded image + prompt directly. Payloads persist per
    // engine until the console reports "sent", because page loads are not
    // one-shot: redirects, reloads and login flows each get a fresh injection
    // attempt. Cleared with the rest of the per-circle state on a new circle.
    val aiAutopostPending =
        remember { mutableMapOf<SearchEngine, Pair<EncodedImage, String>>() }

    // WebView Cache
    val webViews = remember { mutableMapOf<SearchEngine, WebView>() }

    // Privacy web search ("Web search" in the text-selection bar): a compact engine picker,
    // then an in-app results sheet with one tab per privacy engine — same tabular UI as the
    // visual-search sheet. Tabs are NOT preloaded: a tab's WebView is created and loaded only
    // when the user opens that tab, then kept alive; each reloads only when the query changes
    // (never on navigation inside the results).
    var showWebSearchPicker by remember { mutableStateOf(false) }
    var webSearchQuery by remember { mutableStateOf<String?>(null) }
    var webSearchEngine by remember { mutableStateOf<PrivacySearchEngine?>(null) }
    var webSearchPageBg by remember { mutableStateOf(Color.White) }
    // Privacy web-search tab order: user-arranged via Additional settings → "Rearrange
    // web search tabs"; engines missing from the pref keep their default order at the end.
    val webSearchEngines = remember {
        val all = PrivacySearchEngine.values()
        val preferred = uiPreferences.getWebEngineOrder()?.split(",")?.mapNotNull { name ->
            all.find { it.name == name }
        } ?: emptyList()
        preferred + all.filter { !preferred.contains(it) }
    }
    val webSearchInitialized = remember { mutableStateListOf<PrivacySearchEngine>() }
    val webSearchViews = remember { mutableMapOf<PrivacySearchEngine, WebView>() }
    val webSearchLoadedQuery = remember { mutableMapOf<PrivacySearchEngine, String>() }

    // "Ask every time" state: the dock waits for the user's method pick.
    var askConfirmVisible by remember { mutableStateOf(false) }
    var lastRanBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastRanMethod by remember { mutableStateOf<String?>(null) }

    // Clears the pull-to-refresh spinner once the refreshed tab finishes loading.
    fun clearRefreshIfDone(view: WebView?) {
        val re = refreshingEngine
        if (view != null && re != null && view === webViews[re]) refreshingEngine = null
    }

    // Marks whether a tab has something to load: a hosted URL, or an AI-chat
    // payload (encoded image + prompt) waiting to be sent.
    fun tabHasContent(engine: SearchEngine): Boolean =
        preloadedUrls.containsKey(engine) ||
            (engine.aiChatUrl != null && aiAutopostPending.containsKey(engine))

    val AI_AUTOPOST_TAG = "ai-autopost"
    val DIRECT_UPLOAD_TAG = "direct-upload"

    // AI-chat tabs rendered with the desktop UA ship no (or a desktop) viewport
    // meta, so the WebView lays the page out at ~980px and zooms out — a tiny UI.
    // Force device-width so the site's own responsive layout applies (verified
    // on-device: innerWidth 980 → 411, composer back at phone size). Host engines
    // are untouched.
    fun maybeFixAiViewport(view: WebView?, url: String?) {
        if (view == null) return
        val engine = webViews.entries.firstOrNull { it.value === view }?.key ?: return
        if (engine.aiChatUrl == null) return
        view.evaluateJavascript(
            """(function() {
                var m = document.querySelector('meta[name=viewport]');
                if (m && (m.content || '').indexOf('device-width') >= 0) return;
                if (!m) {
                    m = document.createElement('meta');
                    m.name = 'viewport';
                    document.head.appendChild(m);
                }
                m.content = 'width=device-width, initial-scale=1';
            })()""",
            null,
        )
    }

    // AI tab injection, called from EVERY WebViewClient that can be attached to a
    // tab (the factory client and both dark-mode swap clients) — each
    // onPageFinished gets an attempt; the script's window.__stAutopost flag keeps
    // it to one run per document, and the payload is consumed only on "sent".
    fun maybeInjectAiAutopost(view: WebView?, url: String?) {
        if (view == null || view.tag != AI_AUTOPOST_TAG) return
        val engine = webViews.entries.firstOrNull { it.value === view }?.key ?: return
        val payload = aiAutopostPending[engine] ?: return
        Log.d("AiChat", "Injecting autopost for ${engine.name}")
        view.evaluateJavascript(
            AiChatUploader.autopostScript(engine, payload.first, payload.second),
            null,
        )
    }
    
    // Update User Agent dynamically when desktop mode changes for a specific engine
    // This is now handled in the AndroidView update block or individual engine effects
    // BUT we need to force reload if the state changes.
    LaunchedEffect(desktopModeEngines) {
        webViews.forEach { (engine, wv) ->
             // isDesktop() includes Brave Leo's always-desktop requirement, so
             // toggling desktop mode can't strip its UA (which would reload it
             // into the composer-less mobile /ask).
             val wantsDesktop = isDesktop(engine)
             val newUserAgent = if (wantsDesktop) {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            } else {
                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            }

            if (wv.settings.userAgentString != newUserAgent) {
                wv.settings.userAgentString = newUserAgent
                wv.reload()
                android.util.Log.d("CircleToSearch", "Desktop mode changed for $engine - Reloaded")
            }
        }
    }
    
    // Update WebViews when dark mode changes
    LaunchedEffect(isDarkMode) {
        webViews.forEach { (engine, wv) ->
            try {
                // Update WebViewClient for dark mode. AI-chat tabs (aiChatUrl !=
                // null) never get the invert CSS — they have their own dark theme
                // and inverting turns it light.
                if (isDarkMode && engine.aiChatUrl == null) {
                    wv.webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            samplePageBackgroundColor(view)
                            clearRefreshIfDone(view)
                            maybeFixAiViewport(view, url)
                            maybeInjectAiAutopost(view, url)
                            val darkModeCSS = """
                                (function() {
                                    var style = document.createElement('style');
                                    style.innerHTML = `
                                        html { filter: invert(1) hue-rotate(180deg) !important; background: #000 !important; }
                                        img, video, [style*="background-image"] { filter: invert(1) hue-rotate(180deg) !important; }
                                    `;
                                    document.head.appendChild(style);
                                })()
                            """.trimIndent()
                            view?.evaluateJavascript(darkModeCSS, null)
                        }
                    }
                } else {
                    wv.webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            samplePageBackgroundColor(view)
                            clearRefreshIfDone(view)
                            maybeFixAiViewport(view, url)
                            maybeInjectAiAutopost(view, url)
                        }
                    }
                }
                wv.reload()
                android.util.Log.d("CircleToSearch", "Dark mode changed to: $isDarkMode - Reloaded WebViews")
            } catch (e: Exception) {
                android.util.Log.e("CircleToSearch", "Error updating dark mode", e)
            }
        }
    }
    
    // Bottom Sheet State
    val scaffoldState = androidx.compose.material3.rememberBottomSheetScaffoldState(
        bottomSheetState = androidx.compose.material3.rememberStandardBottomSheetState(
            initialValue = androidx.compose.material3.SheetValue.Hidden,
            skipHiddenState = false
        )
    )

    // Drawing State
    val currentPathPoints = remember { mutableStateListOf<Offset>() }
    // Glow is motion-bound: it stays lit while the finger moves, then on pause
    // drains away starting from the TAIL (oldest glow) toward the fingertip —
    // each tail segment starts dying first, every newer segment 60ms later, so
    // the glow visibly recedes instead of vanishing all at once.
    var lastPathMoveAt by remember { mutableStateOf(0L) }
    var glowPauseMs by remember { mutableStateOf(0L) }
    LaunchedEffect(currentPathPoints.isNotEmpty()) {
        if (currentPathPoints.isNotEmpty()) {
            glowPauseMs = 0L
            while (currentPathPoints.isNotEmpty()) {
                val elapsed = android.os.SystemClock.uptimeMillis() - lastPathMoveAt
                glowPauseMs = if (elapsed <= 150L) 0L else elapsed - 150L
                delay(32L)
            }
        }
    }
    
    // Selection State
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var selectionRect by remember { mutableStateOf<Rect?>(null) }
    val selectionAnim = remember { androidx.compose.animation.core.Animatable(0f) }

    // Translator overlay mode: Circle to Search chrome hidden, the frozen screenshot
    // stays visible as the backdrop under the module's scan/result overlays.
    var isTranslatorMode by remember { mutableStateOf(false) }

    // Instant OCR over the screenshot: scan animation boxes while recognizing, then the
    // recognized source words — tap a word to select and copy (original text, no translation).
    var instantWords by remember { mutableStateOf<ImageWordSelection?>(null) }
    var instantRegions by remember { mutableStateOf<DetectedRegions?>(null) }
    // OCR finished with no words (plan failed / nothing recognized): stop the scan
    // animation instead of breathing over the image forever.
    var instantOcrDone by remember { mutableStateOf(false) }
    // A word selection in the instant-OCR overlay hides the bottom bar; tapping outside the
    // text clears the selection and the bar comes back.
    var wordSelected by remember { mutableStateOf(false) }
    // Bumped to force the word overlay to drop its selection — text selection and a drawn
    // circle are mutually exclusive, so completing a circle clears any active selection.
    var wordSelectionClearSignal by remember { mutableStateOf(0) }
    // A degenerate stroke (long-press drift, flat line) mapped into image space: handed to
    // the word overlay to select the words under it instead of cropping a useless image.
    var pendingWordSelectRegion by remember { mutableStateOf<android.graphics.Rect?>(null) }

    // Live "already extracted this capture" marker so the SmartScan pass below runs
    // once per canvas image, not on every recomposition.
    var lastScanGeneration by remember { mutableStateOf(-1) }

    // SmartScan auto-pass: when the instant OCR for the current capture completes, run
    // the entity extraction over the ALREADY-recognized words — no second OCR pass and
    // no extra scan animation; the chips simply appear when the OCR animation finishes.
    // Pure regex over the word text, fast enough to run inline on the main thread.
    LaunchedEffect(instantWords, entityScanGeneration) {
        val sourceWords = instantWords?.sourceWords ?: return@LaunchedEffect
        if (lastScanGeneration == entityScanGeneration) return@LaunchedEffect
        lastScanGeneration = entityScanGeneration
        val entities = mutableListOf<SmartEntity>()

        val urlRegex = android.util.Patterns.WEB_URL.toRegex()
        val emailRegex = android.util.Patterns.EMAIL_ADDRESS.toRegex()
        val phoneRegexLine = Regex("""(\+?[\d\s\-\(\).]{9,20})""")
        val upiRegex = Regex("""[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z]{2,64}""")

        // Group recognized words into lines; phone matches map into
        // the line's union bounds by character ratio, like before.
        sourceWords.groupBy { it.lineIndex }.forEach { (_, lineWords) ->
            val lineText = lineWords.joinToString(" ") { it.text }
            var left = Float.MAX_VALUE
            var top = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE
            lineWords.forEach { w ->
                left = min(left, w.bounds.cx - w.bounds.width / 2f)
                top = min(top, w.bounds.cy - w.bounds.height / 2f)
                right = max(right, w.bounds.cx + w.bounds.width / 2f)
                bottom = max(bottom, w.bounds.cy + w.bounds.height / 2f)
            }
            phoneRegexLine.findAll(lineText).forEach { match ->
                val phoneCandidate = match.value.trim()
                if (phoneCandidate.count { it.isDigit() } >= 10) {
                    val startIdx = match.range.first
                    val endIdx = match.range.last + 1
                    val ratioStart = startIdx.toFloat() / lineText.length.coerceAtLeast(1)
                    val ratioEnd = endIdx.toFloat() / lineText.length.coerceAtLeast(1)
                    val entityBounds = android.graphics.RectF(
                        left + (ratioStart * (right - left)),
                        top,
                        left + (ratioEnd * (right - left)),
                        bottom
                    )
                    entities.add(SmartEntity.Phone(phoneCandidate, entityBounds, context.getString(R.string.entity_type_phone)))
                }
            }
        }
        sourceWords.forEach { word ->
            val txt = word.text.trim()
            val wordBounds = android.graphics.RectF(
                word.bounds.cx - word.bounds.width / 2f,
                word.bounds.cy - word.bounds.height / 2f,
                word.bounds.cx + word.bounds.width / 2f,
                word.bounds.cy + word.bounds.height / 2f
            )
            if (emailRegex.matches(txt)) entities.add(SmartEntity.Email(txt, wordBounds, context.getString(R.string.entity_type_email)))
            else if (upiRegex.matches(txt)) entities.add(SmartEntity.Upi(txt, wordBounds, context.getString(R.string.entity_type_upi)))
            else if (urlRegex.matches(txt)) entities.add(SmartEntity.Url(txt, wordBounds, context.getString(R.string.entity_type_link)))
        }
        detectedEntities = entities
    }

    // Circle-draw gesture handlers, shared by the drag-detector wrapper above the drawing
    // layer (see "Circle-draw gestures" below). Plain drags draw; handle grabs and taps are
    // claimed by the word overlay (child, seen first) so text selection keeps priority.
    fun beginCircleDrag(offset: Offset) {
        val rect = selectionRect
        if (rect != null && selectionAnim.value == 1f) {
            val handleSize = 64f // px for hit testing
            val tl = Offset(rect.left.toFloat(), rect.top.toFloat())
            val tr = Offset(rect.right.toFloat(), rect.top.toFloat())
            val bl = Offset(rect.left.toFloat(), rect.bottom.toFloat())
            val br = Offset(rect.right.toFloat(), rect.bottom.toFloat())

            when {
                (offset - tl).getDistance() < handleSize -> { isResizing = true; activeHandle = "tl" }
                (offset - tr).getDistance() < handleSize -> { isResizing = true; activeHandle = "tr" }
                (offset - bl).getDistance() < handleSize -> { isResizing = true; activeHandle = "bl" }
                (offset - br).getDistance() < handleSize -> { isResizing = true; activeHandle = "br" }
                else -> { isResizing = false; activeHandle = null }
            }

            if (isResizing) return
        }

        // Clear previous state if starting new draw
        currentPathPoints.clear()
        currentPathPoints.add(offset)
        lastPathMoveAt = android.os.SystemClock.uptimeMillis()
        glowPauseMs = 0L
        selectionRect = null
        scope.launch { selectionAnim.snapTo(0f) }
        // Text selection and drawing are exclusive from the first moment of the gesture:
        // drop any active selection as soon as the user starts drawing, not when the
        // circle completes.
        if (wordSelected) wordSelectionClearSignal++
    }

    fun moveCircleDrag(change: PointerInputChange) {
        if (isResizing && activeHandle != null) {
            val rect = selectionRect ?: return
            val pos = change.position
            val newRect = android.graphics.Rect(rect)
            when (activeHandle) {
                "tl" -> { newRect.left = pos.x.toInt(); newRect.top = pos.y.toInt() }
                "tr" -> { newRect.right = pos.x.toInt(); newRect.top = pos.y.toInt() }
                "bl" -> { newRect.left = pos.x.toInt(); newRect.bottom = pos.y.toInt() }
                "br" -> { newRect.right = pos.x.toInt(); newRect.bottom = pos.y.toInt() }
            }
            // Basic validation (min size)
            if (newRect.width() > 20 && newRect.height() > 20) {
                selectionRect = newRect
            }
        } else {
            // Movement keeps the glow lit, even below the decimation threshold.
            lastPathMoveAt = android.os.SystemClock.uptimeMillis()
            // Thin dense pointer samples (~2.5px): Catmull-Rom smoothing in the
            // canvas fills the gaps, so this only cuts jitter without hurting shapes.
            val last = currentPathPoints.lastOrNull()
            if (last == null || (change.position - last).getDistance() > 2.5f) {
                currentPathPoints.add(change.position)
            }
        }
    }

    fun endCircleDrag() {
        val bmp = screenshot
        // View size in px — with no bitmap the old behavior (degenerate rect) is kept.
        val viewW = bmp?.let { if (canvasSizePx.width > 0) canvasSizePx.width else it.width } ?: 0
        val viewH = bmp?.let { if (canvasSizePx.height > 0) canvasSizePx.height else it.height } ?: 0
        if (isResizing) {
            isResizing = false
            activeHandle = null
            // Update cropped bitmap after resize. selectionRect is screen-space; map it into
            // image space first (the Fit display may letterbox/scale the bitmap).
            if (bmp != null && selectionRect != null) {
                val t = fitMapping(viewW.toFloat(), viewH.toFloat(), bmp.width.toFloat(), bmp.height.toFloat())
                selectedBitmap = ImageUtils.cropBitmap(bmp, fitCrop(selectionRect!!, t, bmp.width, bmp.height))
            }
        } else if (currentPathPoints.isNotEmpty()) {
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = Float.MIN_VALUE
            var maxY = Float.MIN_VALUE
            currentPathPoints.forEach { p ->
                minX = kotlin.math.min(minX, p.x)
                minY = kotlin.math.min(minY, p.y)
                maxX = kotlin.math.max(maxX, p.x)
                maxY = kotlin.math.max(maxY, p.y)
            }

            // Degenerate strokes — a long-press that drifted past slop, or a flat
            // horizontal line — crop into a uselessly thin image. Select the words under
            // the stroke instead of searching. Checked on the RAW bounds (the +border
            // rect below inflates a hairline stroke into something word-sized).
            val rawW = maxX - minX
            val rawH = maxY - minY
            val minDim = with(density) { 16.dp.toPx() }
            val degenerate =
                bmp != null && instantWords != null && (rawH < minDim || rawW < minDim)
            if (degenerate) {
                currentPathPoints.clear() // Hide the drawn stroke
                val t = fitMapping(viewW.toFloat(), viewH.toFloat(), bmp.width.toFloat(), bmp.height.toFloat())
                val pad = with(density) { 8.dp.toPx() }
                pendingWordSelectRegion = android.graphics.Rect(
                    t.unmapX(minX - pad).toInt().coerceIn(0, bmp.width),
                    t.unmapY(minY - pad).toInt().coerceIn(0, bmp.height),
                    t.unmapX(maxX + pad).toInt().coerceIn(0, bmp.width),
                    t.unmapY(maxY + pad).toInt().coerceIn(0, bmp.height),
                )
            } else {
                val border = 20
                val rect = android.graphics.Rect(
                    (minX - border).toInt().coerceAtLeast(0),
                    (minY - border).toInt().coerceAtLeast(0),
                    (maxX + border).toInt().coerceAtMost(viewW),
                    (maxY + border).toInt().coerceAtMost(viewH)
                )

                if (rect.width() > 10 && rect.height() > 10) {
                    selectionRect = rect
                    currentPathPoints.clear() // Hide the drawn circle
                    if (bmp != null) {
                        val t = fitMapping(viewW.toFloat(), viewH.toFloat(), bmp.width.toFloat(), bmp.height.toFloat())
                        selectedBitmap = ImageUtils.cropBitmap(bmp, fitCrop(rect, t, bmp.width, bmp.height))
                    }
                    scope.launch {
                        selectionAnim.animateTo(1f, tween(600))
                        isSearching = true
                    }
                }
            }
        }
    }

    // Lifecycle reset: When screenshot changes, reset selection and modes
    LaunchedEffect(screenshot) {
        if (screenshot != null) {
            selectionRect = null
            selectedBitmap = null
            isSearching = false
            currentPathPoints.clear()
            pendingWordSelectRegion = null
            selectionAnim.snapTo(0f)
            // The canvas image changed: drop entities extracted for the previous image and
            // invalidate any extraction still in flight.
            detectedEntities = emptyList()
            isExtractingEntities = false
            entityScanGeneration = entityScanGeneration + 1
            if (isTranslatorMode) {
                val a11y = CircleToSearchAccessibilityService.instance
                if (a11y != null) a11y.closeTranslateOverlay()
                else com.akslabs.circletosearch.AssistantTranslateOverlay.close()
            }
        }
    }
    
    
    // searchEngines moved to top
    // val searchEngines = SearchEngine.values()

    // Gradient Animation
    val alphaAnim by animateFloatAsState(
        targetValue = if (screenshot != null) 1f else 0f,
        animationSpec = tween(1000), label = "alpha"
    )

    // Auto-scan entire screenshot for QR codes when it arrives
    LaunchedEffect(screenshot) {
        android.util.Log.d("CircleToSearch", "Auto-scan Effect: screenshot=${screenshot != null}")
        if (screenshot != null) {
            val found = withContext(Dispatchers.Default) {
                android.util.Log.d("CircleToSearch", "Auto-scan starting...")
                val res = QrScanner.scanBitmapAll(screenshot!!)
                android.util.Log.d("CircleToSearch", "Auto-scan finished: found ${res.size} codes")
                res
            }
            detectedQrCodes = found
        } else {
            detectedQrCodes = emptyList()
        }
    }

    // Instant OCR: recognize the screenshot's words as soon as it arrives (module
    // pipeline, no translation) — shown as tappable words over the frozen capture.
    // Keyed on [ocrScanGeneration] too: picking different OCR languages re-runs the
    // recognition over the same capture with the new whitelist.
    LaunchedEffect(screenshot, ocrScanGeneration) {
        instantWords = null
        instantRegions = null
        instantOcrDone = false
        wordSelected = false
        val bmp = screenshot ?: return@LaunchedEffect
        // A pre-scan that started BEFORE the last language change ran under the
        // previous whitelist; InstantOcrStore already filters those out in stateFor(),
        // so a null here means "scan inline with the current languages".
        val preScan = InstantOcrStore.stateFor(bmp)
        if (preScan == null) {
            // No capture-time scan runs for this image (gallery pick, assistant
            // capture): scan here, exactly as before.
            val output = InstantOcrScanner.scan(context, bmp) { instantRegions = it }
            instantWords = output?.words
            instantOcrDone = true
        } else {
            // Adopt the capture-time scan: it is already running (started when
            // the screenshot landed, overlapping the overlay launch) — regions
            // stream in for the scan animation, words land at completion. Never
            // start a second scan over the same image.
            while (true) {
                if (instantRegions == null) {
                    preScan.regions?.let { instantRegions = it }
                }
                val words = preScan.words
                if (words != null) {
                    instantWords = words
                    instantOcrDone = true
                    break
                }
                if (preScan.done) {
                    instantOcrDone = true
                    break
                }
                delay(32)
            }
        }
    }

    // The word overlay unmounts in these modes (dropping its selection) - drop ours too so
    // the bottom bar doesn't stay hidden after leaving them.
    LaunchedEffect(isEntityExtractMode, isTranslatorMode) {
        if (isEntityExtractMode || isTranslatorMode) wordSelected = false
    }

    // Same page-background sampling as the visual search sheet, but scoped to the
    // web-search sheet's tab strip so the two sheets never fight over the tint.
    fun sampleWebSearchPageBg(view: WebView?) {
        if (view == null) return
        val js = "(function(){var b=getComputedStyle(document.body).backgroundColor;" +
            "if(b==='rgba(0, 0, 0, 0)'||b==='transparent'){b=getComputedStyle(document.documentElement).backgroundColor;}" +
            "return b;})()"
        val parse: (String) -> Unit = { raw ->
            val m = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\s*\)""").find(raw.trim('"'))
            if (m != null) {
                val a = m.groupValues[4].toFloatOrNull() ?: 1f
                if (a > 0f) {
                    val r = m.groupValues[1].toInt() / 255f
                    val g = m.groupValues[2].toInt() / 255f
                    val b = m.groupValues[3].toInt() / 255f
                    val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    webSearchPageBg = if (luminance > 0.88f || luminance < 0.18f) {
                        Color(red = r, green = g, blue = b)
                    } else {
                        Color.White
                    }
                }
            }
        }
        try {
            view.evaluateJavascript(js) { raw -> parse(raw ?: "") }
            view.postDelayed({
                try { view.evaluateJavascript(js) { raw -> parse(raw ?: "") } } catch (_: Exception) {}
            }, 800L)
        } catch (_: Exception) {}
    }

            // Runs the visual search with the resolved method ("lens" or "multi").
            suspend fun runVisualSearchNow(method: String) {
                val bmp = selectedBitmap ?: return
                isLoading = true

                if (method == "lens") {
                    // Save to cache and launch Lens
                    val path = ImageUtils.saveBitmap(context, bmp)
                    val uri = android.net.Uri.fromFile(java.io.File(path))

                    val result = searchWithGoogleLens(uri, context)
                    when (result) {
                        com.akslabs.circletosearch.ui.components.LensLaunchResult.LAUNCHED_DIRECTLY -> {
                            // Lens launched directly — safe to dismiss the overlay.
                            // Lens is launching on top: stop close from reordering
                            // the previous app back over it.
                            CircleToSearchAccessibilityService.instance?.suppressNextReturnToApp()
                            onClose()
                            return
                        }
                        com.akslabs.circletosearch.ui.components.LensLaunchResult.LAUNCHED_VIA_CHOOSER -> {
                            // Chooser shown — overlay must stay open, user picks the app
                            isLoading = false
                            return
                        }
                        com.akslabs.circletosearch.ui.components.LensLaunchResult.FAILED -> {
                            // Fallback to multi-search
                            android.util.Log.e("CircleToSearch", "Google Lens launch failed, falling back to multi-search")
                        }
                    }
                }

                // Multi-Search Mode: reveal at the half (peek) height, not
                // fully expanded — the user can swipe up for more.
                scope.launch { scaffoldState.bottomSheetState.partialExpand() }

                // Every engine is direct-delivery now: the encoded image goes into
                // the payload map and each tab gets a direct-upload marker that the
                // factory replaces with a generated same-origin upload page (image
                // search engines) or the engine's real chat page + autopost (AI
                // engines). No image host is involved anywhere. The prompt is read
                // once per circle: an edit applies from the next circle onward.
                val encodedImage = withContext(Dispatchers.IO) { ImageSearchUploader.encode(bmp) }
                searchEngines.forEach { engine ->
                    if (!aiAutopostPending.containsKey(engine)) {
                        aiAutopostPending[engine] = encodedImage to uiPreferences.getAiPrompt(engine)
                    }
                }

                // Generate tab targets for every engine (lightweight ops).
                searchEngines.forEach { engine ->
                    if (!preloadedUrls.containsKey(engine)) {
                        preloadedUrls[engine] = "direct-upload:${engine.name}"
                    }
                }

                // Tab targets are direct-upload markers now — searchUrl stays null
                // (the per-tab menus use the WebView's live URL instead).

                // SMART LOADING SEQUENCE
                // Snapshot which engines auto-load this session — engines with
                // preloading off stay on the manual placeholder until the user
                // loads them, even if the preference flips mid-session.
                autoLoadEngines = searchEngines.filter { preloadEnabled[it] ?: true }.toSet()

                // First, ensure selected engine is initialized
                if (selectedEngine in autoLoadEngines && !initializedEngines.contains(selectedEngine)) {
                    initializedEngines.add(selectedEngine)
                }

                isLoading = false

                // Then, load others sequentially
                scope.launch {
                    searchEngines.forEach { engine ->
                        if (engine != selectedEngine && engine in autoLoadEngines) {
                            delay(300) // Reduced from 800ms for faster loading
                            if (!initializedEngines.contains(engine)) {
                                initializedEngines.add(engine)
                            }
                        }
                    }
                }
            }

            // Skip when this capture+method already ran (each bitmap+method pair
            // executes exactly once — re-entry comes from the ask-mode confirm).
            fun shouldRunVisualSearch(method: String): Boolean {
                if (lastRanBitmap === selectedBitmap && lastRanMethod == method) return false
                lastRanBitmap = selectedBitmap
                lastRanMethod = method
                return true
            }

    // Privacy web-search WebView: lean settings, and third-party cookies refused so ad
    // networks riding on result pages can't track across engines.
    fun createPrivacyWebView(ctx: android.content.Context): WebView {
        return WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            }
            isVerticalScrollBarEnabled = false
            /** Opens inside this results WebView — the default for menu opens. */
            fun openInWebView(url: String) {
                loadUrl(url)
            }
            // Browser-style long-press menu on links and images, positioned at the pressed
            // point. The focused node (anchor URL, link text, image source) resolves
            // asynchronously via requestFocusNodeHref. Plain text falls through so the page's
            // own text selection keeps working. Shared helpers live at screen scope.
            var touchX = 0f
            var touchY = 0f
            setOnTouchListener { _, event ->
                touchX = event.x
                touchY = event.y
                false
            }

            setOnLongClickListener {
                val hit = hitTestResult
                if (hit.type == android.webkit.WebView.HitTestResult.UNKNOWN_TYPE ||
                    hit.type == android.webkit.WebView.HitTestResult.EDIT_TEXT_TYPE
                ) {
                    return@setOnLongClickListener false
                }
                val msg = android.os.Message()
                msg.target = android.os.Handler(android.os.Looper.getMainLooper()) { m ->
                    val b = m.data
                    val linkUrl = b?.getString("url")
                    val imageUrl = b?.getString("src") ?: hit.extra
                    val linkText = b?.getString("title")
                    val actions = mutableListOf<Pair<String, () -> Unit>>()
                    if (!imageUrl.isNullOrBlank() && imageUrl != linkUrl) {
                        val img = imageUrl
                        actions += ctx.getString(R.string.web_menu_open_image) to { openInWebView(img) }
                        actions += ctx.getString(R.string.web_menu_copy_image) to { copyText(img) }
                        actions += ctx.getString(R.string.web_menu_save_image) to { downloadImage(img, settings.userAgentString) }
                    }
                    if (!linkUrl.isNullOrBlank()) {
                        val lnk = linkUrl
                        actions += ctx.getString(R.string.web_menu_open_link) to { openInWebView(lnk) }
                        actions += ctx.getString(R.string.web_menu_copy_link) to { copyText(lnk) }
                        if (!linkText.isNullOrBlank()) {
                            actions += ctx.getString(R.string.web_menu_copy_link_text) to { copyText(linkText) }
                        }
                        actions += ctx.getString(R.string.web_menu_share) to { shareUrl(lnk) }
                        actions += ctx.getString(R.string.web_menu_open_browser) to { openExternally(lnk) }
                    }
                    if (actions.isNotEmpty()) {
                        showWebViewMenu(this, touchX.toInt(), touchY.toInt(), actions) { url -> openInWebView(url) }
                    }
                    true
                }
                requestFocusNodeHref(msg)
                true
            }

            // The tab strip tints itself to the loaded page's background.
            webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    sampleWebSearchPageBg(view)
                }
            }
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        }
    }

    // Helper to create and configure WebView
    fun createWebView(ctx: android.content.Context, engine: SearchEngine): WebView {
        return WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            
            // Caching & Performance - must be set on WebView directly
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                allowFileAccessFromFileURLs = true
                allowUniversalAccessFromFileURLs = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                
                // Performance & UI
                setRenderPriority(WebSettings.RenderPriority.HIGH)
                
                // Caching for Speed
                cacheMode = WebSettings.LOAD_DEFAULT // Was LOAD_CACHE_ELSE_NETWORK - caused refresh issues
                
                // Zoom support
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                
                useWideViewPort = true
                loadWithOverviewMode = true
                
                userAgentString = if (isDesktop(engine)) {
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                } else {
                    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                }

                // AI tabs run their autopost while alpha-0 background preloads are
                // not visible — the default renderer policy throttles offscreen
                // renderers, which froze the automation until the tab was opened.
                // Keep the renderer at important priority so the script completes
                // during the preload itself.
                if (engine.aiChatUrl != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setRendererPriorityPolicy(
                        WebView.RENDERER_PRIORITY_IMPORTANT,
                        false,
                    )
                }

                // Dark Mode - Use CSS injection for universal compatibility
                // Algorithmic darkening alone doesn't work on many websites
                android.util.Log.d("CircleToSearch", "Dark mode enabled: $isDarkMode")
            }

            // UI Tweaks
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false

            // Enable Third-Party Cookies
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            // Browser-style long-press menu on links and images, mirroring the privacy
            // webviews. Plain text falls through for the page's own selection handling.
            var menuTouchX = 0f
            var menuTouchY = 0f
            setOnTouchListener { _, event ->
                menuTouchX = event.x
                menuTouchY = event.y
                false
            }

            setOnLongClickListener {
                val hit = hitTestResult
                if (hit.type == android.webkit.WebView.HitTestResult.UNKNOWN_TYPE ||
                    hit.type == android.webkit.WebView.HitTestResult.EDIT_TEXT_TYPE
                ) {
                    return@setOnLongClickListener false
                }
                val msg = android.os.Message()
                msg.target = android.os.Handler(android.os.Looper.getMainLooper()) { m ->
                    val b = m.data
                    val linkUrl = b?.getString("url")
                    val imageUrl = b?.getString("src") ?: hit.extra
                    val linkText = b?.getString("title")
                    val actions = mutableListOf<Pair<String, () -> Unit>>()
                    if (!imageUrl.isNullOrBlank() && imageUrl != linkUrl) {
                        val img = imageUrl
                        actions += ctx.getString(R.string.web_menu_open_image) to { loadUrl(img) }
                        actions += ctx.getString(R.string.web_menu_copy_image) to { copyText(img) }
                        actions += ctx.getString(R.string.web_menu_save_image) to { downloadImage(img, settings.userAgentString) }
                    }
                    if (!linkUrl.isNullOrBlank()) {
                        val lnk = linkUrl
                        actions += ctx.getString(R.string.web_menu_open_link) to { loadUrl(lnk) }
                        actions += ctx.getString(R.string.web_menu_copy_link) to { copyText(lnk) }
                        if (!linkText.isNullOrBlank()) {
                            actions += ctx.getString(R.string.web_menu_copy_link_text) to { copyText(linkText) }
                        }
                        actions += ctx.getString(R.string.web_menu_share) to { shareUrl(lnk) }
                        actions += ctx.getString(R.string.web_menu_open_browser) to { openExternally(lnk) }
                    }
                    if (actions.isNotEmpty()) {
                        showWebViewMenu(this, menuTouchX.toInt(), menuTouchY.toInt(), actions) { url -> loadUrl(url) }
                    }
                    true
                }
                requestFocusNodeHref(msg)
                true
            }

            // Instrument fetch/XHR so the Lens results RPC (and its status) is
            // visible even when it fails silently. Injected at page start AND
            // finish (start can race the document commit); per-document guard.
            fun installNetDiag(view: WebView) {
                val netJs = """
                    (function() {
                        if (window.__netDiag) return 'already';
                        window.__netDiag = 1;
                        try {
                            var of = window.fetch;
                            window.fetch = function(u, init) {
                                var m = (init && init.method) || 'GET';
                                var url = (typeof u === 'string') ? u : ((u && u.url) || '');
                                console.warn('NET fetch ' + m + ' ' + url.slice(0, 200));
                                return of.apply(this, arguments).then(function(r) {
                                    console.warn('NET fetchdone ' + r.status + ' ' + m + ' ' + url.slice(0, 200));
                                    if (/Validate|qfmetadata|sgasync|httpservice|batchexecute|folsrch|bgasy|\/search\?/.test(url)) {
                                        try {
                                            console.warn('NETBODY_CLONE ' + url.split('?')[0].slice(-70));
                                            r.clone().text().then(function(t) {
                                                var i = t.search(/not associated with your account|No image at the URL|Image not found|Something went wrong/);
                                                if (i >= 0) {
                                                    console.warn('NETBODY_HIT @' + i + '/' + t.length + ' >> ' + t.slice(Math.max(0, i - 150), i + 250));
                                                } else {
                                                    console.warn('NETBODY ' + url.split('?')[0].slice(-70) + ' len=' + t.length + ' head=' + t.slice(0, 200));
                                                }
                                            }).catch(function(e) { console.warn('NETBODY_ERR ' + e); });
                                        } catch (e) { console.warn('NETBODY_ERR ' + e); }
                                    }
                                    return r;
                                }, function(e) {
                                    console.warn('NET fetcherr ' + m + ' ' + url.slice(0, 200) + ' ' + e);
                                    throw e;
                                });
                            };
                            var ox = XMLHttpRequest.prototype.open;
                            var os = XMLHttpRequest.prototype.send;
                            XMLHttpRequest.prototype.open = function(m, u) { this.__dm = m; this.__du = u; return ox.apply(this, arguments); };
                            XMLHttpRequest.prototype.send = function() {
                                var s = this, m = this.__dm, u = this.__du;
                                console.warn('NET xhr ' + m + ' ' + String(u).slice(0, 200));
                                s.addEventListener('loadend', function() {
                                    console.warn('NET xhrdone ' + s.status + ' ' + m + ' ' + String(u).slice(0, 200));
                                    try {
                                        if (/Validate|qfmetadata|sgasync|httpservice|batchexecute|folsrch|bgasy/.test(String(u)) && s.responseText) {
                                            console.warn('NETBODY_XHR ' + String(u).split('?')[0].slice(-70) + ' >> ' + String(s.responseText).slice(0, 400));
                                        }
                                    } catch (e) {}
                                });
                                return os.apply(this, arguments);
                            };
                            return 'installed';
                        } catch (e) { return 'NETDIAG_ERR ' + e; }
                    })()
                """.trimIndent()
                view.evaluateJavascript(netJs) { r ->
                    if (r != null && r != "\"already\"") {
                        android.util.Log.d("LensDiag", "NETDIAG $r")
                    }
                }
            }
            
            webViewClient = object : WebViewClient() {
                
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (url != null && url.contains("google.") && view != null) {
                        android.util.Log.d("LensDiag", "NAV $url")
                        installNetDiag(view)
                    }
                }
                
                override fun onReceivedHttpError(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    response: android.webkit.WebResourceResponse?
                ) {
                    val host = request?.url?.host ?: ""
                    if (response != null && response.statusCode in 400..599 &&
                        host.contains("google")
                    ) {
                        android.util.Log.e("LensDiag", "HTTP ${response.statusCode} ${response.reasonPhrase} ${request?.url}")
                    }
                }
                
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    samplePageBackgroundColor(view)
                    clearRefreshIfDone(view)
                    // Direct-upload engines: once the results page has replaced the
                    // generated upload page (history grew past it), clear history
                    // and the tag so Back can't re-post the image (guide §4.3).
                    if (view != null && view.tag == DIRECT_UPLOAD_TAG &&
                        view.copyBackForwardList().size > 1
                    ) {
                        view.tag = null
                        view.clearHistory()
                    }
                    maybeFixAiViewport(view, url)
                    maybeInjectAiAutopost(view, url)
                    // Lens loads its result tabs via async RPCs after page finish.
                    // Snapshot the network + DOM state so silent failures are visible.
                    if (url != null && url.contains("google.") && view != null) {
                        val v = view
                        installNetDiag(v)
                        v.postDelayed({
                            try {
                                val resJs = """
                                    (function() {
                                        try {
                                            var noise = ['xjs', '/log', 'gen_204', 'client_204', 'folsrch', 'sprites', '.css', '.woff', '.ttf'];
                                            var r = performance.getEntriesByType('resource')
                                                .filter(function(e) {
                                                    var n = e.name;
                                                    var host = n.indexOf('google') >= 0 || n.indexOf('gstatic') >= 0;
                                                    var bad = noise.some(function(s) { return n.indexOf(s) >= 0; });
                                                    return host && !bad;
                                                })
                                                .slice(-40)
                                                .map(function(e) { return (e.responseStatus || '?') + ' ' + e.name.split('?')[0].slice(0, 110); })
                                                .join(String.fromCharCode(10));
                                            return r || 'NO_GOOGLE_RESOURCES';
                                        } catch (err) { return 'SNAP_ERR ' + err; }
                                    })()
                                """.trimIndent()
                                v.evaluateJavascript(resJs) { r ->
                                    android.util.Log.d("LensDiag", "GOOGLE_RES $r")
                                }
                                val envJs = """
                                    (function() {
                                        try {
                                            var d = {
                                                ua: (navigator.userAgent || '').slice(0, 110),
                                                brands: navigator.userAgentData ? navigator.userAgentData.brands : 'NO_UADATA',
                                                mobile: navigator.userAgentData ? navigator.userAgentData.mobile : '?',
                                                platform: navigator.userAgentData ? navigator.userAgentData.platform : '?',
                                                chrome: typeof window.chrome === 'undefined' ? 'UNDEFINED' : Object.keys(window.chrome).join(','),
                                                webdriver: navigator.webdriver,
                                                cookies: (document.cookie || '').slice(0, 300)
                                            };
                                            return JSON.stringify(d);
                                        } catch (err) { return 'ENV_ERR ' + err; }
                                    })()
                                """.trimIndent()
                                v.evaluateJavascript(envJs) { r ->
                                    android.util.Log.d("LensDiag", "GOOGLE_ENV $r")
                                }
                                val bodyJs = """
                                    (function() {
                                        try {
                                            var txt = (document.body.innerText || '').replace(/\s+/g, ' ').slice(0, 450);
                                            return location.href.slice(0, 250) + ' >> ' + document.title + ' >> ' + txt;
                                        } catch (err) { return 'SNAP_ERR ' + err; }
                                    })()
                                """.trimIndent()
                                v.postDelayed({
                                    try {
                                        v.evaluateJavascript(bodyJs) { r ->
                                            android.util.Log.d("LensDiag", "GOOGLE_BODY $r")
                                        }
                                        android.util.Log.d("LensDiag", "GOOGLE_COOKIES ${android.webkit.CookieManager.getInstance().getCookie("https://lens.google.com")}")
                                    } catch (e: Exception) { android.util.Log.e("LensDiag", "snap failed", e) }
                                }, 3000)
                            } catch (e: Exception) {
                                android.util.Log.e("LensDiag", "snapshot failed", e)
                            }
                        }, 4000)
                    }
                    // Inject dark mode CSS if enabled. AI-chat tabs are skipped:
                    // they theme themselves and the invert hack turns them light.
                    if (isDarkMode && engine.aiChatUrl == null) {
                        val darkModeCSS = """
                            (function() {
                                var style = document.createElement('style');
                                style.innerHTML = `
                                    html { filter: invert(1) hue-rotate(180deg) !important; background: #000 !important; }
                                    img, video, [style*="background-image"] { filter: invert(1) hue-rotate(180deg) !important; }
                                `;
                                document.head.appendChild(style);
                            })()
                        """.trimIndent()
                        view?.evaluateJavascript(darkModeCSS, null)
                        android.util.Log.d("CircleToSearch", "Dark mode CSS injected for: $url")
                    }
                }
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                    val msg = consoleMessage?.message() ?: return super.onConsoleMessage(consoleMessage)
                    // AI-chat autopost feedback: every AIPOST line is forwarded to
                    // logcat (tag AiChat); "sent" consumes the pending payload so a
                    // later refresh/navigation can never re-send the chat.
                    if (msg.contains("AIPOST[")) {
                        Log.d("AiChat", msg)
                        // Engine names may contain non-word chars ("Duck.ai") —
                        // capture everything up to the closing bracket.
                        Regex("""AIPOST\[([^\]]+)\] sent""").find(msg)?.let { match ->
                            aiAutopostPending.keys
                                .firstOrNull { it.name == match.groupValues[1] }
                                ?.let { aiAutopostPending.remove(it) }
                        }
                    }
                    // Direct-upload pages report their failures through the same
                    // channel (DIRECT[<Engine>] <step>) so logcat tells the story.
                    if (msg.contains("DIRECT[")) {
                        Log.d("DirectUpload", msg)
                    }
                    val isNet = msg.contains("NET ") || msg.contains("NETBODY")
                    val isGoogleSrc = consoleMessage.sourceId()?.contains("google") == true
                    when {
                        consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR ->
                            android.util.Log.e("LensDiag", "JS $msg @${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}")
                        consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.WARNING && (isNet || isGoogleSrc) ->
                            android.util.Log.w("LensDiag", "JSW $msg")
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }
            isNestedScrollingEnabled = true
            setOnTouchListener { v, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        v.parent.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }
    }

    // Back Handler Logic
    BackHandler(enabled = true) {
        if (isTranslatorMode) {
            val service = CircleToSearchAccessibilityService.instance
            if (service != null) {
                service.closeTranslateOverlay()
            } else {
                com.akslabs.circletosearch.AssistantTranslateOverlay.close()
            }
            return@BackHandler
        }
        val currentWebView = webViews[selectedEngine]
        if (currentWebView != null && currentWebView.canGoBack()) {
            currentWebView.goBack()
        } else if (scaffoldState.bottomSheetState.currentValue == androidx.compose.material3.SheetValue.Expanded) {
             scope.launch { scaffoldState.bottomSheetState.partialExpand() }
        } else if (scaffoldState.bottomSheetState.currentValue == androidx.compose.material3.SheetValue.PartiallyExpanded) {
             scope.launch { scaffoldState.bottomSheetState.hide() }
        } else {
            onClose()
        }
    }

    // Predictive back arrow: the system animates the back gesture (edge arrow + progress)
    // only when a prioritized callback receives it. In translator mode back is consumed
    // with no window transition, so a predictive handler keeps the arrow visible — and
    // the overlay windows (drawn above the arrow) fade out while the gesture runs.
    // Only the accessibility path draws its chrome in separate windows it can fade, so
    // assistant mode (activity-hosted chrome) falls back to the plain BackHandler above.
    PredictiveBackHandler(enabled = isTranslatorMode && CircleToSearchAccessibilityService.instance != null) { progress ->
        val service = CircleToSearchAccessibilityService.instance
        try {
            progress.collect { event ->
                val fade = (1f - event.progress * 6f).coerceIn(0f, 1f)
                service?.setTranslatorGestureAlpha(fade)
            }
            service?.closeTranslateOverlay()
        } catch (_: java.util.concurrent.CancellationException) {
            // Gesture cancelled — restore the overlay windows.
            service?.setTranslatorGestureAlpha(1f)
        }
    }

    Surface(
        color = Color.Transparent,
        tonalElevation = 0.dp
    ) {
        androidx.compose.material3.BottomSheetScaffold(
            scaffoldState = scaffoldState,
            sheetPeekHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.55f), // Dynamic 55% peek
            containerColor = Color.Transparent,
            sheetContainerColor = Color.Transparent,
            sheetContentColor = MaterialTheme.colorScheme.onSurface,
            sheetDragHandle = null,
            sheetSwipeEnabled = true,
            sheetContent = {
                // Bottom Sheet Content (Results)
                // Background tracks the loaded page's own background color so the
                // tab strip matches the webpage instead of Material surface colors.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(800.dp)
                        .background(pageBackgroundColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                ) {
                // Drag pill — visual affordance for the half-expanded sheet
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .background(
                            color = if (
                                (0.2126f * pageBackgroundColor.red +
                                0.7152f * pageBackgroundColor.green +
                                0.0722f * pageBackgroundColor.blue) > 0.5f
                            ) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(2.dp)
                        )
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Tabs - Polished UI
                ScrollableTabRow(
                    selectedTabIndex = searchEngines.indexOf(selectedEngine),
                    edgePadding = 16.dp,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    divider = {},
                    indicator = {}
                ) {
                    searchEngines.forEach { engine ->
                        val selected = selectedEngine == engine
                        val transition = androidx.compose.animation.core.updateTransition(targetState = selected, label = "TabSelect")
                        val scale by transition.animateFloat(label = "Scale") { if (it) 1.05f else 1f }
                        val alpha by transition.animateFloat(label = "Alpha") { if (it) 1f else 0.7f }
                        // Quiet cue: tabs of engines with preloading off sit dimmer.
                        val preloadDim = if (preloadEnabled[engine] == false) 0.55f else 1f

                        Tab(
                            selected = selected,
                            onClick = { selectedEngine = engine },
                            modifier = Modifier.graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha * preloadDim
                            },
                            text = {
                                Text(
                                    engine.getDisplayName(context),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    modifier = Modifier
                                        .background(
                                            pageBackgroundColor,
                                            RoundedCornerShape(16.dp)
                                        )
                                        .border(
                                             width = 1.dp,
                                             color = if(selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else Color.Transparent,
                                             shape = RoundedCornerShape(16.dp)
                                        )
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                    }
                }

                // Reset everything when bitmap changes (new area selected)
                LaunchedEffect(selectedBitmap) {
                    refreshingEngine = null
                    searchUrl = null
                    preloadedUrls.clear()
                    aiAutopostPending.clear()
                    initializedEngines.clear() // Reset smart loading
                    autoLoadEngines = emptySet()
                    // Never carry the previous page's sampled tint into a new
                    // search — start clean (white) until this page is sampled.
                    pageBackgroundColor = Color.White
                    // Do NOT destroy webviews here to keep them cached if possible? 
                    // PROBABLY safer to destroy to avoid stale state from previous searches.
                    webViews.values.forEach { 
                        it.stopLoading()
                        it.clearHistory()
                        it.clearCache(true)
                        it.loadUrl("about:blank")
                        it.destroy() 
                    }
                    webViews.clear()
                }

                LaunchedEffect(selectedBitmap) {
                    if (selectedBitmap == null) return@LaunchedEffect
                    // Privacy: "Off" — the crop stays on-device; nothing uploads and
                    // nothing ever leaves the device.
                    if (visualSearchOff) {
                        isLoading = false
                        isSearching = false
                        return@LaunchedEffect
                    }
                    val overrideMethod = searchModeOverride?.let { if (it) "lens" else "multi" }
                    val method = overrideMethod ?: searchMethodPref
                    val alreadyRan = lastRanBitmap === selectedBitmap && lastRanMethod == method
                    if (askEveryTime && overrideMethod == null) {
                        // "Ask every time": confirm before uploading — until the user
                        // confirms, nothing leaves the device.
                        if (!alreadyRan) {
                            askConfirmVisible = true
                            isLoading = false
                        }
                        return@LaunchedEffect
                    }
                    if (!alreadyRan) {
                        lastRanBitmap = selectedBitmap
                        lastRanMethod = method
                        runVisualSearchNow(method)
                    }
                }

                // Tab targets are direct-upload markers — searchUrl is only ever a
                // real page URL once a tab has navigated, so per-tab menus read the
                // WebView's live URL first.

                // Re-arm the autopost when an AI tab is opened: a background-tab run
                // can still fail silently (throttled hydration), so selecting the
                // tab re-attempts the still-pending payload in the foreground. The
                // script's stage flag makes this duplicate-safe.
                LaunchedEffect(selectedEngine) {
                    if (selectedEngine.aiChatUrl != null) {
                        webViews[selectedEngine]?.let { wv ->
                            maybeInjectAiAutopost(wv, wv.url)
                        }
                    }
                }

                // Memory Optimization: REMOVED Aggressive Cleanup
                // User Requirement: "dont refresh tabs when user switch tabs keep them in background"
                // We keep them alive.
                /* 
                LaunchedEffect(selectedEngine) {
                     // ... (Cleanup logic removed)
                }
                */

                PullToRefreshBox(
                    isRefreshing = refreshingEngine != null,
                    onRefresh = {
                        val wv = webViews[selectedEngine]
                        if (wv != null) {
                            refreshingEngine = selectedEngine
                            wv.reload()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Show loading only if the SELECTED engine isn't ready or just starting.
                    // Engines with preloading off show the manual-load placeholder instead.
                    val selectedInitialized = initializedEngines.contains(selectedEngine)
                    val selectedPendingAuto = selectedEngine in autoLoadEngines
                    val selectedPreloadOn = preloadEnabled[selectedEngine] ?: true
                    if (isLoading || ((selectedInitialized || selectedPendingAuto) && tabHasContent(selectedEngine) && !webViews.containsKey(selectedEngine))) {
                         // We delay showing the loader slightly to avoid flicker if WebView attaches instantly
                        var showLoader by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) {
                            kotlinx.coroutines.delay(100)
                            showLoader = true
                        }

                        if (showLoader || isLoading) {
                             Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                ContainedLoadingIndicatorSample()
                             }
                        }
                    } else if (!selectedInitialized && !selectedPendingAuto && tabHasContent(selectedEngine)) {
                        // Preloading off for this engine: nothing loads until the user acts.
                        // The sheet column is 800dp tall but peek height shows only its
                        // upper half — a centered placeholder falls below the fold. Lift
                        // it into view while not expanded; it eases back to center as
                        // the sheet expands.
                        val sheetExpanded = scaffoldState.bottomSheetState.targetValue == SheetValue.Expanded
                        val placeholderLift by animateFloatAsState(if (sheetExpanded) 0f else 1f, label = "preloadPlaceholderLift")
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // Other engines' background WebViews stack above this Box
                                // (alpha 0 but still hit-testable) and swallow every tap —
                                // draw above them and shield empty areas from touches.
                                .zIndex(2f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {}
                                .padding(32.dp)
                                .graphicsLayer { translationY = -placeholderLift * 220.dp.toPx() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    painter = painterResource(id = selectedEngine.iconRes),
                                    contentDescription = null,
                                    modifier = Modifier.size(56.dp),
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.preload_off_title, selectedEngine.getDisplayName(context)),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(
                                        if (selectedPreloadOn) R.string.preload_on_note else R.string.preload_off_note
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(20.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    FilledTonalButton(onClick = {
                                        if (!initializedEngines.contains(selectedEngine)) {
                                            initializedEngines.add(selectedEngine)
                                        }
                                    }) {
                                        Text(stringResource(R.string.preload_load_now))
                                    }
                                    if (!selectedPreloadOn) {
                                        OutlinedButton(onClick = {
                                            uiPreferences.setPreloadEnabled(selectedEngine, true)
                                            preloadEnabled = preloadEnabled + (selectedEngine to true)
                                            // Turning it on also loads the tab now — the
                                            // placeholder's job is done either way.
                                            if (!initializedEngines.contains(selectedEngine)) {
                                                initializedEngines.add(selectedEngine)
                                            }
                                        }) {
                                            Text(stringResource(R.string.preload_turn_on))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Dynamic Settings Update (User Agent etc) - Now handled at top level
                    // Cleanup on Dispose
                    DisposableEffect(Unit) {
                        onDispose {
                            webViews.values.forEach { 
                                it.stopLoading()
                                it.clearHistory()
                                it.clearCache(true)
                                it.loadUrl("about:blank")
                                it.destroy() 
                            }
                            webViews.clear()
                        }
                    }

                    // Render WebViews
                    searchEngines.forEach { engine ->
                         // Logic: Render if it's in the initialized set (Smart Loading)
                         // This ensures we don't load everything at once, but once loaded, we keep it.
                         // AI-chat engines (aiChatUrl != null) render from their pending
                         // payload instead of a hosted URL. An existing AI tab must keep
                         // rendering even after the payload is consumed on "sent" —
                         // otherwise the chat would vanish mid-conversation.
                         if (initializedEngines.contains(engine) &&
                             (tabHasContent(engine) || webViews.containsKey(engine))
                         ) {
                             val url = preloadedUrls[engine]
                             val isSelected = (engine == selectedEngine)

                             androidx.compose.runtime.key(engine) {
                                AndroidView(
                                    factory = { ctx ->
                                        if (webViews.containsKey(engine)) {
                                            // Should not happen with key(), but safety check
                                            val v = webViews[engine]!!
                                            (v.parent as? ViewGroup)?.removeView(v)
                                            v
                                        } else {
                                            val webView = createWebView(ctx, engine)
                                            // Apply current settings
                                             if (isDesktop(engine)) {
                                                 webView.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                                             }

                                            webViews[engine] = webView
                                            when {
                                                // AI-chat engines MUST be routed first: every
                                                // engine's tab target is a direct-upload marker
                                                // now, so the marker check alone would send AI
                                                // engines into uploadPage (crashed the app).
                                                engine.aiChatUrl != null -> {
                                                    // Load the real chat page and mark the tab so
                                                    // every onPageFinished injects the autopost
                                                    // script (payload already stored this circle).
                                                    webView.tag = AI_AUTOPOST_TAG
                                                    webView.loadUrl(engine.aiChatUrl!!)
                                                }
                                                url != null -> {
                                                    // Image-search engine: same-origin direct upload
                                                    // page (guide §4) — POSTs the image the engine's
                                                    // own way from the engine's origin, then navigates
                                                    // to the results. Tagged so onPageFinished clears
                                                    // history once the results replace the page.
                                                    val image = aiAutopostPending[engine]?.first
                                                    if (image != null) {
                                                        webView.tag = DIRECT_UPLOAD_TAG
                                                        val (base, html) =
                                                            ImageSearchUploader.uploadPage(
                                                                engine,
                                                                image,
                                                                java.util.Locale.getDefault().language,
                                                            )
                                                        webView.loadDataWithBaseURL(
                                                            base,
                                                            html,
                                                            "text/html",
                                                            "utf-8",
                                                            null,
                                                        )
                                                    }
                                                }
                                            }
                                            webView
                                        }
                                    },
                                    update = { webView ->
                                        // AI + direct-upload tabs navigate on their own —
                                        // never re-point them at a stored target URL.
                                        if (url != null && !url.startsWith("direct-upload:") &&
                                            webView.url != url && url != webView.originalUrl
                                        ) {
                                            webView.loadUrl(url)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .zIndex(if (isSelected) 1f else 0f)
                                        .graphicsLayer { 
                                            alpha = if (isSelected) 1f else 0f 
                                        }
                                )
                             }
                        }
                    }

                    // While the sheet is only peeked (55%), the WebView consumes
                    // vertical drags and scrolls the half-expanded page instead of
                    // letting the user expand the sheet. A shield over the web area
                    // expands the sheet on the first touch; once expanded it
                    // disappears and the page is fully interactive. Not shown in the
                    // preload-placeholder state (that state has its own shield).
                    if (scaffoldState.bottomSheetState.targetValue != SheetValue.Expanded &&
                        (selectedInitialized || selectedPendingAuto)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(2f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    scope.launch { scaffoldState.bottomSheetState.expand() }
                                }
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { change, _ ->
                                        change.consume()
                                        scope.launch { scaffoldState.bottomSheetState.expand() }
                                    }
                                },
                        )
                    }
                }
            }
        }
    ) { _ ->
        // Root Box
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent) // Changed from Black to Transparent
        ) {
            // Close button for Copy Mode (Top Left)

            // Friendly Message Overlay (Top Center)
            if (!isTranslatorMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(y = 100.dp) // Offset to not cover potential top icons
                        .zIndex(100f), // Ensure on top
                    contentAlignment = Alignment.TopCenter
                ) {
                    FriendlyMessageBubble(
                        message = friendlyMessage,
                        visible = isMessageVisible
                    )
                }
            }

            // 1. Screenshot Layer
            if (screenshot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Letterbox bars behind the Fit image are solid black, not see-through.
                        .background(Color.Black)
                        // View size for the image-fit mapping (crop-to-search, chips).
                        .onSizeChanged { canvasSizePx = it }
                ) {
                    Image(
                        bitmap = screenshot.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_screenshot),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )


                    // Tint Overlay (Punch-out style) — dimmed during normal CTS use,
                    // hidden in translator mode so the frozen backdrop stays undimmed.
                    // The Canvas renders to its OWN offscreen buffer: BlendMode.Clear then
                    // erases only the tint (the hole), while the image underneath — drawn in
                    // the parent, a separate buffer — stays intact and shows through the hole.
                    // (Offscreen on the parent Box would share one buffer: Clear would erase
                    // the image too and the hole would punch through to the black window.)
                    Canvas(modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = if (isTranslatorMode) 0f else 1f
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }) {
                        val dimAlpha = 0.08f
                        
                        // 1. Draw global dim
                        drawRect(Color.Black.copy(alpha = dimAlpha))
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = OverlayGradientColors.map { it.copy(alpha = dimAlpha) }
                            )
                        )
                        
                        // 2. Clear selection area if it exists
                        if (selectionRect != null && selectionAnim.value > 0f) {
                            val rect = selectionRect!!
                            val progress = selectionAnim.value
                            val holeRect = androidx.compose.ui.geometry.Rect(
                                rect.left.toFloat(), 
                                rect.top.toFloat(), 
                                rect.right.toFloat(), 
                                rect.bottom.toFloat()
                            )
                            
                            // Punch the hole
                            drawRoundRect(
                                color = Color.Transparent,
                                topLeft = holeRect.topLeft,
                                size = holeRect.size,
                                cornerRadius = CornerRadius(min(48f, min(holeRect.width, holeRect.height) / 2f)),
                                blendMode = androidx.compose.ui.graphics.BlendMode.Clear
                            )
                        }
                    }
                }
            }

            // 2. Gradient Border Layer (Overlaying screenshot, clipped to rounded corners)
            // Sibling drawn AFTER the dim/tint layer, so overlay dimness can never
            // wash the border out — it stays at its own alpha regardless of dimAlpha.
            if (showGradientBorder && !isTranslatorMode) {
                AnimatedNeonBorder(visible = isUIVisible, shape = deviceCornerShape)
            }

            // 3. Drawing Canvas (Interactive Layer)
            if (!isTranslatorMode) {
                // Neon glow layer: real gaussian blur (API 31+) turns strong
                // Google-color strokes into a soft cloud that hugs the line.
                // Composed BELOW the sharp canvas, so the white line drawn later
                // covers the glow's interior — color only shows around the edges.
                if (currentPathPoints.size > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Canvas(
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            renderEffect = android.graphics.RenderEffect
                                .createBlurEffect(24f, 24f, android.graphics.Shader.TileMode.CLAMP)
                                .asComposeRenderEffect()
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        }
                    ) {
                        val glowPath = buildSmoothPath(currentPathPoints)
                        // Per-segment pause scale: k=0 (tail) fades first, each
                        // newer segment 60ms later, fingertip last.
                        val segGlowScale: (Int) -> Float = { k ->
                            (1f - (glowPauseMs - k * 60L) / 450f).coerceIn(0f, 1f)
                        }
                        val glowBrush = Brush.linearGradient(
                            colors = OverlayGradientColors,
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                        val measure = androidx.compose.ui.graphics.PathMeasure().apply {
                            setPath(glowPath, false)
                        }
                        val total = measure.length
                        if (total > 4f) {
                            val segCount = 6
                            val segLen = 44.dp.toPx()
                            val fadeStart = maxOf(0f, total - segLen * segCount)
                            for (k in 0 until segCount) {
                                val segStart = maxOf(fadeStart, total - segLen * (segCount - k))
                                val segEnd = minOf(total, segStart + segLen + 2f)
                                if (segEnd - segStart < 2f) continue
                                val frac = (k + 1) / segCount.toFloat()
                                val seg = androidx.compose.ui.graphics.Path().apply {
                                    measure.getSegment(segStart, segEnd, this, true)
                                }
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 44f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    alpha = 0.55f * frac * segGlowScale(k))
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 28f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    alpha = 0.75f * frac * segGlowScale(k))
                            }
                            // Soft fingertip bloom (blurred halo around the line)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to OverlayGradientColors[0].copy(alpha = 0.55f),
                                    0.5f to OverlayGradientColors[2].copy(alpha = 0.30f),
                                    1f to Color.Transparent,
                                    center = currentPathPoints.last(),
                                    radius = 40.dp.toPx()
                                ),
                                alpha = segGlowScale(segCount - 1)
                            )
                        }
                    }
                }
                Canvas(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Draw current path (Real-time): solid white trail with the
                    // Google-color gradient glow riding the fingertip, exactly like
                    // the original Circle to Search. This canvas composes AFTER the
                    // screenshot Box (which holds the dim tint), so the dim can only
                    // darken the screenshot underneath — the stroke stays vivid.
                    if (currentPathPoints.size > 1) {
                        val path = buildSmoothPath(currentPathPoints)
                        // Same tail-first stagger as the blur layer
                        val segGlowScale: (Int) -> Float = { k ->
                            (1f - (glowPauseMs - k * 60L) / 450f).coerceIn(0f, 1f)
                        }
                        val strokeCap = StrokeCap.Round
                        val strokeJoin = StrokeJoin.Round
                        val glowBrush = Brush.linearGradient(
                            colors = OverlayGradientColors,
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )

                        // 1) Neon glow (pure Google colors) drawn UNDER the stroke so
                        // the color lives AROUND the line, never inside it. Four
                        // concentric widths (wide→narrow) fake an outward falloff;
                        // alpha ramps toward the fingertip so the glow rides the finger.
                        val measure = androidx.compose.ui.graphics.PathMeasure().apply {
                            setPath(path, false)
                        }
                        val total = measure.length
                        if (total > 4f) {
                            val segCount = 6
                            val segLen = 44.dp.toPx()
                            val fadeStart = maxOf(0f, total - segLen * segCount)
                            for (k in 0 until segCount) {
                                val segStart = maxOf(fadeStart, total - segLen * (segCount - k))
                                val segEnd = minOf(total, segStart + segLen + 2f)
                                if (segEnd - segStart < 2f) continue
                                val frac = (k + 1) / segCount.toFloat()
                                val seg = androidx.compose.ui.graphics.Path().apply {
                                    measure.getSegment(segStart, segEnd, this, true)
                                }
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 64f, cap = strokeCap, join = strokeJoin),
                                    alpha = 0.06f * frac * segGlowScale(k))
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 52f, cap = strokeCap, join = strokeJoin),
                                    alpha = 0.10f * frac * segGlowScale(k))
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 40f, cap = strokeCap, join = strokeJoin),
                                    alpha = 0.17f * frac * segGlowScale(k))
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 30f, cap = strokeCap, join = strokeJoin),
                                    alpha = 0.30f * frac * segGlowScale(k))
                                drawPath(path = seg, brush = glowBrush,
                                    style = Stroke(width = 24f, cap = strokeCap, join = strokeJoin),
                                    alpha = 0.45f * frac * segGlowScale(k))
                            }
                            // Soft Google-blue bloom around the line at the fingertip
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to OverlayGradientColors[0].copy(alpha = 0.35f),
                                    1f to Color.Transparent,
                                    center = currentPathPoints.last(),
                                    radius = 30.dp.toPx()
                                ),
                                alpha = segGlowScale(segCount - 1)
                            )
                        }

                        // 2) Solid white line drawn ON TOP: the glow only shows
                        // around its edges and the trail itself stays pure white.
                        drawPath(
                            path = path,
                            color = Color.White.copy(alpha = 0.16f),
                            style = Stroke(width = 26f, cap = strokeCap, join = strokeJoin)
                        )
                        drawPath(
                            path = path,
                            color = Color.White,
                            style = Stroke(width = 16f, cap = strokeCap, join = strokeJoin)
                        )
                    }

                    // Draw Lens Animation (Rounded Corner Brackets)
                    if (selectionRect != null && selectionAnim.value > 0f) {
                        val rect = selectionRect!!
                        val progress = selectionAnim.value
                        val left = rect.left.toFloat()
                        val top = rect.top.toFloat()
                        val right = rect.right.toFloat()
                        val bottom = rect.bottom.toFloat()
                        
                        val width = right - left
                        val height = bottom - top
                        // Constant corner look for every frame size: fixed radius and fixed
                        // arm length (what a small square frame used to draw), clamped only
                        // so frames smaller than the radius/arm still render correctly.
                        val maxRadius = min(width, height) / 2f
                        val cornerRadius = min(48f, maxRadius)
                        val armLength = max(cornerRadius, min(64f, maxRadius))

                        // Top Left
                        val tlPath = Path().apply {
                            moveTo(left, top + armLength)
                            lineTo(left, top + cornerRadius)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(left, top, left + 2 * cornerRadius, top + 2 * cornerRadius),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                            lineTo(left + armLength, top)
                        }
                        // Top Right
                        val trPath = Path().apply {
                            moveTo(right - armLength, top)
                            lineTo(right - cornerRadius, top)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(right - 2 * cornerRadius, top, right, top + 2 * cornerRadius),
                                startAngleDegrees = 270f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                            lineTo(right, top + armLength)
                        }
                        // Bottom Right
                        val brPath = Path().apply {
                            moveTo(right, bottom - armLength)
                            lineTo(right, bottom - cornerRadius)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(right - 2 * cornerRadius, bottom - 2 * cornerRadius, right, bottom),
                                startAngleDegrees = 0f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                            lineTo(right - armLength, bottom)
                        }
                        // Bottom Left
                        val blPath = Path().apply {
                            moveTo(left + armLength, bottom)
                            lineTo(left + cornerRadius, bottom)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(left, bottom - 2 * cornerRadius, left + 2 * cornerRadius, bottom),
                                startAngleDegrees = 90f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                            lineTo(left, bottom - armLength)
                        }

                        val bracketAlpha = progress
                        val bracketStroke = Stroke(width = 12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        
                        // Draw Brackets (Solid White)
                        listOf(tlPath, trPath, brPath, blPath).forEach { p ->
                            drawPath(p, Color.White, style = bracketStroke, alpha = bracketAlpha)
                        }
                        
                        // Optional: Flash effect inside
                         drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(cornerRadius),
                            style = Stroke(width = 4f),
                            alpha = (1f - progress) * 0.5f
                         )
                    }
                }

            }

            // Circle-draw gestures + instant OCR overlays. The drag detector is the PARENT of
            // the word overlay, not a lower sibling: an ancestor is always in the hit path, the
            // child sees events first (taps and handle-drags stay with text selection, since it
            // consumes them), and plain drags fall through to circle drawing — the same
            // container/overlay split the translator module uses for pan vs. word selection.
            if (!isTranslatorMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { beginCircleDrag(it) },
                                onDrag = { change, _ -> moveCircleDrag(change) },
                                onDragEnd = { endCircleDrag() },
                            )
                        }
                ) {
                    if (screenshot != null && !isEntityExtractMode) {
                        val words = instantWords
                        if (words != null) {
                            WordSelectionOverlay(
                                words = words.sourceWords,
                                imageWidth = words.imageWidth,
                                imageHeight = words.imageHeight,
                                modifier = Modifier.fillMaxSize(),
                                onSelectionChanged = { selected ->
                                    wordSelected = selected
                                    // Mutually exclusive with the drawn circle: selecting
                                    // text drops the frame (and its crop) so only one stays.
                                    if (selected && selectionRect != null) {
                                        selectionRect = null
                                        selectedBitmap = null
                                    }
                                },
                                clearSelectionSignal = wordSelectionClearSignal,
                                // Long-press a word to anchor, drag to extend — the circle
                                // drag must not fire for the same touch once anchored.
                                longPressDrag = true,
                                pendingSelectRegion = pendingWordSelectRegion,
                                onSelectRegionHandled = { pendingWordSelectRegion = null },
                                // In-app privacy web search instead of the system chooser:
                                // the query first, then the compact engine dock. Any open
                                // results sheet closes — the dock sits above the screen.
                                onWebSearch = { query ->
                                    webSearchQuery = query
                                    webSearchEngine = null
                                    showWebSearchPicker = true
                                },
                            )
                        } else if (!instantOcrDone) {
                            instantRegions?.let { regions ->
                                ScanAnimationOverlay(
                                    regions = regions,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }

            // 4. Header (Top)
            androidx.compose.animation.AnimatedVisibility(
                visible = isUIVisible && !isEntityExtractMode && !isTranslatorMode,
                enter = androidx.compose.animation.slideInVertically(
                    initialOffsetY = { -it }, // Commence au-dessus de l'écran (-100%)
                    animationSpec = tween(500, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                ),
                modifier = Modifier.align(Alignment.TopCenter).zIndex(2000f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 4.dp, start = 16.dp, end = 16.dp)
                        .align(Alignment.TopCenter),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    IconButton(
                        onClick =
                            {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                onClose()
                            },
                        modifier = Modifier
                            .background(Color.Gray.copy(alpha = 0.5f), CircleShape)
                            .size(40.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close), tint = Color.White)
                    }
                    Spacer(modifier = Modifier.weight(1f))

                    // Action Button (Menu)
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                            .size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        var showMenu by remember { mutableStateOf(false) }
                        IconButton(onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            showMenu = true
                        }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_menu),
                                tint = Color.White
                            )
                        }

                        androidx.compose.material3.DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                            tonalElevation = 6.dp
                        ) {
                            val isDesktop = isDesktop(selectedEngine)
                            // AI-chat tabs manage their own UA (Brave Leo must stay
                            // desktop for the autopost; duck.ai is tuned for mobile),
                            // so the desktop/mobile toggle can't do anything there —
                            // hide it instead of offering a no-op.
                            if (selectedEngine.aiChatUrl == null) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(if (isDesktop) stringResource(R.string.menu_mobile_mode) else stringResource(R.string.menu_desktop_mode)) },
                                    leadingIcon = {
                                        Icon(
                                            if (isDesktop) Icons.Default.Smartphone else Icons.Default.DesktopWindows,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        val newSet = desktopModeEngines.toMutableSet()
                                        if (newSet.contains(selectedEngine)) {
                                            newSet.remove(selectedEngine)
                                        } else {
                                            newSet.add(selectedEngine)
                                        }
                                        desktopModeEngines = newSet
                                        showMenu = false
                                    }
                                )
                            }
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (isDarkMode) stringResource(R.string.menu_light_mode) else stringResource(R.string.menu_dark_mode)) },
                                leadingIcon = {
                                    Icon(
                                        if (isDarkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    isDarkMode = !isDarkMode
                                    showMenu = false
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (showGradientBorder) stringResource(R.string.menu_hide_border) else stringResource(R.string.menu_show_border)) },
                                leadingIcon = {
                                    Icon(Icons.Default.BorderOuter, contentDescription = null)
                                },
                                onClick = {
                                    showGradientBorder = !showGradientBorder
                                    showMenu = false
                                }
                            )
                            // OCR language whitelist — mid-list so the bar-adjacent
                            // toggles stay grouped; the dialog itself shows whether
                            // detection is restricted or fully automatic.
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.ocr_lang_title)) },
                                leadingIcon = {
                                    // Keep the standard 24dp slot so the text aligns
                                    // with the other items; center the smaller glyph.
                                    Box(
                                        modifier = Modifier.size(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(id = com.akslabs.circletosearch.R.drawable.ocr),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                                onClick = {
                                    showOcrLangDialog = true
                                    showMenu = false
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_refresh)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                },
                                onClick = {
                                    webViews[selectedEngine]?.reload()
                                    showMenu = false
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_copy_url)) },
                                leadingIcon = {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                                },
                                onClick = {
                                    // Tabs are direct-upload now — copy the tab's LIVE
                                    // url (the stored target is just an internal marker).
                                    val currentUrl = webViews[selectedEngine]?.url ?: searchUrl
                                    if (currentUrl != null) {
                                        val clipboard =
                                            context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        val clip = android.content.ClipData.newPlainText(
                                            "Search URL",
                                            currentUrl
                                        )
                                        clipboard.setPrimaryClip(clip)
                                    }
                                    showMenu = false
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_open_in_browser)) },
                                leadingIcon = {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                                },
                                onClick = {
                                    val currentUrl = webViews[selectedEngine]?.url ?: searchUrl
                                    if (currentUrl != null) {
                                        try {
                                            val intent = android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(currentUrl)
                                            )
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            android.util.Log.e(
                                                "CircleToSearch",
                                                "Failed to open browser",
                                                e
                                            )
                                        }
                                    }
                                    showMenu = false
                                }
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_settings)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Settings, contentDescription = null)
                                },
                                onClick = {
                                    showSettingsScreen = true
                                    showMenu = false
                                }
                            )
                        }
                    }
                    }

                    // Branding is centered on its own layer so the button
                    // cluster on either side never shifts it off-center.
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selectedEngine.name == "Google") {
                            // Si c'est Google, on affiche ta belle typo officielle
                            Image(
                                painter = painterResource(id = com.akslabs.circletosearch.R.drawable.googletypo),
                                contentDescription = stringResource(R.string.cd_google_search),
                                modifier = Modifier.height(50.dp), // Hauteur ajustable selon ton PNG
                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White)
                            )
                        } else {
                            // Si c'est Bing, Yandex, etc., on garde le texte stylé d'origine
                            Text(
                                text = selectedEngine.getDisplayName(context),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            )
                        }
                    }
                }
            }
            // Translate the live screen underneath Circle to Search: close CTS and
            // run the overlay on the frozen capture over the interactive screen
            // (tap-through, no tap-to-copy). Shared by the translate button's
            // long-press and the bottom-bar "Screen" button.
            val translateLiveScreen: () -> Unit = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                val bmp = screenshot
                if (bmp != null) {
                    selectionRect = null
                    selectedBitmap = null
                    isSearching = false
                    currentPathPoints.clear()
                    scope.launch { selectionAnim.snapTo(0f) }

                    val translatorService = CircleToSearchAccessibilityService.instance
                    // The live screen stays interactive underneath, so the result
                    // overlay must pass taps through (no tap-to-copy).
                    val started = translatorService?.translateCapturedScreen(bmp, TRANSLATE_TRIGGER_DELAY_MS, tapToCopy = false) ?: false
                    if (started) {
                        onClose()
                    } else {
                        // No accessibility service: assistant permission can't run the
                        // live screen (no current-screen capture, no touch-to-clear),
                        // so fall back to the regular captured translate — what a
                        // short press does — instead of a degraded live mode.
                        isTranslatorMode = true
                        val startedTranslate = com.akslabs.circletosearch.AssistantTranslateOverlay.start(bmp, TRANSLATE_HIDE_DELAY_MS) {
                            isTranslatorMode = false
                        }
                        if (!startedTranslate) {
                            isTranslatorMode = false
                            android.widget.Toast.makeText(context, context.getString(R.string.toast_translate_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    android.widget.Toast.makeText(context, context.getString(R.string.toast_translate_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                }
            }

            // 5. Bottom Bar — Material 3 Expressive two-row card
            // the bar can be dragged up so the words under it can be picked: it follows the finger's speed and settles
            // at the bottom, the middle or the top, and starts at the bottom each time it opens
            val barScreenH = with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
            val barTopGap = with(density) { 56.dp.toPx() }
            var barH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val barRange = (barScreenH - barH - barTopGap).coerceAtLeast(0f)
            val barStops = remember(barRange) { listOf(0f, -barRange / 2f, -barRange) }
            val barY = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(barRange) {
                // every opening starts at the bottom (a middle stop kept from before left it in the middle of the screen)
                if (barH > 0 && !barY.isRunning) barY.snapTo(barStops[0])
            }
            val barDrag = Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, barY.value.toInt()) }
                .onSizeChanged { barH = it.height }
                .pointerInput(barRange) {
                    val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { vt.resetTracking() },
                        onVerticalDrag = { ch, dy ->
                            vt.addPosition(ch.uptimeMillis, ch.position)
                            ch.consume()
                            scope.launch { barY.snapTo((barY.value + dy).coerceIn(-barRange, 0f)) }
                        },
                        onDragEnd = {
                            val v = vt.calculateVelocity().y
                            val aim = barY.value + v * 0.2f
                            val i = barStops.indices.minByOrNull { kotlin.math.abs(barStops[it] - aim) } ?: 0
                            scope.launch {
                                barY.animateTo(barStops[i], androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 260f), initialVelocity = v)
                            }
                        },
                        onDragCancel = {
                            val i = barStops.indices.minByOrNull { kotlin.math.abs(barStops[it] - barY.value) } ?: 0
                            scope.launch { barY.animateTo(barStops[i]) }
                        }
                    )
                }
            androidx.compose.animation.AnimatedVisibility(
                visible = isUIVisible && !isEntityExtractMode && !isTranslatorMode && !wordSelected,
                enter = slideInVertically(
                    initialOffsetY = { it }, // slides up from below
                    animationSpec = tween(300, easing = androidx.compose.animation.core.CubicBezierEasing(0f, 0f, 0.2f, 1f))
                ) + fadeIn(animationSpec = tween(300)),
                exit = slideOutVertically(
                    targetOffsetY = { it }, // slides back down
                    animationSpec = tween(200, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 1f, 1f))
                ) + fadeOut(animationSpec = tween(200)),
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(2000f)
            ) {
                // ── Outer card container ──────────────────────────────────────────
                androidx.compose.material3.Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .then(barDrag)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 8.dp,
                    tonalElevation = 4.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // ── ROW 1: Search Pill + Instant Actions (Song, Translate) ──
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Main Search Pill
                            androidx.compose.material3.Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(60.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 2.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // App logo
                                    Image(
                                        painter = painterResource(id = com.akslabs.circletosearch.R.drawable.circletosearch),
                                        contentDescription = stringResource(R.string.cd_logo),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clickable {
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                scope.launch { scaffoldState.bottomSheetState.expand() }
                                            }
                                    )

                                    Spacer(modifier = Modifier.weight(1f))

                                    // Lens Button
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            if (screenshot != null) {
                                                // Trigger Lens directly as this is the explicit Lens button
                                                // but do NOT change the global preference.
                                                val path = ImageUtils.saveBitmap(context, screenshot)
                                                val uri = android.net.Uri.fromFile(java.io.File(path))
                                                searchWithGoogleLens(uri, context)
                                                // Lens is launching on top: stop close from
                                                // reordering the previous app back over it.
                                                CircleToSearchAccessibilityService.instance?.suppressNextReturnToApp()
                                                onClose()
                                            }
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(painterResource(id = com.akslabs.circletosearch.R.drawable.circletosearch), contentDescription = stringResource(R.string.cd_lens), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                                    }
                                }
                            }

                            // Circular Button: Translate
                            // Short press: freeze CTS (chrome hides, screenshot stays) and run the module's
                            //   translator overlay on the capture; close/back returns to Circle to Search.
                            // Long press: close CTS and run the same overlay on the real screen (bubble behavior).
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .combinedClickable(
                                        onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            val bmp = screenshot
                                            if (bmp == null) {
                                                android.widget.Toast.makeText(context, context.getString(R.string.toast_translate_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                                                return@combinedClickable
                                            }
                                            selectionRect = null
                                            selectedBitmap = null
                                            isSearching = false
                                            currentPathPoints.clear()
                                            scope.launch { selectionAnim.snapTo(0f) }

                                            val translatorService = CircleToSearchAccessibilityService.instance
                                            if (translatorService != null) {
                                                isTranslatorMode = true
                                                // OCR starts now; only the overlay chrome waits for the hide delay.
                                                val started = translatorService.translateCapturedScreen(bmp, TRANSLATE_HIDE_DELAY_MS, onClosed = {
                                                    isTranslatorMode = false
                                                })
                                                if (started) return@combinedClickable
                                                isTranslatorMode = false
                                            }
                                            // No accessibility service (or its bridge failed):
                                            // show the module's translate overlay hosted in our
                                            // own activity — same OverlayUI chrome as the a11y path.
                                            isTranslatorMode = true
                                            val startedTranslate = com.akslabs.circletosearch.AssistantTranslateOverlay.start(bmp, TRANSLATE_HIDE_DELAY_MS) {
                                                isTranslatorMode = false
                                            }
                                            if (!startedTranslate) {
                                                isTranslatorMode = false
                                                android.widget.Toast.makeText(context, context.getString(R.string.toast_translate_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onLongClick = {
                                            translateLiveScreen()
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painterResource(id = com.akslabs.circletosearch.R.drawable.translate_indic_24px),
                                    contentDescription = stringResource(R.string.cd_translate),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // ── ROW 2: Action buttons ───────────────────────────────
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 0.dp), // Maximize space for labels
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            @Composable
                            fun BottomBarButton(
                                label: String, 
                                icon: @Composable () -> Unit, 
                                enabled: Boolean = true,
                                onClick: () -> Unit
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        FilledTonalIconButton(
                                            onClick = { 
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                onClick() 
                                            },
                                            enabled = enabled,
                                            modifier = Modifier.size(48.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                            )
                                        ) { icon() }
                                        
                                        Spacer(modifier = Modifier.height(4.dp))
                                        
                                        Text(
                                            text = label, 
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp, 
                                                lineHeight = 12.sp,
                                                letterSpacing = (-0.4).sp,
                                                fontWeight = FontWeight.Medium
                                            ), 
                                            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f), 
                                            textAlign = TextAlign.Center, 
                                            maxLines = 1,
                                            overflow = TextOverflow.Visible,
                                            modifier = Modifier.padding(horizontal = 0.dp)
                                        )
                                    }
                                }
                            }

                            // Camera — needs no dialog when access is already there.
                            // Granted → the module's live camera (full live-translate
                            // experience). Not granted → the system camera via
                            // ACTION_IMAGE_CAPTURE, which never prompts, instead of
                            // dropping the user into the module just to hit a
                            // permission dialog they did not ask for.
                            BottomBarButton(stringResource(R.string.label_camera), {
                                Icon(painterResource(id = dev.davidv.translator.R.drawable.camera), null, modifier = Modifier.size(22.dp))
                            }) {
                                if (!hasCameraPermission()) {
                                    // No access yet: the module's live camera would only
                                    // greet the user with a permission dialog they never
                                    // asked for, so take the photo with the system camera
                                    // instead (which asks only if the platform demands it).
                                    launchSystemCapture()
                                } else {
                                    // Clear any lingering translator overlay windows so a
                                    // stale touchable result/select window can't intercept
                                    // taps inside the camera screen.
                                    CircleToSearchAccessibilityService.instance?.closeTranslateOverlay()
                                    // Return target: closing the image result re-launches this
                                    // overlay (the original capture stays in BitmapRepository —
                                    // CLEAR_TASK destroys the old instance without finishing it).
                                    val cameraIntent = android.content.Intent(context, dev.davidv.translator.MainActivity::class.java)
                                        .putExtra(dev.davidv.translator.MainActivity.EXTRA_OPEN_LIVE_CAMERA, true)
                                        .putExtra(
                                            dev.davidv.translator.MainActivity.EXTRA_CALLER_COMPONENT,
                                            android.content.ComponentName(context, com.akslabs.circletosearch.OverlayActivity::class.java),
                                        )
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                    runCatching {
                                        context.startActivity(cameraIntent)
                                    }.onFailure {
                                        android.widget.Toast.makeText(context, context.getString(R.string.toast_translate_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }

                            // More Apps
//                            BottomBarButton("More Apps", { Icon(Icons.Default.Apps, null) }) {
//                                showMoreAppsSheet = true
//                            }

                            // Pin
//                            val isPinEnabled = selectedBitmap != null
//                            BottomBarButton(
//                                label = "Pin",
//                                icon = { Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(22.dp)) },
//                                enabled = isPinEnabled
//                            ) {
//                                selectedBitmap?.let { bmp ->
//                                    CircleToSearchAccessibilityService.pinArea(bmp, selectionRect ?: android.graphics.Rect())
//                                    (context as? android.app.Activity)?.finish()
//                                }
//                            }

                            // Smart Entity Extractor — instant OCR over the screenshot using
                            // the translator module's recognition (no Tesseract, no re-OCR).
                            // COMMENTED OUT: SmartScan now runs automatically (default on) —
                            // extraction now runs automatically when the OCR completes. Restore this
                            // button to bring back manual triggering:
                            /*
                            BottomBarButton(stringResource(R.string.label_smartscan), { Icon(Icons.Default.Search, null, modifier = Modifier.size(22.dp)) }) {
                                isEntityExtractMode = true
                                if (detectedEntities.isEmpty() && !isExtractingEntities) {
                                    isExtractingEntities = true
                                    val cachedWords = instantWords?.sourceWords
                                    val scanGeneration = entityScanGeneration
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        val bmp = screenshot ?: return@launch
                                        val sourceWords = cachedWords ?: InstantOcrScanner.scan(context, bmp) { }?.words?.sourceWords
                                        if (sourceWords == null) {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                isExtractingEntities = false
                                            }
                                            return@launch
                                        }
                                        val entities = mutableListOf<SmartEntity>()

                                        val urlRegex = android.util.Patterns.WEB_URL.toRegex()
                                        val emailRegex = android.util.Patterns.EMAIL_ADDRESS.toRegex()
                                        val phoneRegexLine = Regex("""(\+?[\d\s\-\(\).]{9,20})""")
                                        val upiRegex = Regex("""[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z]{2,64}""")

                                        // Group recognized words into lines; phone matches map into
                                        // the line's union bounds by character ratio, like before.
                                        sourceWords.groupBy { it.lineIndex }.forEach { (_, lineWords) ->
                                            val lineText = lineWords.joinToString(" ") { it.text }
                                            var left = Float.MAX_VALUE
                                            var top = Float.MAX_VALUE
                                            var right = -Float.MAX_VALUE
                                            var bottom = -Float.MAX_VALUE
                                            lineWords.forEach { w ->
                                                left = min(left, w.bounds.cx - w.bounds.width / 2f)
                                                top = min(top, w.bounds.cy - w.bounds.height / 2f)
                                                right = max(right, w.bounds.cx + w.bounds.width / 2f)
                                                bottom = max(bottom, w.bounds.cy + w.bounds.height / 2f)
                                            }
                                            phoneRegexLine.findAll(lineText).forEach { match ->
                                                val phoneCandidate = match.value.trim()
                                                if (phoneCandidate.count { it.isDigit() } >= 10) {
                                                    val startIdx = match.range.first
                                                    val endIdx = match.range.last + 1
                                                    val ratioStart = startIdx.toFloat() / lineText.length.coerceAtLeast(1)
                                                    val ratioEnd = endIdx.toFloat() / lineText.length.coerceAtLeast(1)
                                                    val entityBounds = android.graphics.RectF(
                                                        left + (ratioStart * (right - left)),
                                                        top,
                                                        left + (ratioEnd * (right - left)),
                                                        bottom
                                                    )
                                                    entities.add(SmartEntity.Phone(phoneCandidate, entityBounds, context.getString(R.string.entity_type_phone)))
                                                }
                                            }
                                        }
                                        sourceWords.forEach { word ->
                                            val txt = word.text.trim()
                                            val wordBounds = android.graphics.RectF(
                                                word.bounds.cx - word.bounds.width / 2f,
                                                word.bounds.cy - word.bounds.height / 2f,
                                                word.bounds.cx + word.bounds.width / 2f,
                                                word.bounds.cy + word.bounds.height / 2f
                                            )
                                            if (emailRegex.matches(txt)) entities.add(SmartEntity.Email(txt, wordBounds, context.getString(R.string.entity_type_email)))
                                            else if (upiRegex.matches(txt)) entities.add(SmartEntity.Upi(txt, wordBounds, context.getString(R.string.entity_type_upi)))
                                            else if (urlRegex.matches(txt)) entities.add(SmartEntity.Url(txt, wordBounds, context.getString(R.string.entity_type_link)))
                                        }
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                            isExtractingEntities = false
                                            // Discard results if the canvas image changed mid-scan.
                                            if (scanGeneration == entityScanGeneration) {
                                                detectedEntities = entities
                                            }
                                        }
                                    }
                                }
                            }
                            */

                            // Donate
//                            BottomBarButton("Donate", { Icon(painterResource(id = com.akslabs.circletosearch.R.drawable.donation), null, modifier = Modifier.size(22.dp)) }) {
//                                showDonateSheet = true
//                            }

                            // QR Scan
                            BottomBarButton(stringResource(R.string.label_scan_qr), { Icon(Icons.Default.QrCode, null) }) {
                                qrScanBitmap = selectedBitmap ?: screenshot
                                showQrSheet = true
                            }

                            // Fullscreen
                            BottomBarButton(stringResource(R.string.label_fullscreen), { Icon(Icons.Default.Fullscreen, null) }) {
                                if (screenshot != null) {
                                    // Full-image selection in screen space (view size, not bitmap size).
                                    val viewW = if (canvasSizePx.width > 0) canvasSizePx.width else screenshot.width
                                    val viewH = if (canvasSizePx.height > 0) canvasSizePx.height else screenshot.height
                                    selectionRect = Rect(0, 0, viewW, viewH)
                                    currentPathPoints.clear()
                                    scope.launch { 
                                        selectionAnim.snapTo(0f)
                                        selectionAnim.animateTo(1f, tween(600))
                                        selectedBitmap = screenshot
                                        isSearching = true 
                                    }
                                }
                            }

                            // Gallery — camera-or-gallery sheet. Neither tile needs a
                            // permission: the camera writes into our FileProvider, and
                            // the gallery tile opens the system photo picker.
                            BottomBarButton(stringResource(R.string.label_gallery), { Icon(painterResource(id = com.akslabs.circletosearch.R.drawable.ic_gallery), null, modifier = Modifier.size(22.dp)) }) {
                                showImageSource = true
                            }

                            // Screen — translate the current live screen (same as long-pressing
                            // Translate). Only with accessibility: assistant permission can't
                            // offer the live screen behavior, so the button is hidden.
                            if (CircleToSearchAccessibilityService.instance != null) {
                                BottomBarButton(stringResource(R.string.label_translate_screen), {
                                    Icon(
                                        painterResource(id = com.akslabs.circletosearch.R.drawable.translate_screen),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }) {
                                    translateLiveScreen()
                                }
                            }
                        }
                    }
                }
            }

            // Phase 44: Smart Entity Extractor Exit Overlay (Full Screen tap capture)
            if (isEntityExtractMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2550f)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                isEntityExtractMode = false
                            }
                        }
                )
            }

            // 4. Selection Actions (Share/Save/Pin) - in-window toolbar styled like the
            // system text-selection toolbar. Drawn inside the scaffold content so the
            // bottom sheet always covers it (lower z than the sheet).
            if (selectionRect != null && selectionAnim.value == 1f && !isTranslatorMode) {
                val rect = selectionRect!!
                val density = androidx.compose.ui.platform.LocalDensity.current
                val leftPx = rect.left.toFloat()
                val topPx = rect.top.toFloat()
                val rightPx = rect.right.toFloat()
                val bottomPx = rect.bottom.toFloat()

                val leftDp = with(density) { leftPx.toDp() }
                val topDp = with(density) { topPx.toDp() }
                val rightDp = with(density) { rightPx.toDp() }
                val bottomDp = with(density) { bottomPx.toDp() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2000f)
                ) {
                    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
                    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
                    val centerX = (leftDp + rightDp) / 2
                    Box(
                        modifier = Modifier
                            .offset(
                                x = (centerX - 160.dp).coerceIn(0.dp, screenWidth - 320.dp),
                                y = if (topPx > 200f) (topDp - 72.dp).coerceAtLeast(16.dp) else (bottomDp + 16.dp).coerceAtMost(screenHeight - 80.dp)
                            )
                            .width(320.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            tonalElevation = 4.dp,
                            shadowElevation = 8.dp
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // SHARE
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = {
                                        if (selectedBitmap != null) {
                                            scope.launch {
                                                try {
                                                    val fileName = "selection_${java.util.UUID.randomUUID()}.png"
                                                    val path = ImageUtils.saveBitmap(context, selectedBitmap!!, fileName)
                                                    val file = java.io.File(path)
                                                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "com.akslabs.circletosearch.fileprovider", file)
                                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                        type = "image/png"
                                                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                        clipData = android.content.ClipData.newRawUri("Selection", uri)
                                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(android.content.Intent.createChooser(shareIntent, context.getString(R.string.share_chooser_title)).apply {
                                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    })
                                                } catch (e: Exception) {
                                                    android.util.Log.e("CircleToSearch", "Failed to share selection", e)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(48.dp),
                                    shape = CircleShape,
                                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    elevation = null,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.label_share),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal
                                        )
                                    )
                                }

                                // SAVE
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = {
                                        if (selectedBitmap != null) {
                                            val success = ImageUtils.saveToGallery(context, selectedBitmap!!)
                                            if (success) {
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                android.widget.Toast.makeText(context, context.getString(R.string.toast_saved_to_gallery), android.widget.Toast.LENGTH_SHORT).show()
                                            } else {
                                                android.widget.Toast.makeText(context, context.getString(R.string.toast_failed_to_save), android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(48.dp),
                                    shape = CircleShape,
                                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    elevation = null,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.save),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal
                                        )
                                    )
                                }

                                // PIN
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = {
                                        if (selectedBitmap != null && selectionRect != null) {
                                            val pinned = CircleToSearchAccessibilityService.pinArea(selectedBitmap!!, selectionRect!!)
                                            if (pinned) {
                                                (context as? android.app.Activity)?.finish()
                                            } else {
                                                android.widget.Toast.makeText(context, context.getString(R.string.toast_accessibility_permission_needed), android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(48.dp),
                                    shape = CircleShape,
                                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    elevation = null,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.pin),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

        // --- NEW: QR Overlay Chips (High Layer) ---
        if (screenshot != null && !isTranslatorMode) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().zIndex(2500f)) {
                val screenWidth = maxWidth
                val screenHeight = maxHeight
                val bitmapWidth = screenshot.width.toFloat()
                val bitmapHeight = screenshot.height.toFloat()
                // ContentScale.Fit mapping — chips sit over the letterboxed image, in dp.
                val t = fitMapping(screenWidth.value, screenHeight.value, bitmapWidth, bitmapHeight)

                android.util.Log.d("CircleToSearch", "Rendering QR Chips: count=${detectedQrCodes.size}")
                detectedQrCodes.forEach { qr ->
                    qr.bounds?.let { bounds ->
                        val chipX = t.offsetX + bounds.centerX() * t.scale
                        val chipY = t.offsetY + bounds.centerY() * t.scale
                        val isUrl = qr.result is QrResult.Url

                        // Using a Box with pointerInput to consume taps and prevent circling
                        Box(
                            modifier = Modifier
                                .offset(x = chipX.dp - 24.dp, y = chipY.dp - 24.dp)
                                .size(48.dp)
                                .shadow(6.dp, CircleShape)
                                .background(Color.White, CircleShape)
                                .border(1.5.dp, if(isUrl) Color(0xFF1A73E8) else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape)
                                .pointerInput(qr) {
                                    detectTapGestures {
                                        selectedQrResult = qr
                                        qrScanBitmap = null 
                                        showQrSheet = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.QrCode, 
                                null, 
                                tint = if(isUrl) Color(0xFF1A73E8) else MaterialTheme.colorScheme.primary, 
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        
                        val label = qrResultShortLabel(qr.result, context)
                        if (label.isNotEmpty()) {
                            Surface(
                                modifier = Modifier
                                    .offset(x = chipX.dp + 28.dp, y = chipY.dp - 12.dp)
                                    .pointerInput(qr) {
                                        detectTapGestures {
                                            selectedQrResult = qr
                                            qrScanBitmap = null 
                                            showQrSheet = true
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.95f),
                                tonalElevation = 4.dp,
                                shadowElevation = 4.dp,
                                border = if(isUrl) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1A73E8).copy(alpha = 0.3f)) else null
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if(isUrl) Color(0xFF1A73E8) else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if(isUrl) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // --- Phase 44: Smart Entity Extractor Overlay Chips ---
        if (detectedEntities.isNotEmpty() && screenshot != null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().zIndex(2600f)) {
                val screenWidth = maxWidth
                val screenHeight = maxHeight
                val bitmapWidth = screenshot.width.toFloat()
                val bitmapHeight = screenshot.height.toFloat()
                // ContentScale.Fit mapping — chips sit over the letterboxed image, in dp.
                val t = fitMapping(screenWidth.value, screenHeight.value, bitmapWidth, bitmapHeight)

                if (isExtractingEntities) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.material3.CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.label_extracting_entities), color = Color.White)
                        }
                    }
                }

                detectedEntities.forEach { entity ->
                    val chipX = t.offsetX + entity.bounds.centerX() * t.scale
                    val chipY = t.offsetY + entity.bounds.centerY() * t.scale

                    // Main Chip Icon
                    Box(
                        modifier = Modifier
                            .offset(x = chipX.dp - 24.dp, y = chipY.dp - 24.dp)
                            .size(48.dp)
                            .shadow(6.dp, CircleShape)
                            .background(Color.White, CircleShape)
                            .border(1.5.dp, entity.sourceColor, CircleShape)
                            .clickable {
                                try {
                                    // Auto-copy clicked content to clipboard
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText(entity.typeName, entity.text)
                                    clipboard.setPrimaryClip(clip)

                                    val intent = when(entity) {
                                        is SmartEntity.Url -> android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(if (!entity.text.startsWith("http")) "http://${entity.text}" else entity.text))
                                        is SmartEntity.Email -> android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:${entity.text}"))
                                        is SmartEntity.Phone -> android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:${entity.text}"))
                                        is SmartEntity.Upi -> android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("upi://pay?pa=${entity.text}"))
                                    }
                                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                    detectedEntities = emptyList()
                                    isEntityExtractMode = false
                                } catch (e: Exception) {}
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(entity.icon, null, tint = entity.sourceColor, modifier = Modifier.size(24.dp))
                    }
                    
                    // Label Chip
                    Surface(
                        modifier = Modifier
                            .offset(x = chipX.dp + 28.dp, y = chipY.dp - 12.dp)
                            .clickable {
                                try {
                                    val intent = when(entity) {
                                        is SmartEntity.Url -> android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(if (!entity.text.startsWith("http")) "http://${entity.text}" else entity.text))
                                        is SmartEntity.Email -> android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:${entity.text}"))
                                        is SmartEntity.Phone -> android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:${entity.text}"))
                                        is SmartEntity.Upi -> android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("upi://pay?pa=${entity.text}"))
                                    }
                                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                    detectedEntities = emptyList()
                                    isEntityExtractMode = false
                                } catch (e: Exception) {}
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.95f),
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, entity.sourceColor.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = entity.text,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = entity.sourceColor,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Input shield while the translator overlay owns the screen: consumes touches so
        // the hidden chrome underneath can't be tapped (module windows sit above this).
        if (isTranslatorMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(4000f)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }

        // QR Code Result Sheet
        if (showQrSheet) {
            // Full-screen invisible overlay to catch "click outside"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2500f)
                    .background(Color.Black.copy(alpha = 0.01f)) // Almost invisible but catches taps
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { 
                        showQrSheet = false
                        selectedQrResult = null
                    }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
                    .zIndex(3000f),
                contentAlignment = Alignment.BottomCenter
            ) {
                // Ensure BackHandler is active when sheet is shown
                androidx.activity.compose.BackHandler {
                    showQrSheet = false
                    selectedQrResult = null
                }

                QrCodeResultSheet(
                    context = context,
                    bitmap = qrScanBitmap,
                    onDismiss = { 
                        showQrSheet = false
                        selectedQrResult = null
                    },
                    initialResults = detectedQrCodes,
                    initialPage = if (selectedQrResult != null) detectedQrCodes.indexOf(selectedQrResult!!) else 0
                )
            }
        }

        // Privacy web search: a compact floating dock appears centered on screen when the
        // user taps Web search; picking an engine opens the results sheet. Tabs are lazily
        // created on first open and reloaded only when the query changes.
        if (showWebSearchPicker) {
            // Scrim: tap anywhere outside the dock to dismiss.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3000f)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .pointerInput(Unit) {
                        detectTapGestures { showWebSearchPicker = false }
                    },
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3001f)
                    .pointerInput(Unit) { detectTapGestures { showWebSearchPicker = false } },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        // Swallow taps inside the dock so they don't dismiss it.
                        .pointerInput(Unit) { detectTapGestures {} },
                ) {
                    Column(modifier = Modifier.padding(vertical = 12.dp)) {
                        Text(
                            text = "\"${webSearchQuery}\"",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                        ) {
                            items(webSearchEngines.size) { index ->
                                val engine = webSearchEngines[index]
                                // Launcher-style dock entry: the engine's favicon over its name.
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            // Lazy open: the tab's WebView is created on first
                                            // selection, never before.
                                            if (!webSearchInitialized.contains(engine)) {
                                                webSearchInitialized.add(engine)
                                            }
                                            webSearchEngine = engine
                                            showWebSearchPicker = false
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                ) {
                                    Image(
                                        painter = painterResource(engine.iconRes),
                                        contentDescription = engine.getDisplayName(context),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = engine.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (webSearchEngine != null && webSearchQuery != null) {
            // In-screen sheet instead of ModalBottomSheet: a modal sheet's drag gesture
            // scrolls the sheet instead of the results WebView. This sheet has no drag of
            // its own — the WebView always owns vertical drags. Close via back, scrim tap.
            // Back mirrors the visual search: webview history first, sheet close only
            // when there is nothing left to go back to.
            BackHandler {
                val currentWebView = webSearchEngine?.let { webSearchViews[it] }
                if (currentWebView != null && currentWebView.canGoBack()) {
                    currentWebView.goBack()
                } else {
                    webSearchEngine = null
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2900f)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .pointerInput(Unit) { detectTapGestures { webSearchEngine = null } },
            ) {
                // The tab strip matches the loaded page's own background, so its text and
                // borders derive from the page's luminance, NOT the app theme — a dark
                // results page in a light app theme (or vice versa) would hide the labels.
                val bgIsDark =
                    (0.2126f * webSearchPageBg.red +
                        0.7152f * webSearchPageBg.green +
                        0.0722f * webSearchPageBg.blue) <= 0.5f
                val tabTextSelected = if (bgIsDark) Color.White else Color(0xFF1B1B1F)
                val tabTextUnselected = if (bgIsDark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.6f)
                val tabBorderSelected = if (bgIsDark) Color.White.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.3f)

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.92f)
                        .background(webSearchPageBg, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        // Swallow taps on the chrome so they never reach the scrim.
                        .pointerInput(Unit) { detectTapGestures {} },
                ) {
                    // Drag pill — same visual affordance as the visual-search sheet
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 12.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .background(
                                color = if (bgIsDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(2.dp)
                            )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Tabs — same pill-style strip as the visual search (no default indicator)
                    ScrollableTabRow(
                        selectedTabIndex = webSearchEngine?.let { webSearchEngines.indexOf(it) } ?: -1,
                        edgePadding = 16.dp,
                        containerColor = Color.Transparent,
                        contentColor = if (bgIsDark) Color.White else Color.Black,
                        divider = {},
                        indicator = {},
                    ) {
                        webSearchEngines.forEach { engine ->
                            val selected = webSearchEngine == engine
                            val transition = androidx.compose.animation.core.updateTransition(targetState = selected, label = "WebTab")
                            val scale by transition.animateFloat(label = "Scale") { if (it) 1.05f else 1f }
                            val alpha by transition.animateFloat(label = "Alpha") { if (it) 1f else 0.7f }

                            Tab(
                                selected = selected,
                                onClick = {
                                    webSearchEngine = engine
                                    // Lazy open: the tab's WebView is created on first
                                    // selection, never before.
                                    if (!webSearchInitialized.contains(engine)) {
                                        webSearchInitialized.add(engine)
                                    }
                                },
                                modifier = Modifier.graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                },
                                text = {
                                    Text(
                                        engine.getDisplayName(context),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        modifier = Modifier
                                            .background(
                                                webSearchPageBg,
                                                RoundedCornerShape(16.dp)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (selected) tabBorderSelected else Color.Transparent,
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        color = if (selected) tabTextSelected else tabTextUnselected
                                    )
                                }
                            )
                        }
                    }

                    // Results: one (lazily created) WebView per opened tab; reload only when
                    // the query changes — never on navigation inside the results page.
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        val currentQuery = webSearchQuery
                        webSearchEngines.forEach { engine ->
                            if (webSearchInitialized.contains(engine) && currentQuery != null) {
                                key(engine) {
                                    AndroidView(
                                        factory = { ctx ->
                                            val webView = createPrivacyWebView(ctx)
                                            webSearchViews[engine] = webView
                                            webSearchLoadedQuery[engine] = currentQuery
                                            webView.loadUrl(engine.searchUrl(currentQuery))
                                            webView
                                        },
                                        update = { webView ->
                                            if (webSearchLoadedQuery[engine] != currentQuery) {
                                                webSearchLoadedQuery[engine] = currentQuery
                                                webView.loadUrl(engine.searchUrl(currentQuery))
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(if (engine == webSearchEngine) 1f else 0f)
                                            .graphicsLayer {
                                                alpha = if (engine == webSearchEngine) 1f else 0f
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // "Ask every time": a small confirmation dialog with a dimmed background —
        // the crop stays on-device until the user confirms.
        if (askConfirmVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3000f)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) { detectTapGestures { askConfirmVisible = false } },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .padding(horizontal = 40.dp)
                        .widthIn(max = 320.dp)
                        // Swallow taps inside the dialog so they don't dismiss it.
                        .pointerInput(Unit) { detectTapGestures {} },
                ) {
                    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                        Text(
                            text = stringResource(R.string.ask_visual_search_prompt),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { askConfirmVisible = false }) {
                                Text(stringResource(R.string.ask_confirm_no))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(onClick = {
                                askConfirmVisible = false
                                val overrideMethod = searchModeOverride?.let { if (it) "lens" else "multi" }
                                val method = overrideMethod ?: searchMethodPref
                                if (lastRanBitmap !== selectedBitmap || lastRanMethod != method) {
                                    lastRanBitmap = selectedBitmap
                                    lastRanMethod = method
                                    scope.launch { runVisualSearchNow(method) }
                                }
                            }) {
                                Text(
                                    text = stringResource(R.string.ask_confirm_yes),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showImageSource) {
            ImageSourceSheet(
                onDismiss = { showImageSource = false },
                onOpenCamera = { launchSystemCapture() },
                onOpenGallery = {
                    showImageSource = false
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
            )
        }

        if (showMoreAppsSheet) {
            MoreAppsBottomSheet(
                onDismiss = { showMoreAppsSheet = false },
                onAppSelected = { url ->
                    try {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) })
                    } catch (e: Exception) {}
                    showMoreAppsSheet = false
                }
            )
        }

        if (showDonateSheet) {
            DonateBottomSheet(
                onDismiss = { showDonateSheet = false },
                onDonateOptionSelected = { url ->
                    try {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) })
                    } catch (e: Exception) {}
                    showDonateSheet = false
                }
            )
        }

        if (showOcrLangDialog) {
            OcrLanguageDialog(
                // Selection is applied when the picker closes, not per checkbox:
                // re-running OCR on every toggle would clear the word overlay
                // behind the dialog on each tap.
                onDismiss = {
                    showOcrLangDialog = false
                    val applied = OcrLanguagePreferences.getChecked(context)
                    if (applied != ocrCheckedLanguages) {
                        ocrCheckedLanguages = applied
                        // Stale detection boxes from the previous recognition must not
                        // be reused by a later translate of this same capture.
                        InstantOcrStore.invalidateScansForLanguageChange()
                        ocrScanGeneration++
                        // The entity chips were extracted from the previous
                        // recognition; drop them and let the re-scan refill them.
                        detectedEntities = emptyList()
                        entityScanGeneration++
                    }
                },
                onCheckedChange = { codes ->
                    OcrLanguagePreferences.setChecked(context, codes)
                }
            )
        }

        if (showSettingsScreen) {
            SettingsScreen(
                uiPreferences = uiPreferences,
                onDismissRequest = { showSettingsScreen = false }
            )
        }
    }
}
}
}

/**
 * Checklist of the app's bundled OCR languages. `Auto-detect (all languages)`
 * is checked exactly when the whitelist is empty — picking languages unchecks
 * it, picking it clears everything, and every state persists via
 * [OcrLanguagePreferences].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OcrLanguageDialog(
    onDismiss: () -> Unit,
    onCheckedChange: (Set<String>) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val checked = remember { mutableStateListOf(*OcrLanguagePreferences.getChecked(context).toTypedArray()) }
    var query by remember { mutableStateOf("") }
    val isAuto = checked.isEmpty()

    // Bundled/installed OCR languages only: a checked language whose recognizer
    // pack is missing on this device would be unusable, so it never appears.
    val languages = remember {
        runCatching {
            (context.applicationContext as? TranslatorApplication)
                ?.languageCatalog
                ?.languageRows
                .orEmpty()
                .filter { it.availability.ocrFiles }
                .map { it.language }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.localizedName() })
        }.getOrDefault(emptyList())
    }
    val filtered = remember(languages, query) {
        if (query.isBlank()) {
            languages
        } else {
            languages.filter {
                it.localizedName().contains(query, ignoreCase = true) ||
                    it.code.contains(query, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        // Escape the ~280dp platform default so the picker can use real width.
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
            if (dialogWindow != null) {
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                dialogWindow.attributes = dialogWindow.attributes.apply { dimAmount = 0.32f }
            }
        }
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 32.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = com.akslabs.circletosearch.R.drawable.ocr),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.ocr_lang_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.ocr_lang_hint),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.ocr_lang_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = null)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                )

                // Auto-detect: checked exactly when no language is checked.
                val selectAuto: () -> Unit = {
                    checked.clear()
                    onCheckedChange(emptySet())
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = selectAuto)
                        .padding(vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ocr_lang_auto),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.ocr_lang_auto_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Checkbox(
                        checked = isAuto,
                        onCheckedChange = { selectAuto() },
                    )
                }

                Text(
                    text = stringResource(R.string.ocr_lang_section),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )

                // Checked languages sort to the top of the list.
                val displayed = filtered.sortedWith(
                    compareBy { if (checked.contains(it.code)) 0 else 1 },
                )
                if (filtered.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.size(12.dp))
                        Text(
                            text = stringResource(R.string.ocr_lang_no_results, query),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = minOf(displayed.size * 48 + 8, 200).dp),
                    ) {
                        items(displayed, key = { it.code }) { language ->
                            val isChecked = language.code in checked
                            val toggle: () -> Unit = {
                                if (isChecked) checked.remove(language.code)
                                else checked.add(language.code)
                                onCheckedChange(checked.toSet())
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = toggle)
                                    .padding(vertical = 6.dp)
                                    .animateItem(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = language.localizedName(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = language.code.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { toggle() },
                                )
                            }
                        }
                    }
                }

                // Footer: Reset (only when restricted) + standard Done button.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    if (isAuto) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        TextButton(onClick = selectAuto) {
                            Text(stringResource(R.string.ocr_lang_reset))
                        }
                    }
                    Button(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.ocr_lang_done),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

// --- Phase 44: Smart Entity Extractor Models ---
sealed class SmartEntity(val text: String, val bounds: android.graphics.RectF, val typeName: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val sourceColor: Color) {
    class Url(text: String, bounds: android.graphics.RectF, typeName: String) : SmartEntity(text, bounds, typeName, Icons.Default.Link, Color(0xFF1A73E8))
    class Email(text: String, bounds: android.graphics.RectF, typeName: String) : SmartEntity(text, bounds, typeName, Icons.Default.Email, Color(0xFF1A73E8))
    class Phone(text: String, bounds: android.graphics.RectF, typeName: String) : SmartEntity(text, bounds, typeName, Icons.Default.Phone, Color(0xFF43A047))
    class Upi(text: String, bounds: android.graphics.RectF, typeName: String) : SmartEntity(text, bounds, typeName, Icons.Default.Person, Color(0xFF8E24AA))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@androidx.compose.ui.tooling.preview.Preview
@androidx.compose.runtime.Composable
fun ContainedLoadingIndicatorSample() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.ContainedLoadingIndicator()
    }
}
