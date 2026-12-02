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

package com.akslabs.circletosearch.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.akslabs.circletosearch.R

/**
 * Google Sans Flex with the ROND axis fully rounded — the app-wide typeface,
 * same face the home hero card and onboarding use.
 *
 * One entry per weight so Material styles and FontWeight overrides select the
 * matching variation: with a single entry, every style would render at that
 * entry's fixed weight regardless of the requested FontWeight.
 */
@OptIn(ExperimentalTextApi::class)
val AppFlexFontFamily = FontFamily(
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Light,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(300),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(800),
            FontVariation.Setting("ROND", 100f)
        )
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(900),
            FontVariation.Setting("ROND", 100f)
        )
    )
)

// Material typography with every style set in Google Sans Flex (ROND 100).
val AppFlexTypography = run {
    val base = Typography()
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = AppFlexFontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = AppFlexFontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = AppFlexFontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = AppFlexFontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = AppFlexFontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = AppFlexFontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = AppFlexFontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = AppFlexFontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = AppFlexFontFamily),
        bodyLarge = base.bodyLarge.copy(
            fontFamily = AppFlexFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.5.sp
        ),
        bodyMedium = base.bodyMedium.copy(fontFamily = AppFlexFontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = AppFlexFontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = AppFlexFontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = AppFlexFontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = AppFlexFontFamily)
    )
}