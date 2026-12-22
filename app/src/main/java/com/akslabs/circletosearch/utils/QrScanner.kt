package com.akslabs.circletosearch.utils

import android.graphics.Bitmap
import android.graphics.RectF
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.ResultPoint
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader

// Sealed class representing all supported QR / barcode result types
sealed class QrResult {
    data class Url(val url: String, val displayUrl: String) : QrResult()
    data class WiFi(val ssid: String, val password: String?, val security: String) : QrResult()
    data class Phone(val number: String) : QrResult()
    data class Product(val barcode: String) : QrResult()
    data class VCard(val name: String?, val phone: String?, val email: String?, val raw: String) : QrResult()
    data class GeoPoint(val lat: Double, val lng: Double) : QrResult()
    data class PlainText(val text: String) : QrResult()
}

/** Wraps a parsed QR result with its bounding box in bitmap-pixel coordinates */
data class QrResultWithBounds(
    val result: QrResult,
    val rawText: String,
    /** Bounds in bitmap pixel coords (may be null if position unavailable) */
    val bounds: RectF?,
    /** The kind of code (a 1D barcode read from a whole screen of text is often a false one) */
    val format: BarcodeFormat? = null
)

object QrScanner {

    /** A screen of text: only the codes that are seldom misread in rows of letters (short 1D kinds like EAN-8, UPC-E, Code 39/93 found "barcodes" in plain text). */
    private val SCREEN_HINTS = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417, BarcodeFormat.EAN_13,
            BarcodeFormat.UPC_A, BarcodeFormat.CODE_128)
    )

    private val TWO_D = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417)

    /**
     * A code worth showing: a 2D code always; a 1D one only when it was read more than once (two binarizers or plain and inverted agree),
     * its digits pass their check and its bars are wider than tall text would be.
     */
    private fun plausible(r: Result, hits: Int): Boolean {
        val f = r.barcodeFormat
        if (f in TWO_D) return true
        if (hits < 2) return false
        val pts = r.resultPoints?.filterNotNull().orEmpty()
        val span = if (pts.size >= 2) pts.maxOf { it.x } - pts.minOf { it.x } else 0f
        if (span < 120f) return false
        return when (f) {
            BarcodeFormat.EAN_13, BarcodeFormat.UPC_A -> r.text.length >= 12
            BarcodeFormat.CODE_128 -> r.text.length >= 6 && r.text.any { it.isLetterOrDigit() }
            else -> false
        }
    }

    private val HINTS = mapOf(
        DecodeHintType.TRY_HARDER to true,
        // every kind of code: a product barcode (EAN/UPC), Code 128/39/93, ITF, Codabar, Data Matrix, Aztec, PDF417 (QR alone found no barcode at all)
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417, BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
            BarcodeFormat.RSS_14, BarcodeFormat.RSS_EXPANDED)
    )

    // ---- a stronger reading of one grey picture: QR with its own reader first (the multi-format one gives up on many real photos), with two
    // binarizers, inverted, as a clean picture of a code alone, then smaller (a blurry or very big code) and its middle made bigger (a small code far away)
    private val QR_ONLY = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))

    /** [src] resampled by [f] (bilinear): 0.5 averages, 2 enlarges. */
    private fun resample(src: com.google.zxing.LuminanceSource, f: Float): com.google.zxing.LuminanceSource {
        val w = src.width; val h = src.height; val m = src.matrix
        val nw = maxOf(1, (w * f).toInt()); val nh = maxOf(1, (h * f).toInt())
        val out = ByteArray(nw * nh)
        for (y in 0 until nh) {
            val sy = ((y + .5f) / f - .5f).coerceIn(0f, (h - 1).toFloat()); val y0 = sy.toInt(); val y1 = minOf(h - 1, y0 + 1); val fy = sy - y0
            for (x in 0 until nw) {
                val sx = ((x + .5f) / f - .5f).coerceIn(0f, (w - 1).toFloat()); val x0 = sx.toInt(); val x1 = minOf(w - 1, x0 + 1); val fx = sx - x0
                val a = (m[y0 * w + x0].toInt() and 255) * (1 - fx) + (m[y0 * w + x1].toInt() and 255) * fx
                val b = (m[y1 * w + x0].toInt() and 255) * (1 - fx) + (m[y1 * w + x1].toInt() and 255) * fx
                out[y * nw + x] = (a * (1 - fy) + b * fy).toInt().toByte()
            }
        }
        return com.google.zxing.PlanarYUVLuminanceSource(out, nw, nh, 0, 0, nw, nh, false)
    }

    /** The grey values stretched to the full range (a pale code on a grey screen, a dim camera picture). */
    private fun stretch(src: com.google.zxing.LuminanceSource): com.google.zxing.LuminanceSource {
        val m = src.matrix; val hist = IntArray(256); m.forEach { hist[it.toInt() and 255]++ }
        val cut = m.size / 100; var lo = 0; var acc = 0
        while (lo < 255 && acc + hist[lo] <= cut) { acc += hist[lo]; lo++ }
        var hi = 255; acc = 0
        while (hi > 0 && acc + hist[hi] <= cut) { acc += hist[hi]; hi-- }
        if (hi - lo < 12 || (lo < 8 && hi > 247)) return src
        val k = 255f / (hi - lo)
        val out = ByteArray(m.size) { (((m[it].toInt() and 255) - lo) * k).toInt().coerceIn(0, 255).toByte() }
        return com.google.zxing.PlanarYUVLuminanceSource(out, src.width, src.height, 0, 0, src.width, src.height, false)
    }

    private fun qrOnce(src: com.google.zxing.LuminanceSource): Result? {
        val r = com.google.zxing.qrcode.QRCodeReader()
        for (s in listOf(src, src.invert())) {
            for (bin in 0..1) {
                runCatching { return r.decode(BinaryBitmap(if (bin == 0) HybridBinarizer(s) else com.google.zxing.common.GlobalHistogramBinarizer(s)), QR_ONLY) }
                r.reset()
            }
        }
        return null
    }

    /** A result read on a resampled/cropped picture, its corner points put back on the original. */
    private fun moved(r: Result, left: Int, top: Int, f: Float): Result =
        Result(r.text, r.rawBytes, r.resultPoints?.map { p -> p?.let { ResultPoint(left + it.x / f, top + it.y / f) } }?.toTypedArray(), r.barcodeFormat)

    /**
     * The best effort on one picture; null when no code is in it. [deep]: also the slower looks (stretched contrast, the picture as a clean code,
     * the quarters enlarged), for a still picture; a live camera frame takes the quick ones only.
     */
    fun decodeLuma(src: com.google.zxing.LuminanceSource, deep: Boolean = false, strict: Boolean = deep): Result? {
        qrOnce(src)?.let { return it }
        // every other kind of code (barcodes, Data Matrix ...)
        runCatching {
            val r = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(src)), HINTS)
            val again = runCatching { MultiFormatReader().decode(BinaryBitmap(com.google.zxing.common.GlobalHistogramBinarizer(src)), HINTS) }.getOrNull()
            if (!strict || plausible(r, if (again?.text == r.text) 2 else 1)) return r
        }
        val w = src.width; val h = src.height
        // a big picture made smaller: the blur and the screen's pixels between the modules go away
        if (maxOf(w, h) > 900) qrOnce(resample(src, 640f / maxOf(w, h)))?.let { return moved(it, 0, 0, 640f / maxOf(w, h)) }
        // the middle enlarged: a small code far from the camera
        val cw = (w * .56f).toInt(); val ch = (h * .56f).toInt(); val cl = (w - cw) / 2; val ct = (h - ch) / 2
        val mid = src.crop(cl, ct, cw, ch)
        val up = if (maxOf(cw, ch) < 1100) 2f else 1f
        qrOnce(if (up > 1f) resample(mid, up) else mid)?.let { return moved(it, cl, ct, up) }
        qrOnce(stretch(src))?.let { return it }
        if (!deep) return null
        runCatching { return com.google.zxing.qrcode.QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), QR_ONLY + (DecodeHintType.PURE_BARCODE to true)) }
        // the four quarters (with overlap), each enlarged
        val qw = (w * .6f).toInt(); val qh = (h * .6f).toInt()
        for ((ql, qt) in listOf(0 to 0, w - qw to 0, 0 to h - qh, w - qw to h - qh)) {
            val f = if (maxOf(qw, qh) < 1000) 1.8f else 1f
            val q = src.crop(ql, qt, qw, qh)
            qrOnce(stretch(if (f > 1f) resample(q, f) else q))?.let { return moved(it, ql, qt, f) }
        }
        return null
    }

    /** Scan for all barcodes / QR codes in the given bitmap. Returns empty list when none found. */
    fun scanBitmapAll(bitmap: Bitmap): List<QrResultWithBounds> {
        val allResults = mutableListOf<QrResultWithBounds>()
        val foundTexts = mutableSetOf<String>()

        fun processResults(rawResults: List<com.google.zxing.Result>, xOffset: Int, yOffset: Int) {
            rawResults.forEach { raw ->
                if (!foundTexts.contains(raw.text)) {
                    foundTexts.add(raw.text)
                    val globalBounds = computeBounds(raw.resultPoints)?.let { b ->
                        android.graphics.RectF(b.left + xOffset, b.top + yOffset, b.right + xOffset, b.bottom + yOffset)
                    }
                    allResults.add(QrResultWithBounds(parseResult(raw.text), raw.text, globalBounds, raw.barcodeFormat))
                }
            }
        }

        try {
            val w = bitmap.width
            val h = bitmap.height

            // Load pixels once
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val baseSource = RGBLuminanceSource(w, h, pixels)

            // Define all tiles for 3 levels of zoom
            val tileRegions = mutableListOf<android.graphics.Rect>()
            
            // Level 1: Full-screen (1 tile)
            tileRegions.add(android.graphics.Rect(0, 0, w, h))

            // Level 2: 2x2 grid (4 tiles, ~65% size for overlap)
            val l2W = (w * 0.65f).toInt()
            val l2H = (h * 0.65f).toInt()
            tileRegions.add(android.graphics.Rect(0, 0, l2W, l2H))
            tileRegions.add(android.graphics.Rect(w - l2W, 0, w, l2H))
            tileRegions.add(android.graphics.Rect(0, h - l2H, l2W, h))
            tileRegions.add(android.graphics.Rect(w - l2W, h - l2H, w, h))

            // Level 3: 3x3 grid (9 tiles, ~42% size for overlap)
            val l3W = (w * 0.42f).toInt()
            val l3H = (h * 0.42f).toInt()
            val xOffs = listOf(0, (w - l3W) / 2, w - l3W)
            val yOffs = listOf(0, (h - l3H) / 2, h - l3H)
            for (yo in yOffs) {
                for (xo in xOffs) {
                    tileRegions.add(android.graphics.Rect(xo, yo, xo + l3W, yo + l3H))
                }
            }

            // the whole picture first; the closer looks (2x2, then 3x3) only while nothing was found, so a screen with a code is read in one pass
            tileRegions.forEachIndexed { index, rect ->
                if (allResults.isNotEmpty() && (index == 1 || index == 5)) return allResults
                try {
                    val subSource = baseSource.crop(rect.left, rect.top, rect.width(), rect.height())
                    val results = scanLuminanceSource(subSource)
                    val before = allResults.size
                    processResults(results, rect.left, rect.top)
                    
                    if (allResults.size > before) {
                        android.util.Log.d("CircleToSearch", "QrScanner: Pass $index (Rect: $rect) found ${allResults.size - before} NEW codes")
                    }
                } catch (e: Exception) {
                    android.util.Log.e("CircleToSearch", "QrScanner: Pass $index failed", e)
                }
            }

            // nothing in the tiles: the stronger look (QR's own reader, contrast, enlarged parts)
            if (allResults.isEmpty()) decodeLuma(baseSource, deep = true)?.let { processResults(listOf(it), 0, 0) }
            android.util.Log.d("CircleToSearch", "QrScanner: Multi-res scan COMPLETE. Total codes: ${allResults.size}")
            return allResults
        } catch (e: Exception) {
            android.util.Log.e("CircleToSearch", "QrScanner: Fatal error in scanBitmapAll", e)
            return emptyList()
        }
    }

    /** Core scanner: tries Hybrid, Global, and Inverted versions of a source. */
    private fun scanLuminanceSource(source: com.google.zxing.LuminanceSource): List<com.google.zxing.Result> {
        val first = LinkedHashMap<String, com.google.zxing.Result>()
        val hits = HashMap<String, Int>()
        val multiReader = GenericMultipleBarcodeReader(MultiFormatReader())

        fun run(binarizer: com.google.zxing.Binarizer) {
            try {
                multiReader.decodeMultiple(BinaryBitmap(binarizer), SCREEN_HINTS).forEach { r ->
                    first.putIfAbsent(r.text, r); hits[r.text] = (hits[r.text] ?: 0) + 1
                }
            } catch (e: NotFoundException) {
            } catch (e: Exception) {
            }
        }

        run(HybridBinarizer(source))
        run(com.google.zxing.common.GlobalHistogramBinarizer(source))
        val inverted = source.invert()
        run(HybridBinarizer(inverted))
        run(com.google.zxing.common.GlobalHistogramBinarizer(inverted))

        // a 1D "code" seen once in rows of text is a misreading: kept only when it holds up
        return first.values.filter { plausible(it, hits[it.text] ?: 0) }
    }

    /** Compatibility single-result scan (kept for backward compat). */
    fun scanBitmap(bitmap: Bitmap): QrResult? = scanBitmapAll(bitmap).firstOrNull()?.result

    private fun computeBounds(points: Array<ResultPoint>?): RectF? {
        if (points.isNullOrEmpty()) return null
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE; var maxY = Float.MIN_VALUE
        for (p in points) {
            if (p == null) continue
            if (p.x < minX) minX = p.x; if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y; if (p.y > maxY) maxY = p.y
        }
        return if (minX == Float.MAX_VALUE) null else RectF(minX - 20f, minY - 20f, maxX + 20f, maxY + 20f)
    }

    fun parseResult(text: String): QrResult {
        return when {
            text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true) -> {
                val display = text.removePrefix("http://").removePrefix("https://").trimEnd('/')
                QrResult.Url(text, display)
            }
            text.startsWith("WIFI:", ignoreCase = true) -> parseWifi(text)
            text.startsWith("tel:", ignoreCase = true) -> QrResult.Phone(text.removePrefix("tel:").trim())
            text.startsWith("BEGIN:VCARD", ignoreCase = true) -> parseVCard(text)
            text.startsWith("geo:", ignoreCase = true) -> parseGeo(text)
            text.matches(Regex("\\d{8,14}")) -> QrResult.Product(text)
            else -> QrResult.PlainText(text)
        }
    }

    private fun parseWifi(text: String): QrResult {
        val ssid = Regex("S:([^;]*)").find(text)?.groupValues?.get(1) ?: ""
        val pass = Regex("P:([^;]*)").find(text)?.groupValues?.get(1)
        val sec  = Regex("T:([^;]*)").find(text)?.groupValues?.get(1) ?: "WPA"
        return QrResult.WiFi(ssid, pass, sec)
    }

    private fun parseVCard(text: String): QrResult {
        val name  = Regex("FN:([^\r\n]+)").find(text)?.groupValues?.get(1)
        val phone = Regex("TEL[^:]*:([^\r\n]+)").find(text)?.groupValues?.get(1)
        val email = Regex("EMAIL[^:]*:([^\r\n]+)").find(text)?.groupValues?.get(1)
        return QrResult.VCard(name, phone, email, text)
    }

    private fun parseGeo(text: String): QrResult {
        return try {
            val coords = text.removePrefix("geo:").split(",")
            QrResult.GeoPoint(coords[0].toDouble(), coords[1].split("?")[0].toDouble())
        } catch (e: Exception) { QrResult.PlainText(text) }
    }
}
