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

package com.akslabs.circletosearch.utils

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import uniffi.translator_core.OrientedRect
import uniffi.translator_core.PositionedWord

/**
 * The words of a capture read with ML Kit's bundled Latin model: on the phone, no download, and much faster than a full
 * detect-and-recognize pass, so text can be selected almost as soon as the overlay opens. Null when it reads nothing it is
 * sure of (another script, for instance); the caller then falls back to the translator module's OCR.
 */
internal object MlKitWords {
    /** OCR language codes written in the Latin alphabet, the only ones this model reads. */
    private val LATIN = setOf(
        "az", "bs", "ca", "cs", "cy", "da", "de", "en", "es", "et", "eu", "fi", "fr", "ga", "gl", "hr", "hu", "id", "is",
        "it", "lt", "lv", "ms", "mt", "nb", "nl", "nn", "no", "pl", "pt", "ro", "sk", "sl", "sq", "sv", "sw", "tl", "tr", "vi",
    )

    fun covers(languages: Collection<String>): Boolean = languages.all { it in LATIN }

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(bitmap: Bitmap): List<PositionedWord>? {
        val text = suspendCancellableCoroutine<Text?> { cont ->
            runCatching {
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }.onFailure { if (cont.isActive) cont.resume(null) }
        } ?: return null
        // TextGrab's clean-up: specks and icon glyphs are dropped, side-by-side lines share a row, words go in reading order
        var confidence = 0f
        var count = 0
        val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val kept = line.elements.mapNotNull { element ->
                val box = element.boundingBox ?: return@mapNotNull null
                val word = element.text.trim()
                val conf = element.confidence.takeIf { it > 0f }
                confidence += element.confidence
                count++
                if (ReadingOrder.isNoise(word, conf)) null
                else (word to OrientedRect(box.exactCenterX(), box.exactCenterY(), box.width().toFloat(), box.height().toFloat(), 0f)) to (conf ?: 0.7f)
            }
            if (kept.isEmpty()) return@mapNotNull null
            val mean = kept.sumOf { it.second.toDouble() }.toFloat() / kept.size
            val words = kept.map { it.first }
            if (ReadingOrder.isIconRow(words, mean)) null else RawLine(words, mean)
        }
        if (count == 0 || confidence / count < 0.5f) return null
        return ReadingOrder.build(lines).takeIf { it.isNotEmpty() }
    }
}
