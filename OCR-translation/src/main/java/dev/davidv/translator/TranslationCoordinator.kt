/*
 * Copyright (C) 2024 David V
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.davidv.translator

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.translator_core.OcrSourceSelection
import uniffi.translator_core.PreparedImageOverlay
import java.nio.ByteBuffer
import kotlin.system.measureTimeMillis

class TranslationCoordinator(
  private val translationService: TranslationService,
  private val speechService: SpeechService,
  private val languageDetector: LanguageDetector,
  private val imageProcessor: ImageProcessor,
  private val settingsManager: SettingsManager,
) {
  private val _isTranslating = MutableStateFlow(false)
  val isTranslating: StateFlow<Boolean> = _isTranslating.asStateFlow()

  private val _isOcrInProgress = MutableStateFlow(false)
  val isOcrInProgress: StateFlow<Boolean> = _isOcrInProgress.asStateFlow()

  var lastTranslatedInput: String = ""

  suspend fun preloadModel(
    from: Language,
    to: Language,
  ) {
    if (_isTranslating.value) {
      return
    }
    translationService.preloadModel(from, to)
  }

  suspend fun translateText(
    from: Language,
    to: Language,
    text: String,
  ): TranslationResult {
    if (text.isBlank()) return TranslationResult.Success(TranslatedText("", ""))

    _isTranslating.value = true
    val result: TranslationResult
    try {
      val elapsed =
        measureTimeMillis {
          result = translationService.translate(from, to, text)
        }
      Log.d("TranslationCoordinator", "Translating ${text.length} chars from ${from.displayName} to ${to.displayName} took ${elapsed}ms")
    } finally {
      lastTranslatedInput = text
      _isTranslating.value = false
    }
    return result
  }

  suspend fun steer(
    from: Language,
    to: Language,
    source: String,
    forcedPrefix: String,
  ): TranslationResult {
    _isTranslating.value = true
    return try {
      translationService.steer(from, to, source, forcedPrefix)
    } finally {
      _isTranslating.value = false
    }
  }

  /** Abort the in-flight document translation (fast, mid-batch). */
  fun cancelOngoingWork() = translationService.cancelOngoingWork()

  suspend fun translateDocumentPath(
    inputPath: String,
    outputPath: String,
    from: Language,
    to: Language,
    translatePdfImages: Boolean,
    txtLayout: TxtLayoutChoice,
    onProgress: (DocumentTranslationProgress) -> Unit = {},
    isCancelled: () -> Boolean = { false },
  ): Result<String> {
    _isTranslating.value = true
    try {
      val result =
        translationService.translateDocumentPath(
          inputPath = inputPath,
          outputPath = outputPath,
          from = from,
          to = to,
          translatePdfImages = translatePdfImages,
          txtLayout = txtLayout,
          onProgress = onProgress,
          isCancelled = isCancelled,
        )
      result.onSuccess { path ->
        Log.d("TranslationCoordinator", "Translated document to $path")
      }
      return result
    } finally {
      lastTranslatedInput = inputPath
      _isTranslating.value = false
    }
  }

  suspend fun detectLanguageRobust(
    text: String,
    hint: Language?,
    availableLanguages: List<Language>,
  ): Language? = languageDetector.detectLanguageRobust(text, hint, availableLanguages)

  suspend fun correctBitmap(
    uri: Uri,
    deleteAfterLoad: Boolean = false,
  ): Bitmap =
    withContext(Dispatchers.IO) {
      try {
        val originalBitmap = imageProcessor.loadBitmapFromUri(uri)
        val correctedBitmap = imageProcessor.correctImageOrientation(uri, originalBitmap)

        if (correctedBitmap !== originalBitmap && !originalBitmap.isRecycled) {
          originalBitmap.recycle()
        }

        correctedBitmap
      } finally {
        if (deleteAfterLoad) {
          imageProcessor.deleteTemporaryImageUri(uri)
        }
      }
    }

  suspend fun translateImageWithOverlay(
    from: Language,
    to: Language,
    finalBitmap: Bitmap,
    onMessage: (TranslatorMessage.ImageTextDetected) -> Unit,
    readingOrder: ReadingOrder? = null,
    isAutoSource: Boolean = false,
    onMissingDetectedLanguage: (Language) -> Unit = {},
    onOcrUnavailable: () -> Unit = {},
    onDetectedRegions: (List<uniffi.translator_core.OrientedRect>, Int, Int) -> Unit = { _, _, _ -> },
    /** Boxes already detected for THIS bitmap (e.g. reused from the Circle to
     *  Search capture-time scan, remapped into its coordinates) — skips the
     *  detector run. Null re-detects, as before. */
    precomputedDetection: List<uniffi.translator_core.DetectedTextBox>? = null,
  ): ProcessedImageResult? =
    withContext(Dispatchers.IO) {
      ocrMutex.withLock {
        _isTranslating.value = true
        val totalStart = System.currentTimeMillis()
        try {
          _isOcrInProgress.value = true
          val catalog = imageProcessor.loadCatalog() ?: return@withContext null
          val minConfidence = settingsManager.settings.value.minConfidence
          val backgroundMode = settingsManager.settings.value.backgroundMode
          val maxImageSize = settingsManager.settings.value.maxImageSize
          val sourceSelection =
            if (isAutoSource) {
              OcrSourceSelection.Auto
            } else {
              OcrSourceSelection.Specific(uniffi.translator_core.LanguageCode(from.code))
            }
          // Own the source pixels rust-side (one in-process copy via lockPixels, no byte[]/marshal),
          // then run detect → ocr → renderInto as separate cheap calls; the multi-MB image never
          // crosses the FFI boundary. `renderInto` composes the final overlay straight into the
          // display bitmap's locked pixels.
          val translateStart = System.currentTimeMillis()
          val srcAddr = NativeBitmap.lockPixels(finalBitmap)
          if (srcAddr == 0L) {
            Log.e("TranslationCoordinator", "lockPixels(source) failed")
            return@withContext null
          }
          val ocrImage =
            uniffi.bindings.OcrImage.fromPixels(
              srcAddr.toULong(),
              finalBitmap.width.toUInt(),
              finalBitmap.height.toUInt(),
            )
          NativeBitmap.unlockPixels(finalBitmap)

          val detection =
            precomputedDetection
              ?: try {
                catalog.ocrImageDetect(ocrImage, maxImageSize, sourceSelection)
              } catch (e: uniffi.bindings.CatalogException) {
                Log.d("OCR", "detect failed: ${e.message}")
                null
              }
          detection?.let { boxes ->
            onDetectedRegions(boxes.map { it.orientedBox }, finalBitmap.width, finalBitmap.height)
          }

          var plan =
            try {
              catalog.ocrImagePlan(
                ocrImage,
                maxImageSize,
                sourceSelection,
                to,
                minConfidence,
                readingOrder,
                backgroundMode,
                detection,
              )
            } catch (e: uniffi.bindings.CatalogException.MissingAsset) {
              Log.d("OCR", "ocr failed: ${e.message}")
              val missingDetected =
                if (isAutoSource) {
                  detectedLanguageCodeFromMissingAsset(e.message)?.let(catalog::languageByCode)
                } else {
                  null
                }
              if (missingDetected != null) {
                onMissingDetectedLanguage(missingDetected)
              } else {
                // Not a translation-pair gap: the OCR model chain itself is
                // broken/missing (e.g. detector pack) — actionable via repair.
                onOcrUnavailable()
              }
              ocrImage.close()
              return@withContext null
            } catch (e: uniffi.bindings.CatalogException) {
              Log.d("OCR", "ocr failed: ${e.message}")
              ocrImage.close()
              return@withContext null
            }
          _isOcrInProgress.value = false
          Log.i(
            "TranslationCoordinator",
            "detect+ocr (lockpixels, no marshal): ${System.currentTimeMillis() - translateStart}ms",
          )
          Log.d("OCR", "complete, blocks=${plan.blocks.size}")

          var detectedSourceCode: String? = null
          if (settingsManager.settings.value.onlineTranslationFallback) {
            val online = translateUncoveredBlocksOnline(ocrImage, plan, to)
            plan = online.first
            detectedSourceCode = online.second
          }

          val extractedText = plan.extractedText
          onMessage(TranslatorMessage.ImageTextDetected(extractedText))

          val output =
            Bitmap.createBitmap(finalBitmap.width, finalBitmap.height, Bitmap.Config.ARGB_8888)
          val dstAddr = NativeBitmap.lockPixels(output)
          if (dstAddr == 0L) {
            Log.e("TranslationCoordinator", "lockPixels(output) failed")
            ocrImage.close()
            return@withContext null
          }
          var translatedWords: List<uniffi.translator_core.PositionedWord> = emptyList()
          val renderMs =
            measureTimeMillis {
              translatedWords =
                try {
                  catalog.ocrImageRenderInto(ocrImage, plan, to, MIN_OVERLAY_FONT_SIZE_PX, dstAddr)
                } finally {
                  NativeBitmap.unlockPixels(output)
                }
            }
          Log.i("TranslationCoordinator", "renderInto took ${renderMs}ms")
          Log.i("TranslationCoordinator", "OCR+translate+.. total: ${System.currentTimeMillis() - totalStart}ms")

          ProcessedImageResult(
            correctedBitmap = output,
            extractedText = extractedText,
            translatedText = plan.translatedText,
            metadata = plan,
            translatedWords = translatedWords,
            ocrImage = ocrImage,
            detectedSourceCode = detectedSourceCode,
          )
        } catch (e: Exception) {
          Log.e("TranslationCoordinator", "Exception ${e.stackTrace}")
          null
        } finally {
          _isOcrInProgress.value = false
          _isTranslating.value = false
        }
      }
    }

  /**
   * OCR a bitmap and return the recognized source words without rendering a translation
   * overlay — for surfaces that show the original image with tappable text (e.g. Circle to
   * Search's screenshot). The plan still takes a target language ([to]) because recognition
   * runs through the translation pipeline; the translation result is discarded.
   *
   * [onDetectedRegions] fires as soon as boxes are detected, before recognition finishes
   * (for scan animations). Returns null when OCR failed; [onOcrUnavailable] flags a missing
   * OCR model chain so the caller can prompt for a repair/download.
   *
   * When [sourceSelection] is Auto and language detection declines (short/ambiguous text, or
   * no installed pair to [to]), the plan retries with [to] as an explicit source so word
   * extraction still succeeds without asking the caller to pick a language. If that retry
   * also fails, [onAutoSourceFailed] fires so the caller can report the detection problem
   * rather than a generic no-text failure.
   */
  suspend fun ocrWordsOnly(
    bitmap: Bitmap,
    to: Language,
    sourceSelection: OcrSourceSelection = OcrSourceSelection.Auto,
    readingOrder: ReadingOrder? = null,
    onDetectedRegions: (List<uniffi.translator_core.OrientedRect>, Int, Int) -> Unit = { _, _, _ -> },
    onOcrUnavailable: () -> Unit = {},
    onAutoSourceFailed: () -> Unit = {},
    keepOcr: Boolean = false,
  ): OcrWordsResult? =
    withContext(Dispatchers.IO) {
      ocrMutex.withLock {
        _isOcrInProgress.value = true
        try {
          val catalog = imageProcessor.loadCatalog() ?: return@withContext null
          val minConfidence = settingsManager.settings.value.minConfidence
          val backgroundMode = settingsManager.settings.value.backgroundMode
          val maxImageSize = settingsManager.settings.value.maxImageSize
          val ocrStart = System.currentTimeMillis()
          val srcAddr = NativeBitmap.lockPixels(bitmap)
          if (srcAddr == 0L) {
            Log.e("TranslationCoordinator", "lockPixels(source) failed")
            return@withContext null
          }
          val ocrImage =
            uniffi.bindings.OcrImage.fromPixels(
              srcAddr.toULong(),
              bitmap.width.toUInt(),
              bitmap.height.toUInt(),
            )
          NativeBitmap.unlockPixels(bitmap)

          val detection =
            try {
              catalog.ocrImageDetect(ocrImage, maxImageSize, sourceSelection)
            } catch (e: uniffi.bindings.CatalogException) {
              Log.d("OCR", "detect failed: ${e.message}")
              null
            }
          detection?.let { boxes ->
            onDetectedRegions(boxes.map { it.orientedBox }, bitmap.width, bitmap.height)
          }

          val planCall = { sel: OcrSourceSelection, target: Language ->
            catalog.ocrImagePlan(
              ocrImage,
              maxImageSize,
              sel,
              target,
              minConfidence,
              readingOrder,
              backgroundMode,
              detection,
            )
          }
          val plan =
            try {
              planCall(sourceSelection, to)
            } catch (e: uniffi.bindings.CatalogException) {
              // Auto's CLD pass declines on short/ambiguous text or an uninstalled
              // detected->target pair, both reported as the same error. Callers that only
              // need the recognized words (Circle to Search) have no language picker to
              // resolve it with, so retry once with the target as an explicit source: the
              // returned words are source words either way, and source == target makes the
              // translation stage an identity pass that can't fail on a missing pair.
              val detectedSourceFailed =
                sourceSelection is OcrSourceSelection.Auto &&
                  e.message.orEmpty().contains("could not detect image source language")
              // A MissingAsset naming a `from->to` pair means the *translation* pack is
              // missing (only OCR packs are bundled), not the OCR models: recognition
              // already succeeded, and this words-only caller discards the translation
              // result. Retry with the missing pair's source as the target — source ==
              // target makes the translation stage an identity pass over the same
              // correctly recognized words.
              val identityTarget =
                if (e is uniffi.bindings.CatalogException.MissingAsset) {
                  detectedLanguageCodeFromMissingAsset(e.message)?.let(catalog::languageByCode)
                } else {
                  null
                }
              if (!detectedSourceFailed && identityTarget != null) {
                Log.d("OCR", "missing translation pair to ${to.code}; retrying identity source=${identityTarget.code}: ${e.message}")
                try {
                  planCall(sourceSelection, identityTarget)
                } catch (identityRetry: uniffi.bindings.CatalogException) {
                  Log.d("OCR", "ocr plan failed: ${identityRetry.message}")
                  if (identityRetry is uniffi.bindings.CatalogException.MissingAsset) onOcrUnavailable()
                  ocrImage.close()
                  return@withContext null
                }
              } else if (!detectedSourceFailed) {
                Log.d("OCR", "ocr plan failed: ${e.message}")
                if (e is uniffi.bindings.CatalogException.MissingAsset) onOcrUnavailable()
                ocrImage.close()
                return@withContext null
              } else {
                Log.d("OCR", "auto source detect failed, retrying as source=${to.code}: ${e.message}")
                try {
                  planCall(OcrSourceSelection.Specific(uniffi.translator_core.LanguageCode(to.code)), to)
                } catch (retry: uniffi.bindings.CatalogException) {
                  Log.d("OCR", "ocr plan failed: ${retry.message}")
                  if (retry is uniffi.bindings.CatalogException.MissingAsset) onOcrUnavailable()
                  onAutoSourceFailed()
                  ocrImage.close()
                  return@withContext null
                }
              }
            }
          Log.i("TranslationCoordinator", "ocrWordsOnly: ${System.currentTimeMillis() - ocrStart}ms")
          val result =
            OcrWordsResult(
              sourceWords = plan.sourceWords,
              extractedText = plan.extractedText,
              imageWidth = bitmap.width,
              imageHeight = bitmap.height,
              detection = detection ?: emptyList(),
              plan = if (keepOcr) plan else null,
              ocrImage = if (keepOcr) ocrImage else null,
            )
          if (!keepOcr) ocrImage.close()
          result
        } catch (e: Exception) {
          Log.e("TranslationCoordinator", "Exception ${e.stackTrace}")
          null
        } finally {
          _isOcrInProgress.value = false
        }
      }
    }

  suspend fun retranslateImageWithOverlay(
    cachedPlan: PreparedImageOverlay,
    from: Language,
    to: Language,
    onMessage: (TranslatorMessage.ImageTextDetected) -> Unit,
    ocrImage: uniffi.bindings.OcrImage? = null,
  ): ProcessedImageResult? =
    withContext(Dispatchers.IO) {
      _isTranslating.value = true
      try {
        val catalog = imageProcessor.loadCatalog() ?: return@withContext null

        // Fast path: the source pixels are still owned rust-side, so re-render the cached OCR
        // result into a fresh display bitmap without re-OCR or any image copy across the FFI.
        if (ocrImage != null) {
          val output =
            Bitmap.createBitmap(
              cachedPlan.width.toInt(),
              cachedPlan.height.toInt(),
              Bitmap.Config.ARGB_8888,
            )
          val dstAddr = NativeBitmap.lockPixels(output)
          if (dstAddr == 0L) {
            Log.e("TranslationCoordinator", "lockPixels(retranslate output) failed")
            return@withContext null
          }
          val res =
            try {
              catalog.ocrImageRetranslateInto(
                ocrImage,
                cachedPlan,
                from,
                to,
                MIN_OVERLAY_FONT_SIZE_PX,
                dstAddr,
              )
            } catch (e: uniffi.bindings.CatalogException) {
              Log.d("OCR", "retranslateInto failed: ${e.message}")
              NativeBitmap.unlockPixels(output)
              return@withContext null
            } finally {
              NativeBitmap.unlockPixels(output)
            }
          val extractedText = res.plan.extractedText
          onMessage(TranslatorMessage.ImageTextDetected(extractedText))
          return@withContext ProcessedImageResult(
            correctedBitmap = output,
            extractedText = extractedText,
            translatedText = res.plan.translatedText,
            metadata = res.plan,
            translatedWords = res.words,
            ocrImage = ocrImage,
          )
        }

        val plan =
          try {
            catalog.retranslateImagePlan(cachedPlan, from, to)
          } catch (e: uniffi.bindings.CatalogException) {
            Log.d("OCR", "retranslateImagePlan failed: ${e.message}")
            return@withContext null
          }

        val extractedText = plan.extractedText
        onMessage(TranslatorMessage.ImageTextDetected(extractedText))
        lateinit var overlayBitmap: Bitmap
        var translatedWords: List<uniffi.translator_core.PositionedWord> = emptyList()
        val translatePaint =
          measureTimeMillis {
            val rendered = catalog.renderTranslatedOverlay(plan, to, MIN_OVERLAY_FONT_SIZE_PX)
            overlayBitmap = bitmapFromRgba(rendered.rgbaBytes, plan.width.toInt(), plan.height.toInt())
              ?: return@withContext null
            translatedWords = rendered.translatedWords
          }
        Log.i("TranslationCoordinator", "Retranslate overpainting took ${translatePaint}ms")

        ProcessedImageResult(
          correctedBitmap = overlayBitmap,
          extractedText = extractedText,
          translatedText = plan.translatedText,
          metadata = plan,
          translatedWords = translatedWords,
        )
      } catch (e: Exception) {
        Log.e("TranslationCoordinator", "Exception ${e.stackTrace}")
        null
      } finally {
        _isTranslating.value = false
      }
    }

  fun transliterate(
    text: String,
    from: Language,
  ): String? = translationService.transliterate(text, from)

  private fun detectedLanguageCodeFromMissingAsset(message: String?): String? {
    if (message == null) return null
    val direction = Regex("\\b([a-z]{2,3}(?:-[A-Za-z0-9]+)?)->[a-z]{2,3}(?:-[A-Za-z0-9]+)?\\b").find(message)
    return direction?.groupValues?.getOrNull(1)
  }

  suspend fun synthesizeSpeech(
    language: Language,
    text: String,
  ): SpeechSynthesisResult = speechService.synthesizeSpeech(language, text)

  suspend fun availableTtsVoices(language: Language): List<TtsVoiceOption> = speechService.availableTtsVoices(language)

  suspend fun installedTtsVoices(language: Language): List<uniffi.translator_core.InstalledTtsPack> =
    speechService.installedTtsVoices(
      language,
    )

  private fun bitmapFromRgba(
    bytes: ByteArray,
    width: Int,
    height: Int,
  ): Bitmap? {
    return try {
      Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
      }
    } catch (e: Exception) {
      Log.e("TranslationCoordinator", "Failed to decode rendered overlay bitmap", e)
      null
    }
  }

  /**
   * Translates a screen that was already fully OCR'd by the capture-time scan, without
   * running OCR again: swaps in online translations for blocks the offline engine left
   * untranslated, renders the overlay over the full image, then crops it to the
   * requested region (and shifts word boxes into the crop). Roughly halves the time to
   * a translated screen on slow devices, where OCR is ~10 s per pass.
   *
   * [plan] must come from [ocrWordsOnly] over the same image with the same target.
   * Returns null on failure; callers then fall back to [translateImageWithOverlay].
   */
  suspend fun translateFromScan(
    ocrImage: uniffi.bindings.OcrImage,
    plan: PreparedImageOverlay,
    to: Language,
    cropLeft: Int,
    cropTop: Int,
    cropWidth: Int,
    cropHeight: Int,
  ): ProcessedImageResult? =
    withContext(Dispatchers.IO) {
      ocrMutex.withLock {
        _isTranslating.value = true
        val start = System.currentTimeMillis()
        try {
          val catalog = imageProcessor.loadCatalog() ?: return@withContext null
          val fullW = plan.width.toInt()
          val fullH = plan.height.toInt()
          if (cropLeft < 0 || cropTop < 0 || cropWidth <= 0 || cropHeight <= 0 ||
            cropLeft + cropWidth > fullW || cropTop + cropHeight > fullH
          ) {
            return@withContext null
          }
          val (translated, detectedSourceCode) =
            if (settingsManager.settings.value.onlineTranslationFallback) {
              translateUncoveredBlocksOnline(ocrImage, plan, to)
            } else {
              plan to null
            }

          val full = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
          val dstAddr = NativeBitmap.lockPixels(full)
          if (dstAddr == 0L) {
            Log.e("TranslationCoordinator", "lockPixels(scan output) failed")
            full.recycle()
            return@withContext null
          }
          val words =
            try {
              catalog.ocrImageRenderInto(ocrImage, translated, to, MIN_OVERLAY_FONT_SIZE_PX, dstAddr)
            } finally {
              NativeBitmap.unlockPixels(full)
            }
          val cropped =
            if (cropLeft == 0 && cropTop == 0 && cropWidth == fullW && cropHeight == fullH) {
              full
            } else {
              Bitmap.createBitmap(full, cropLeft, cropTop, cropWidth, cropHeight).also { full.recycle() }
            }
          val shift = { list: List<uniffi.translator_core.PositionedWord> ->
            list.mapNotNull { w ->
              val cx = w.bounds.cx - cropLeft
              val cy = w.bounds.cy - cropTop
              if (cx < 0f || cy < 0f || cx > cropWidth || cy > cropHeight) {
                null
              } else {
                w.copy(bounds = w.bounds.copy(cx = cx, cy = cy))
              }
            }
          }
          val metadata =
            translated.copy(
              width = cropWidth.toUInt(),
              height = cropHeight.toUInt(),
              sourceWords = shift(translated.sourceWords),
            )
          Log.i("TranslationCoordinator", "translateFromScan (no re-OCR): ${System.currentTimeMillis() - start}ms")
          ProcessedImageResult(
            correctedBitmap = cropped,
            extractedText = translated.extractedText,
            translatedText = translated.translatedText,
            metadata = metadata,
            translatedWords = shift(words),
            detectedSourceCode = detectedSourceCode,
          )
        } catch (e: Exception) {
          Log.e("TranslationCoordinator", "translateFromScan failed", e)
          null
        } finally {
          _isTranslating.value = false
        }
      }
    }

  /**
   * Blocks the on-device engine could not translate (no offline pack for their
   * detected language) come back with the source text unchanged. Translates those
   * online so any language works without downloading packs; blocks the offline
   * engine did translate are left alone. On network failure the plan is returned
   * as it was (original text stays on screen).
   */
  private suspend fun translateUncoveredBlocksOnline(
    ocrImage: uniffi.bindings.OcrImage,
    plan: uniffi.translator_core.PreparedImageOverlay,
    to: Language,
  ): Pair<uniffi.translator_core.PreparedImageOverlay, String?> {
    val pending =
      plan.blocks.withIndex().filter { (_, b) ->
        b.sourceText.isNotBlank() && b.translatedText.trim() == b.sourceText.trim()
      }
    if (pending.isEmpty()) return plan to null
    val start = System.currentTimeMillis()
    val results = OnlineTranslator.translateAll(pending.map { it.value.sourceText }, to.code)
    val translations = MutableList<String?>(plan.blocks.size) { null }
    pending.forEachIndexed { k, (index, _) -> translations[index] = results.translations[k] }
    val applied = translations.count { it != null }
    // The language most of the actually translated text was detected as, for the UI
    // to show next to "Auto".
    val detected =
      results.detectedSources
        .filterIndexed { k, code -> code != null && results.translations[k] != null }
        .groupingBy { it!! }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
    Log.i(
      "TranslationCoordinator",
      "online translation: $applied/${pending.size} blocks in ${System.currentTimeMillis() - start}ms, source=$detected",
    )
    if (applied == 0) return plan to null
    return ocrImage.applyTranslations(plan, translations) to detected
  }

  /**
   * Frees the shared warm OCR engine (models + MNN buffers) so the process drops
   * back to its idle footprint. Runs off the caller's thread; waits for any OCR
   * in progress, and the next OCR call rebuilds the engine.
   */
  fun releaseOcrEngine() {
    releaseScope.launch {
      ocrMutex.withLock { imageProcessor.loadCatalog()?.releaseOcrEngine() }
    }
  }

  private companion object {
    const val MIN_OVERLAY_FONT_SIZE_PX: Float = 8.0f

    /**
     * Serializes still-image OCR across the whole process. Each run holds the
     * detector buffers, recognizer session pools and ink pool for a full-screen
     * image; two overlapping runs (the capture-time words scan plus the translate
     * overlay) doubled peak memory, and on a 4 GB device lmkd killed the app.
     */
    val ocrMutex = Mutex()

    val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }
}

