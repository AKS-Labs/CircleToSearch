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

import android.content.Context
import android.content.SharedPreferences
import com.akslabs.circletosearch.data.SearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose

class UIPreferences(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    
    companion object {
        private const val KEY_DESKTOP_MODE = "is_desktop_mode"
        private const val KEY_DARK_MODE = "is_dark_mode"
        private const val KEY_SHOW_GRADIENT_BORDER = "show_gradient_border"
        private const val KEY_SHOW_FRIENDLY_MESSAGES = "show_friendly_messages"
        private const val KEY_SEARCH_ENGINE_ORDER = "search_engine_order"
        private const val KEY_WEB_ENGINE_ORDER = "web_engine_order"
        private const val KEY_USE_GOOGLE_LENS_ONLY = "use_google_lens_only"
        private const val KEY_SEARCH_METHOD = "search_method"
        private const val KEY_ASK_EVERY_TIME = "ask_every_time"
        private const val KEY_VISUAL_SEARCH_OFF = "visual_search_off"
        private const val KEY_AI_PROMPT = "ai_prompt"
        private const val DEFAULT_AI_PROMPT = "What is this?"
    }

    fun observeUseGoogleLensOnly(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_USE_GOOGLE_LENS_ONLY) {
                trySend(prefs.getBoolean(KEY_USE_GOOGLE_LENS_ONLY, false))
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        // Keep a strong reference to the listener as long as the flow is active
        trySend(isUseGoogleLensOnly())
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    fun isUseGoogleLensOnly(): Boolean {
        return prefs.getBoolean(KEY_USE_GOOGLE_LENS_ONLY, false)
    }

    fun setUseGoogleLensOnly(isEnabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_GOOGLE_LENS_ONLY, isEnabled).commit()
    }

    // Visual search method for the segmented chooser: "multi" | "lens". Legacy installs
    // that only had the lens-only boolean map to "lens" until the user picks one.
    fun observeSearchMethod(): Flow<String> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_SEARCH_METHOD || key == KEY_USE_GOOGLE_LENS_ONLY) {
                trySend(getSearchMethod())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getSearchMethod())
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    fun getSearchMethod(): String {
        val stored = prefs.getString(KEY_SEARCH_METHOD, null)
        // Values from the retired "ask"/"off" experiment map back to the plain chooser.
        if (stored == "multi" || stored == "lens") return stored
        return if (prefs.getBoolean(KEY_USE_GOOGLE_LENS_ONLY, false)) "lens" else "multi"
    }

    fun setSearchMethod(method: String) {
        prefs.edit().putString(KEY_SEARCH_METHOD, method)
            // Keep the legacy boolean in sync for existing readers.
            .putBoolean(KEY_USE_GOOGLE_LENS_ONLY, method == "lens")
            .commit()
    }

    // "Ask every time": confirm before anything is uploaded.
    fun isAskEveryTime(): Boolean = prefs.getBoolean(KEY_ASK_EVERY_TIME, false)

    fun observeAskEveryTime(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_ASK_EVERY_TIME || key == KEY_VISUAL_SEARCH_OFF) {
                trySend(isAskEveryTime())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(isAskEveryTime())
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    fun setAskEveryTime(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_ASK_EVERY_TIME, enabled)
            // Mutually exclusive with Off.
            .putBoolean(KEY_VISUAL_SEARCH_OFF, false)
            .commit()
    }

    // "Off": visual search disabled — the crop stays on-device, nothing uploads.
    fun isVisualSearchOff(): Boolean = prefs.getBoolean(KEY_VISUAL_SEARCH_OFF, false)

    fun observeVisualSearchOff(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_VISUAL_SEARCH_OFF || key == KEY_ASK_EVERY_TIME) {
                trySend(isVisualSearchOff())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(isVisualSearchOff())
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    fun setVisualSearchOff(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_VISUAL_SEARCH_OFF, enabled)
            .putBoolean(KEY_ASK_EVERY_TIME, false)
            .commit()
    }
    
    fun isDesktopMode(): Boolean {
        return prefs.getBoolean(KEY_DESKTOP_MODE, false)
    }
    
    fun setDesktopMode(isEnabled: Boolean) {
        prefs.edit().putBoolean(KEY_DESKTOP_MODE, isEnabled).apply()
    }
    
    fun isDarkMode(): Boolean {
        return prefs.getBoolean(KEY_DARK_MODE, false)
    }
    
    fun setDarkMode(isEnabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, isEnabled).apply()
    }
    
    fun isShowGradientBorder(): Boolean {
        return prefs.getBoolean(KEY_SHOW_GRADIENT_BORDER, true)
    }
    
    fun setShowGradientBorder(isEnabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_GRADIENT_BORDER, isEnabled).apply()
    }

    fun isShowFriendlyMessages(): Boolean {
        return prefs.getBoolean(KEY_SHOW_FRIENDLY_MESSAGES, true)
    }

    fun setShowFriendlyMessages(isEnabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_FRIENDLY_MESSAGES, isEnabled).apply()
    }

    fun getSearchEngineOrder(): String? {
        return prefs.getString(KEY_SEARCH_ENGINE_ORDER, null)
    }

    fun setSearchEngineOrder(order: String) {
        prefs.edit().putString(KEY_SEARCH_ENGINE_ORDER, order).apply()
    }

    // Web-search (privacy engines) tab order, same comma-joined name format.
    fun getWebEngineOrder(): String? = prefs.getString(KEY_WEB_ENGINE_ORDER, null)

    fun setWebEngineOrder(order: String) {
        prefs.edit().putString(KEY_WEB_ENGINE_ORDER, order).apply()
    }

    // Multi-search preloading: which image-search engines load their tabs
    // automatically. Disabled engines show a manual-load placeholder instead.
    fun isPreloadEnabled(engine: SearchEngine): Boolean =
        prefs.getBoolean("preload_${engine.name}", true)

    fun setPreloadEnabled(engine: SearchEngine, enabled: Boolean) {
        prefs.edit().putBoolean("preload_${engine.name}", enabled).apply()
    }

    // Per-engine prompts sent with the circled image to AI-chat engines
    // (Duck.ai / Brave Leo). Blank falls back to the legacy shared prompt (set
    // before per-engine prompts existed), then the default — so an upgraded
    // install keeps its configured prompt. Read once per circle when the payload
    // is built: edits apply from the next circle onward.
    fun getAiPrompt(engine: SearchEngine): String {
        val stored = prefs.getString("ai_prompt_${engine.name}", null)?.trim()
        if (!stored.isNullOrBlank()) return stored
        val legacy = prefs.getString(KEY_AI_PROMPT, null)?.trim()
        return if (legacy.isNullOrBlank()) DEFAULT_AI_PROMPT else legacy
    }

    fun setAiPrompt(engine: SearchEngine, prompt: String) {
        prefs.edit().putString("ai_prompt_${engine.name}", prompt.trim()).apply()
    }
}
