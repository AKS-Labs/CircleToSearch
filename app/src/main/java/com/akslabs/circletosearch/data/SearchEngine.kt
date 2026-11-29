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

package com.akslabs.circletosearch.data

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.akslabs.circletosearch.R

sealed class SearchEngine(@StringRes val displayNameRes: Int, @DrawableRes val iconRes: Int) {
    object Google : SearchEngine(R.string.engine_google, R.drawable.ic_engine_google)
    object Bing : SearchEngine(R.string.engine_bing, R.drawable.ic_engine_bing)
    object Yandex : SearchEngine(R.string.engine_yandex, R.drawable.ic_engine_yandex)
    object TinEye : SearchEngine(R.string.engine_tineye, R.drawable.ic_engine_tineye)

    /** AI chat engines: receive the circled image DIRECTLY (no image host). The tab
     *  loads [aiChatUrl] and an injected script drives the site's own upload UI —
     *  see AiChatUploader. Tab order default: the AI engines lead, then the host
     *  engines. Saved order/enabled prefs match engines by name, so a saved
     *  arrangement always wins over this default. */
    object DuckAI : SearchEngine(R.string.engine_duckai, R.drawable.ic_engine_duckai)

    /** Brave's Leo-powered web chat ("Ask Brave" at search.brave.com/ask). Leo has
     *  no standalone web app (leo.brave.com doesn't resolve) — /ask is the web
     *  surface, anonymous, with image upload. */
    object BraveLeo : SearchEngine(R.string.engine_braveleo, R.drawable.ic_engine_brave)

    companion object {
        fun values(): List<SearchEngine> =
            listOf(DuckAI, BraveLeo, Google, Bing, Yandex, TinEye)
    }

    fun getDisplayName(context: Context): String = context.getString(displayNameRes)

    val name: String get() = when (this) {
        is Google -> "Google"
        is Bing -> "Bing"
        is Yandex -> "Yandex"
        is TinEye -> "TinEye"
        is DuckAI -> "Duck.ai"
        is BraveLeo -> "Brave Leo"
    }

    /** The chat page to load for AI engines, or null for the host-based image
     *  search engines. This is the "kind" switch: a non-null engine consumes the
     *  encoded image payload instead of a hosted URL. */
    val aiChatUrl: String?
        get() = when (this) {
            is DuckAI -> "https://duck.ai/"
            is BraveLeo -> "https://search.brave.com/ask"
            else -> null
        }

    /** Whether this engine's tab is built from a temporary image-host link.
     *  AI chats and same-origin direct-upload engines (Yandex) deliver the
     *  image directly and must not depend on the host succeeding. */
    val usesImageHost: Boolean
        get() = when (this) {
            is Google, is Bing, is TinEye -> true
            is Yandex, is DuckAI, is BraveLeo -> false
        }
}
