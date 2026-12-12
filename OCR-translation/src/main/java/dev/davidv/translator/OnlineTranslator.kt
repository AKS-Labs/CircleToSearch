package dev.davidv.translator

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Online fallback for image translation when no offline language pack covers the
 * detected language. Needs no download and works for any language the service
 * supports; the recognized text (never the image) is sent to the service.
 *
 * Tries Google's public `translate_a/single` endpoint first (no key, auto-detects
 * the source), then a Lingva instance (a Google front-end) if that fails.
 */
object OnlineTranslator {
  private const val TAG = "OnlineTranslator"
  private const val TIMEOUT_MS = 8_000
  private const val MAX_PARALLEL = 4
  private const val LINGVA_BASE = "https://lingva.ml"

  /**
   * Translates each text to [targetCode] (ISO 639-1, e.g. "en"). Returns a list 1:1
   * with [texts]: the translation, or null when the text was blank, already in the
   * target language, or every service failed for it.
   */
  suspend fun translateAll(
    texts: List<String>,
    targetCode: String,
  ): List<String?> =
    withContext(Dispatchers.IO) {
      val target = serviceCode(targetCode)
      val permits = Semaphore(MAX_PARALLEL)
      coroutineScope {
        texts
          .map { text ->
            async {
              if (text.isBlank()) return@async null
              permits.withPermit { translateOne(text, target) }
            }
          }.awaitAll()
      }
    }

  private fun translateOne(
    text: String,
    targetCode: String,
  ): String? {
    val google = runCatching { google(text, targetCode) }
    google.exceptionOrNull()?.let { Log.w(TAG, "google failed: ${it.message}") }
    google.getOrNull()?.let { (translated, detected) ->
      return translated.takeUnless { detected == targetCode || it.isBlank() || it == text }
    }
    val lingva = runCatching { lingva(text, targetCode) }
    lingva.exceptionOrNull()?.let { Log.w(TAG, "lingva failed: ${it.message}") }
    return lingva.getOrNull()?.let { (translated, detected) ->
      translated.takeUnless { detected == targetCode || it.isBlank() || it == text }
    }
  }

  /** Returns (translation, detected source code). */
  private fun google(
    text: String,
    targetCode: String,
  ): Pair<String, String?> {
    val url =
      "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto" +
        "&tl=${enc(targetCode)}&dt=t&q=${enc(text)}"
    val root = JSONArray(get(url))
    val sentences = root.getJSONArray(0)
    val out = StringBuilder()
    for (i in 0 until sentences.length()) {
      val part = sentences.optJSONArray(i) ?: continue
      out.append(part.optString(0, ""))
    }
    val detected = root.opt(2) as? String
    return out.toString() to detected
  }

  /** Returns (translation, detected source code). */
  private fun lingva(
    text: String,
    targetCode: String,
  ): Pair<String, String?> {
    // Lingva takes the text as a path segment, where '/' can't be escaped reliably.
    val query = enc(text.replace("/", " ")).replace("+", "%20")
    val json = JSONObject(get("$LINGVA_BASE/api/v1/auto/${enc(targetCode)}/$query"))
    val detected = json.optJSONObject("info")?.optString("detectedSource")?.takeIf { it.isNotEmpty() }
    return json.getString("translation") to detected
  }

  private fun get(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
      conn.connectTimeout = TIMEOUT_MS
      conn.readTimeout = TIMEOUT_MS
      conn.setRequestProperty("User-Agent", "Mozilla/5.0")
      val code = conn.responseCode
      if (code !in 200..299) error("HTTP $code")
      return conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
      conn.disconnect()
    }
  }

  /** Catalog language code → the code Google/Lingva expect. */
  private fun serviceCode(code: String): String =
    when (code) {
      "zh" -> "zh-CN"
      "zh_hant" -> "zh-TW"
      "nb", "nn" -> "no"
      else -> code
    }

  private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
