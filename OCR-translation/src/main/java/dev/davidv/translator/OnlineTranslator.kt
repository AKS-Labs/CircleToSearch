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
  private const val MAX_BATCH_CHARS = 1500
  private val LINE_BREAKS = Regex("\\s*\\n\\s*")

  /**
   * Translates each text to [targetCode] (ISO 639-1, e.g. "en"). The result's
   * translations are 1:1 with [texts]: the translation, or null when the text was
   * blank, already in the target language, or every service failed for it.
   *
   * Texts are sent together, one per line, in as few requests as possible: one round
   * trip instead of one per block (on a phone each request took a few hundred ms).
   * If a batched reply doesn't split back into the same number of lines, that batch
   * falls back to one request per text.
   */
  suspend fun translateAll(
    texts: List<String>,
    targetCode: String,
  ): Result =
    withContext(Dispatchers.IO) {
      val target = serviceCode(targetCode)
      // Block text may contain line breaks; the batch uses them as separators, and the
      // overlay reflows text anyway.
      val flat = texts.map { it.replace(LINE_BREAKS, " ").trim() }
      val indices = flat.indices.filter { flat[it].isNotEmpty() }
      val batches = mutableListOf<List<Int>>()
      var current = mutableListOf<Int>()
      var length = 0
      for (i in indices) {
        if (current.isNotEmpty() && length + flat[i].length > MAX_BATCH_CHARS) {
          batches += current
          current = mutableListOf()
          length = 0
        }
        current += i
        length += flat[i].length + 1
      }
      if (current.isNotEmpty()) batches += current

      val out = MutableList<String?>(texts.size) { null }
      val detected = MutableList<String?>(texts.size) { null }
      val permits = Semaphore(MAX_PARALLEL)
      coroutineScope {
        batches
          .map { batch ->
            async {
              val lines = batch.map { flat[it] }
              val batched =
                if (lines.size > 1) {
                  permits.withPermit {
                    runCatching { googleBatch(lines, target) }
                      .onFailure { Log.w(TAG, "google batch failed: ${it.message}") }
                      .getOrNull()
                  }
                } else {
                  null
                }
              if (batched != null) {
                val (lines2, source) = batched
                batch.forEachIndexed { k, i ->
                  out[i] = keepIfChanged(lines2[k], flat[i])
                  detected[i] = source
                }
              } else {
                batch
                  .map { i -> async { i to permits.withPermit { translateOne(flat[i], target) } } }
                  .awaitAll()
                  .forEach { (i, t) ->
                    out[i] = t.first
                    detected[i] = t.second
                  }
              }
            }
          }.awaitAll()
      }
      Result(out, detected)
    }

  /** [translations] 1:1 with the input texts; [detectedSources] holds the source
   *  language code the service reported for each text, when it reported one. */
  class Result(
    val translations: List<String?>,
    val detectedSources: List<String?>,
  )

  /** One Google request for several lines, plus the detected source language; null if
   *  the reply has a different line count. */
  private fun googleBatch(
    lines: List<String>,
    targetCode: String,
  ): Pair<List<String>, String?>? {
    val (translated, source) = google(lines.joinToString("\n"), targetCode)
    val parts = translated.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size != lines.size) {
      Log.w(TAG, "google batch: ${lines.size} lines in, ${parts.size} out; retrying one by one")
      return null
    }
    return parts to source
  }

  private fun keepIfChanged(
    translated: String,
    original: String,
  ): String? = translated.trim().takeUnless { it.isEmpty() || it == original.trim() }

  /** Returns (translation or null, detected source code or null). */
  private fun translateOne(
    text: String,
    targetCode: String,
  ): Pair<String?, String?> {
    val google = runCatching { google(text, targetCode) }
    google.exceptionOrNull()?.let { Log.w(TAG, "google failed: ${it.message}") }
    google.getOrNull()?.let { (translated, detected) ->
      return translated.takeUnless { detected == targetCode || it.isBlank() || it == text } to detected
    }
    val lingva = runCatching { lingva(text, targetCode) }
    lingva.exceptionOrNull()?.let { Log.w(TAG, "lingva failed: ${it.message}") }
    return lingva.getOrNull()?.let { (translated, detected) ->
      translated.takeUnless { detected == targetCode || it.isBlank() || it == text } to detected
    } ?: (null to null)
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