data class ProcessedImageResult(
  val correctedBitmap: Bitmap,
  val extractedText: String,
  val translatedText: String,
  val metadata: PreparedImageOverlay,
  // Per-word boxes of the rendered translation (image space). Source-word boxes for the
  // original text live on `metadata.sourceWords`. Both drive drag-to-copy.
  val translatedWords: List<uniffi.translator_core.PositionedWord>,
  // Rust-side owner of the source pixels; reused for a language switch without re-OCR/copy.
  val ocrImage: uniffi.bindings.OcrImage? = null,
  // Source language the online translator detected for the text it translated
  // (service code, e.g. "tr"); null when nothing was translated online.
  val detectedSourceCode: String? = null,
)

/** Recognized source words from an OCR-only pass ([TranslationCoordinator.ocrWordsOnly]). */
data class OcrWordsResult(
  val sourceWords: List<uniffi.translator_core.PositionedWord>,
  val extractedText: String,
  val imageWidth: Int,
  val imageHeight: Int,
  /** Full-resolution detection boxes from the same scan — lets callers skip a
   *  redundant detector run when translating the exact same image later. */
  val detection: List<uniffi.translator_core.DetectedTextBox> = emptyList(),
  /** With `keepOcr`: the full OCR plan and the Rust-side image it was built from, so
   *  a translate of the same image can render from them instead of re-running OCR.
   *  The caller owns [ocrImage] and must close it. */
  val plan: PreparedImageOverlay? = null,
  val ocrImage: uniffi.bindings.OcrImage? = null,
)
