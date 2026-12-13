package com.akslabs.circletosearch

import android.content.Context
import com.akslabs.circletosearch.utils.InstantOcrStore
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import dev.davidv.translator.Language
import dev.davidv.translator.LanguageMetadataManager
import dev.davidv.translator.LanguageStateManager
import dev.davidv.translator.OverlayTextTranslationHelper
import dev.davidv.translator.ReadingOrder
import dev.davidv.translator.TranslatorApplication
import dev.davidv.translator.accessibilityOverlay.OverlayUI
import dev.davidv.translator.accessibilityOverlay.TranslatorOverlayHost
import dev.davidv.translator.ui.components.DetectedRegions
import dev.davidv.translator.ui.components.ImageWordSelection as WordSelection
import dev.davidv.translator.ui.components.SelectionSurfaceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity-hosted translate overlay for the assistant-only path (no accessibility
 * permission). Reuses the exact same OverlayUI chrome (toolbar, scan, selection surface)
 * the accessibility path uses, hosted in our own activity's window with a normal
 * application-overlay window type. The OCR + translation itself is just the
 * translationCoordinator running on the bitmap — it needs no accessibility permission;
 * only the TYPE_ACCESSIBILITY_OVERLAY window type did, which is what this replaces.
 */
class AssistantTranslateOverlayBridge(
  private val activity: android.app.Activity,
) : TranslatorOverlayHost {
  override val hostContext: Context
    get() = activity

  private val app = activity.application as TranslatorApplication
  private val windowManager =
    activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val settingsManager = app.settingsManager
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val mainHandler = Handler(Looper.getMainLooper())
  private lateinit var container: android.widget.FrameLayout

  private var active = false
  private var selectMode = false
  private var returnToCaller: (() -> Unit)? = null
  private var providedScreenshot: Bitmap? = null
  private var forcedSourceLanguage: Language? = null
  private var forcedTargetLanguage: Language? = null
  private var isAutoSource: Boolean = true
  private var capturedChrome: Runnable? = null
  private var capturedScanning = false
  private var capturedRegion: Rect? = null
  private var overlaySession = 0
  /** Whether the translated result consumes taps (word selection / copy).
   *  False for live-screen mode (long-press translate, Screen button): the
   *  hosting activity window is made FLAG_NOT_TOUCHABLE so taps reach the app
   *  underneath instead of being swallowed by the full-screen container. */
  private var resultTapToCopy = true
  /** 1×1 outside-touch watcher used in live-screen mode (see ensureOutsideWatcher). */
  private var outsideWatcher: android.widget.PopupWindow? = null

  private data class TranslatedScreen(
    val original: Bitmap,
    val translated: Bitmap,
    val words: WordSelection,
    val region: Rect,
  )

  private var lastResult: TranslatedScreen? = null
  private val surfaceState = SelectionSurfaceState()
  private var ocrReadingOrder: ReadingOrder? = null
  /** Flip-button state outside select mode: showing the original capture instead
   *  of the translated overlay. Reset whenever a new result is drawn. */
  private var showingOriginal = false

  private val translationCoordinator
    get() = runCatching { app.translationCoordinator }.getOrNull()

  override lateinit var langStateManager: LanguageStateManager
    private set
  private lateinit var overlayTextTranslationHelper: OverlayTextTranslationHelper
  private lateinit var ui: OverlayUI

  fun start() {
    langStateManager = LanguageStateManager(serviceScope, app.filePathManager, null)
    overlayTextTranslationHelper =
      OverlayTextTranslationHelper(
        langStateManager,
        LanguageMetadataManager(activity, app.languagesFlow),
      )
    // The chrome lives in a full-screen FrameLayout inside our overlay activity (already a
    // window on top of everything), not in separate overlay windows — our activity has no
    // SYSTEM_ALERT_WINDOW / a11y permission to add TYPE_APPLICATION_OVERLAY windows.
    container = android.widget.FrameLayout(activity)
    activity.addContentView(
      container,
      android.view.ViewGroup.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
      ),
    )
    ui = OverlayUI(this, activity, windowManager, settingsManager, container = container)
    langStateManager.refreshLanguageAvailability()
  }

  /**
   * Starts OCR + translation of the already-captured screenshot immediately. The
   * chrome (toolbar + scan) draws after [uiDelayMs], once the caller's UI has been
   * hidden. [onClosed] is invoked when the overlay is dismissed.
   */
  fun startCapturedTranslation(
    screenshot: Bitmap,
    uiDelayMs: Long = 0L,
    onClosed: (() -> Unit)? = null,
    tapToCopy: Boolean = true,
  ) {
    this.returnToCaller = onClosed
    this.resultTapToCopy = tapToCopy
    applyResultTouchMode(tapToCopy)
    providedScreenshot = screenshot

    if (active) {
      if (selectMode) exitSelectMode()
      beginProvidedTranslation(screenshot)
      showScanIfScanning()
      return
    }

    active = true
    // The catalog loads asynchronously inside LanguageStateManager.init, and both
    // OverlayUI.showToolbar and translateRegionBitmap early-return when languageByCode
    // is still null. Wait for it before starting OCR/translation and showing chrome.
    serviceScope.launch {
      langStateManager.catalog.first { it != null }
      if (!active) return@launch
      langStateManager.refreshLanguageAvailability()
      beginProvidedTranslation(screenshot)

      if (uiDelayMs <= 0L) {
        showCapturedChrome()
      } else {
        val show = Runnable {
          capturedChrome = null
          if (providedScreenshot != null) showCapturedChrome()
        }
        capturedChrome = show
        mainHandler.postDelayed(show, uiDelayMs)
      }
    }
  }

  private fun showCapturedChrome() {
    showTranslatorChrome()
    showScanIfScanning()
  }

  private fun showScanIfScanning() {
    if (capturedScanning) capturedRegion?.let { ui.showScanOverlay(surfaceState, it) }
  }

  private fun cancelCapturedChrome() {
    capturedChrome?.let { mainHandler.removeCallbacks(it) }
    capturedChrome = null
  }

  /**
   * Pass-through for live-screen mode: the container is a full-screen window,
   * so taps reach the app underneath only if the hosting activity window is
   * FLAG_NOT_TOUCHABLE (chrome in it stops receiving taps; key events still do —
   * Back goes to the focused window, so the overlay can still be dismissed).
   * Tap-to-copy sessions restore touchability.
   */
  private fun applyResultTouchMode(tapToCopy: Boolean) {
    val w = activity.window ?: return
    if (tapToCopy) {
      w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
      dismissOutsideWatcher()
    } else {
      w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
      ensureOutsideWatcher()
    }
  }

  /**
   * Live-screen mode: the window is FLAG_NOT_TOUCHABLE so taps reach the app
   * underneath — which also means no view in it ever sees a touch, so the
   * drawn translations would sit on screen forever. A 1×1 outside-touchable
   * popup (a sub-window, unaffected by the activity window's FLAG_NOT_TOUCHABLE)
   * watches for any touch elsewhere and clears the overlays the same way the
   * accessibility path does on click/scroll; the touch itself still lands on
   * the app below.
   */
  private fun ensureOutsideWatcher() {
    if (outsideWatcher != null) return
    val anchor = activity.window?.decorView ?: return
    val popup = android.widget.PopupWindow(android.view.View(activity), 1, 1, false)
    popup.isOutsideTouchable = true
    popup.isFocusable = false
    popup.contentView.setOnTouchListener { _, event ->
      if (event.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) {
        ui.removeTranslationOverlays()
      }
      true
    }
    popup.setOnDismissListener { outsideWatcher = null }
    anchor.post {
      if (outsideWatcher != null || !active || resultTapToCopy) {
        runCatching { popup.dismiss() }
        return@post
      }
      runCatching {
        popup.showAtLocation(anchor, android.view.Gravity.TOP, 0, 0)
        outsideWatcher = popup
      }
    }
  }

  private fun dismissOutsideWatcher() {
    outsideWatcher?.let { w ->
      outsideWatcher = null
      runCatching { w.dismiss() }
    }
  }

  private fun showTranslatorChrome() {
    ui.showToolbar(
      forcedSourceLanguage,
      forcedTargetLanguage,
      currentReadingOrderFor(forcedSourceLanguage),
      isAutoSource,
      // Parity with the accessibility path: live-screen modes expose select-text
      // (taps pass through the result there), frozen modes get flip instead.
      showSelectButton = !resultTapToCopy,
    )
  }

  override fun activate() {
    if (active) return
    active = true
    serviceScope.launch {
      langStateManager.catalog.first { it != null }
      if (!active) return@launch
      langStateManager.refreshLanguageAvailability()
      ui.removeTranslationOverlays()
      showTranslatorChrome()
      if (active) handleFullScreenOcr()
    }
  }

  override fun deactivate() {
    cancelCapturedChrome()
    overlaySession++
    active = false
    selectMode = false
    resultTapToCopy = true
    applyResultTouchMode(true)
    showingOriginal = false
    ui.removeSelectSurface()
    surfaceState.clear()
    lastResult = null
    ui.removeToolbar()
    ui.removeTranslationOverlays()
    ui.dismissMenu()
    providedScreenshot = null
    returnToCaller?.let { cb ->
      returnToCaller = null
      cb()
    }
  }

  override fun toggleSelectMode() {
    if (selectMode) {
      exitSelectMode()
      return
    }
    selectMode = true
    ui.setSelectModeUi(true)
    val res = lastResult
    if (res != null) {
      ui.removeTranslationOverlays()
      surfaceState.showResult(res.translated, res.original, res.words)
      ui.showSelectSurface(surfaceState, res.region) { onSelectSurfaceDismissed() }
    } else {
      handleFullScreenOcr()
    }
  }

  private fun exitSelectMode() {
    selectMode = false
    showingOriginal = false
    ui.setFlipActive(false)
    lastResult?.let { ui.showBitmapOverlay(it.translated, it.region, tapToCopy = resultTapToCopy) }
    ui.removeSelectSurface()
    surfaceState.clear()
    ui.setSelectModeUi(false)
  }

  private fun onSelectSurfaceDismissed() {
    if (selectMode) exitSelectMode()
  }

  override fun toggleFlipOriginal() {
    if (selectMode) {
      ui.setFlipActive(surfaceState.toggleShowOriginal())
      return
    }
    // No select button in this mode: flip swaps the static result overlay
    // between the original and translated bitmaps.
    val res = lastResult ?: return
    showingOriginal = !showingOriginal
    ui.setFlipActive(showingOriginal)
    ui.removeTranslationOverlays()
    ui.showBitmapOverlay(
      if (showingOriginal) res.original else res.translated,
      res.region,
      tapToCopy = resultTapToCopy,
    )
  }

  override fun swapLanguages() {
    val oldSource = forcedSourceLanguage ?: return
    val oldTarget = forcedTargetLanguage ?: langStateManager.languageByCode(settingsManager.settings.value.defaultTargetLanguageCode) ?: return
    if (!langStateManager.canSwapLanguages(oldSource, oldTarget)) return
    isAutoSource = false
    forcedSourceLanguage = oldTarget
    forcedTargetLanguage = oldSource
    syncReadingOrderForSource()
    ui.updateToolbarState(forcedSourceLanguage, forcedTargetLanguage, currentReadingOrderFor(forcedSourceLanguage), isAutoSource)
    if (active) handleFullScreenOcr()
  }

  override fun showLanguagePicker(isSource: Boolean) {
    serviceScope.launch {
      langStateManager.refreshLanguageAvailability()
      overlayTextTranslationHelper.awaitPickerRows()
      ui.showLanguagePicker(
        isSource,
        rowsProvider = { overlayTextTranslationHelper.pickerRows() },
        onPick = { lang ->
          if (isSource) {
            if (lang == null) {
              isAutoSource = true
            } else {
              isAutoSource = false
              forcedSourceLanguage = lang
            }
            syncReadingOrderForSource()
          } else {
            forcedTargetLanguage = lang
          }
          ui.updateToolbarState(forcedSourceLanguage, forcedTargetLanguage, currentReadingOrderFor(forcedSourceLanguage), isAutoSource)
          if (active) handleFullScreenOcr()
        },
        onToggleFavorite = { language, favorite ->
          overlayTextTranslationHelper.setFavorite(language, favorite)
        },
        onDelete = { language ->
          langStateManager.deleteLanguage(language)
        },
      )
    }
  }

  override fun toggleJapaneseOcrMode() {
    if (forcedSourceLanguage?.code != "ja") return
    ocrReadingOrder =
      when (ocrReadingOrder) {
        null -> ReadingOrder.TOP_TO_BOTTOM_RIGHT_TO_LEFT
        ReadingOrder.TOP_TO_BOTTOM_RIGHT_TO_LEFT -> ReadingOrder.LEFT_TO_RIGHT
        ReadingOrder.LEFT_TO_RIGHT -> null
      }
    ui.updateToolbarState(forcedSourceLanguage, forcedTargetLanguage, ocrReadingOrder, isAutoSource)
    if (active) handleFullScreenOcr()
  }

  override fun showDotsMenu() {
    ui.showDotsMenu()
  }

  override fun disableService() {
    deactivate()
  }

  override fun handleFullScreenOcr() {
    val res = lastResult
    if (selectMode && ui.hasSelectSurface() && res != null) {
      surfaceState.showProcessing(res.original)
      serviceScope.launch { translateRegionBitmap(res.original, res.region) }
      return
    }
    ui.removeTranslationOverlays()

    val sourceLang = ocrSourceLanguage()
    if (!isAutoSource && sourceLang == null) {
      ui.showOverlayMessage("Set source language first")
      return
    }

    ui.dismissMenu()

    // No a11y permission means no on-demand screen capture: the assist pipeline
    // only ever hands us the screenshot captured at invocation time, so refresh
    // re-translates that capture (language/reading-order changes) — the same
    // stored-capture behavior the accessibility path uses in select mode.
    val provided = providedScreenshot
    if (provided != null) {
      startRegionTranslation(provided, fullCaptureRegion())
    }
  }

  /** Crops [screenshot] to [region], shows the scan overlay and translates it. */
  private fun startRegionTranslation(screenshot: Bitmap, region: Rect) {
    val cropped = cropToRegion(screenshot, region) ?: return
    surfaceState.regions.value = null
    ui.showScanOverlay(surfaceState, region)
    serviceScope.launch { translateRegionBitmap(cropped, region) }
  }

  private fun fullCaptureRegion(): Rect =
    dev.davidv.translator.overlayChrome.OverlayInsets.contentBoundsCompat(
      windowManager,
      activity.resources,
    )

  private fun beginProvidedTranslation(screenshot: Bitmap) {
    ui.removeTranslationOverlays()

    val sourceLang = ocrSourceLanguage()
    if (!isAutoSource && sourceLang == null) {
      ui.showOverlayMessage("Set source language first")
      return
    }

    val region = fullCaptureRegion()
    ui.dismissMenu()

    val cropped = cropToRegion(screenshot, region) ?: return
    surfaceState.regions.value = null
    capturedRegion = region
    capturedScanning = true
    serviceScope.launch {
      // While the capture-time scan is still running, show its detected text regions
      // with the scan animation, so the screen doesn't look frozen while waiting.
      val regionsJob =
        launch {
          InstantOcrStore
            .awaitRegionsForCrop(screenshot, region.left, region.top, cropped.width, cropped.height)
            ?.let { if (surfaceState.regions.value == null) surfaceState.regions.value = it }
        }
      try {
        // Reuse detection from the capture-time instant scan when [screenshot]
        // is that scan's bitmap: the store shifts the boxes into this region's
        // crop coordinates. A different bitmap (select-mode sub-crop, a fresh
        // re-capture) has no matching scan and detects fresh, as before.
        // If that scan is still running, wait for it rather than starting a
        // second full OCR in parallel (that doubled peak memory).
        translateRegionBitmap(
          cropped,
          region,
          precomputedDetection = InstantOcrStore.awaitDetectionForCrop(
            screenshot,
            region.left,
            region.top,
            region.width(),
            region.height(),
          ),
          // Waited for above, so this is ready: the scan's full OCR result,
          // rendered directly instead of OCR-ing the same screen again.
          cachedScan = InstantOcrStore.awaitCachedOcr(screenshot),
        )
      } finally {
        regionsJob.cancel()
        capturedScanning = false
      }
    }
  }

  /** With "Auto" source, shows which language the text was detected as (e.g.
   *  "✨ Turkish"); otherwise, or when nothing was detected, the normal label. */
  private fun showDetectedSource(code: String?) {
    val name =
      code
        ?.takeIf { isAutoSource && forcedSourceLanguage == null }
        ?.let { c ->
          (langStateManager.languageByCode(c) ?: langStateManager.languageByCode(c.substringBefore('-')))
            ?.shortDisplayName
            ?: java.util.Locale.forLanguageTag(c).getDisplayLanguage(java.util.Locale.ENGLISH)
              .takeIf { it.isNotBlank() && it != c }
              ?.replaceFirstChar { it.uppercase() }
        }
    if (name != null) {
      ui.showDetectedSource(name)
    } else {
      ui.updateToolbarState(forcedSourceLanguage, forcedTargetLanguage, currentReadingOrderFor(forcedSourceLanguage), isAutoSource)
    }
  }

  private fun cropToRegion(full: Bitmap, region: Rect): Bitmap? {
    val cropLeft = region.left.coerceIn(0, full.width - 1)
    val cropTop = region.top.coerceIn(0, full.height - 1)
    val cropWidth = region.width().coerceAtMost(full.width - cropLeft)
    val cropHeight = region.height().coerceAtMost(full.height - cropTop)
    if (cropWidth <= 0 || cropHeight <= 0) return null
    return Bitmap.createBitmap(full, cropLeft, cropTop, cropWidth, cropHeight)
  }

  private suspend fun translateRegionBitmap(
    bitmap: Bitmap,
    region: Rect,
    precomputedDetection: List<uniffi.translator_core.DetectedTextBox>? = null,
    cachedScan: com.akslabs.circletosearch.utils.CachedOcr? = null,
  ) {
    val session = overlaySession
    val coordinator = translationCoordinator ?: return
    val sourceLang = ocrSourceLanguage()
    val targetLang = forcedTargetLanguage ?: langStateManager.languageByCode(settingsManager.settings.value.defaultTargetLanguageCode) ?: return
    val ocrSourceLang = sourceLang ?: targetLang

    var ocrUnavailable = false
    // The scan's plan is reusable only if it was built the way this translate would
    // build it: automatic source, default reading order, same target language.
    val scanResult =
      cachedScan
        ?.takeIf {
          it.autoSource && isAutoSource && currentReadingOrderFor(sourceLang) == null &&
            it.targetCode == targetLang.code
        }?.let { scan ->
          coordinator.translateFromScan(
            scan.ocrImage,
            scan.plan,
            targetLang,
            region.left.coerceAtLeast(0),
            region.top.coerceAtLeast(0),
            bitmap.width,
            bitmap.height,
          )
        }
    val result =
      scanResult ?: withContext(Dispatchers.IO) {
        coordinator.translateImageWithOverlay(
          ocrSourceLang,
          targetLang,
          bitmap,
          onMessage = {},
          readingOrder = currentReadingOrderFor(sourceLang),
          isAutoSource = isAutoSource,
          onOcrUnavailable = { ocrUnavailable = true },
          onDetectedRegions = { boxes, w, h ->
            surfaceState.regions.value = DetectedRegions(w, h, boxes)
          },
          precomputedDetection = precomputedDetection,
        )
      }

    if (session != overlaySession || !active) return

    ui.removeTranslationOverlays()
    if (result == null) {
      if (selectMode) surfaceState.processing.value = false
      if (ocrUnavailable) {
        ui.showOverlayMessage(activity.getString(dev.davidv.translator.R.string.ocr_models_missing))
      }
      return
    }

    val words =
      WordSelection(
        imageWidth = result.metadata.width.toInt(),
        imageHeight = result.metadata.height.toInt(),
        sourceWords = result.metadata.sourceWords,
        translatedWords = result.translatedWords,
      )
    lastResult = TranslatedScreen(original = bitmap, translated = result.correctedBitmap, words = words, region = region)
    showDetectedSource(result.detectedSourceCode)
    showingOriginal = false
    ui.setFlipActive(false)
    if (selectMode) {
      surfaceState.showResult(result.correctedBitmap, bitmap, words)
      if (!ui.hasSelectSurface()) {
        ui.showSelectSurface(surfaceState, region) { onSelectSurfaceDismissed() }
      }
    } else {
      ui.showBitmapOverlay(result.correctedBitmap, region, tapToCopy = resultTapToCopy)
    }
  }

  private fun ocrSourceLanguage(): Language? =
    forcedSourceLanguage ?: settingsManager.settings.value.defaultSourceLanguageCode?.let {
      langStateManager.languageByCode(it)
    }

  private fun currentReadingOrderFor(language: Language?): ReadingOrder? =
    if (language?.code == "ja") ocrReadingOrder else null

  private fun syncReadingOrderForSource() {
    if (forcedSourceLanguage?.code != "ja") ocrReadingOrder = null
  }

  fun destroy() {
    deactivate()
    ui.dismissMenu()
    ui.cleanup()
    serviceScope.cancel()
    (container.parent as? android.view.ViewGroup)?.removeView(container)
  }
}
