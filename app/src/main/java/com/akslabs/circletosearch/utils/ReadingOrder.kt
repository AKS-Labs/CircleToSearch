/*
 * Line clean-up and reading order, ported from TextGrab (github.com/AhmetCanArslan/TextGrab,
 * OcrEngine.buildResult) under the MIT licence:
 *
 * MIT License
 *
 * Copyright (c) 2026 Noah (notune)
 * Copyright (c) 2026 AhmetCanArslan
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.akslabs.circletosearch.utils

import kotlin.math.max
import kotlin.math.min
import uniffi.translator_core.OrientedRect
import uniffi.translator_core.PositionedWord

/** One line as the reader returned it: its words (text and box) and the mean confidence. */
internal class RawLine(val words: List<Pair<String, OrientedRect>>, val conf: Float) {
    val l = words.minOf { it.second.left() }; val t = words.minOf { it.second.top() }
    val r = words.maxOf { it.second.right() }; val b = words.maxOf { it.second.bottom() }
}

internal object ReadingOrder {
    private const val MIN_CONFIDENCE = 0.45f
    private const val UNKNOWN_CONFIDENCE = 0.7f
    private const val SHORT_CONFIDENCE = 0.8f
    private const val SURE_CONFIDENCE = 0.9f

    /** Specks and icon glyphs the reader mistakes for text (TextGrab's noise rules), dropped before selection. */
    fun isNoise(t: String, conf: Float?): Boolean {
        if (t.isEmpty()) return true
        val c = conf ?: UNKNOWN_CONFIDENCE
        if (c < MIN_CONFIDENCE) return true
        val letters = t.count { it.isLetterOrDigit() }
        if (letters * 2 < t.length && c < SURE_CONFIDENCE) return true
        if (t.length <= 2 && c < SHORT_CONFIDENCE) return true
        return false
    }

    fun isIconRow(words: List<Pair<String, OrientedRect>>, conf: Float): Boolean =
        conf < SHORT_CONFIDENCE && words.all { it.first.count(Char::isLetterOrDigit) <= 2 }

    /**
     * Lines side by side (two columns, a label and its value) become one row, ordered left to right (right to left for Arabic and Hebrew);
     * words inside a line go in reading order. Copying a selection then puts a space inside a row and a new line between rows.
     */
    fun build(lines: List<RawLine>): List<PositionedWord> {
        val byTop = lines.sortedBy { (it.t + it.b) / 2f }
        val rows = ArrayList<MutableList<RawLine>>()
        for (line in byTop) {
            val row = rows.lastOrNull()
            if (row != null && sameRow(row[0], line)) row.add(line) else rows.add(mutableListOf(line))
        }
        val out = ArrayList<PositionedWord>()
        var lineId = 0
        rows.forEach { row ->
            val rtl = row.map { isRtl(it.words) }
            val rowRtl = rtl.count { it } * 2 > row.size
            val ordered = row.indices.sortedBy { if (rowRtl) -row[it].r else row[it].l }
            for (i in ordered) {
                val line = row[i]
                val inOrder = if (rtl[i]) line.words.sortedByDescending { it.second.right() } else line.words.sortedBy { it.second.left() }
                for ((t, box) in inOrder) out.add(PositionedWord(t, box, lineId.toUInt()))
                lineId++
            }
        }
        return out
    }

    private fun isRtl(words: List<Pair<String, OrientedRect>>): Boolean {
        for ((t, _) in words) for (c in t) {
            when (Character.getDirectionality(c)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            }
        }
        return false
    }

    private fun sameRow(a: RawLine, b: RawLine): Boolean {
        val overlap = min(a.b, b.b) - max(a.t, b.t)
        return overlap > 0.5f * min(a.b - a.t, b.b - b.t)
    }
}

private fun OrientedRect.left() = cx - width / 2f
private fun OrientedRect.right() = cx + width / 2f
private fun OrientedRect.top() = cy - height / 2f
private fun OrientedRect.bottom() = cy + height / 2f
