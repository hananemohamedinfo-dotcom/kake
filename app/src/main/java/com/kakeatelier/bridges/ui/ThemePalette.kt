package com.kakeatelier.bridges.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import androidx.annotation.ColorInt
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.PaperTheme
import java.util.Locale

/**
 * Hand-crafted Studio Color Palettes for KAKÉ V4's 6 distinct Chapter Worlds.
 * Each 10-level chapter shifts into an unmistakable tactile atmosphere (daylight washi,
 * matcha celadon, sunlit hinoki cedar, royal cyanotype blueprint, sakura blossom, and
 * starlit midnight observatory), tuned for crisp WCAG-AA/AAA legibility.
 */
data class ThemePalette(
    val theme: PaperTheme,
    @ColorInt val canvas: Int,
    @ColorInt val gridLine: Int,
    @ColorInt val surfaceTile: Int,
    @ColorInt val surfaceSubtle: Int,
    @ColorInt val rim: Int,
    @ColorInt val numeral: Int,
    @ColorInt val mutedText: Int,
    @ColorInt val bridge: Int,
    @ColorInt val brassPin: Int,
    @ColorInt val satisfiedFill: Int,
    @ColorInt val satisfiedRim: Int,
    @ColorInt val satisfiedNumeral: Int,
    @ColorInt val errorCrimson: Int,
    @ColorInt val errorFill: Int,
    @ColorInt val primaryButton: Int,
    @ColorInt val primaryButtonEnd: Int,
    @ColorInt val onPrimaryButton: Int,
    @ColorInt val stampVermilion: Int,
    @ColorInt val islandShadow: Int,
    @ColorInt val rippleTint: Int,
    val isDark: Boolean
) {
    fun hairlineSurface(
        context: Context,
        @ColorInt fillColor: Int = surfaceTile,
        @ColorInt strokeColor: Int = gridLine,
        cornerRadiusDp: Float = 6f,
        strokeWidthDp: Float = 1f
    ): GradientDrawable {
        val density = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusDp * density
            if (strokeWidthDp > 0f) {
                setStroke((strokeWidthDp * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    fun gradientSurface(
        context: Context,
        @ColorInt startColor: Int = primaryButton,
        @ColorInt endColor: Int = primaryButtonEnd,
        @ColorInt strokeColor: Int = gridLine,
        cornerRadiusDp: Float = 14f,
        strokeWidthDp: Float = 0f,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
    ): GradientDrawable {
        val density = context.resources.displayMetrics.density
        return GradientDrawable(orientation, intArrayOf(startColor, endColor)).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusDp * density
            if (strokeWidthDp > 0f) {
                setStroke((strokeWidthDp * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    fun interactiveGradientSurface(
        context: Context,
        @ColorInt startColor: Int = primaryButton,
        @ColorInt endColor: Int = primaryButtonEnd,
        @ColorInt strokeColor: Int = gridLine,
        cornerRadiusDp: Float = 14f,
        strokeWidthDp: Float = 0f
    ): RippleDrawable {
        val content = gradientSurface(context, startColor, endColor, strokeColor, cornerRadiusDp, strokeWidthDp)
        return RippleDrawable(ColorStateList.valueOf(rippleTint), content, content)
    }

    fun interactiveSurface(
        context: Context,
        @ColorInt fillColor: Int = surfaceTile,
        @ColorInt strokeColor: Int = gridLine,
        cornerRadiusDp: Float = 12f,
        strokeWidthDp: Float = 1f
    ): RippleDrawable {
        val content = hairlineSurface(context, fillColor, strokeColor, cornerRadiusDp, strokeWidthDp)
        return RippleDrawable(ColorStateList.valueOf(rippleTint), content, content)
    }

    fun sculptedCard(
        context: Context,
        @ColorInt fillColor: Int = surfaceTile,
        @ColorInt strokeColor: Int = gridLine,
        cornerRadiusDp: Float = 14f,
        strokeWidthDp: Float = 1f
    ): GradientDrawable = hairlineSurface(context, fillColor, strokeColor, cornerRadiusDp, strokeWidthDp)

    fun pillSurface(
        context: Context,
        @ColorInt fillColor: Int = surfaceSubtle,
        @ColorInt strokeColor: Int = gridLine,
        strokeWidthDp: Float = 1f
    ): RippleDrawable = interactiveSurface(context, fillColor, strokeColor, cornerRadiusDp = 999f, strokeWidthDp = strokeWidthDp)

    @Suppress("DEPRECATION")
    fun applySystemBars(activity: Activity) {
        val window = activity.window ?: return
        window.statusBarColor = canvas
        window.navigationBarColor = canvas
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    companion object {
        /** Chapter 1 — Kyoto Harbor: Crisp Maritime Porcelain, Aizome Indigo & Jade Jewel */
        val PORCELAIN_INDIGO = ThemePalette(
            theme = PaperTheme.PORCELAIN_INDIGO,
            canvas = 0xFFE8F0F8.toInt(),
            gridLine = 0xFFC8D8E9.toInt(),
            surfaceTile = 0xFFFFFFFF.toInt(),
            surfaceSubtle = 0xFFDCE7F3.toInt(),
            rim = 0xFF153257.toInt(),
            numeral = 0xFF0E2340.toInt(),
            mutedText = 0xFF47607E.toInt(),
            bridge = 0xFF195296.toInt(),
            brassPin = 0xFFD08C1C.toInt(),
            satisfiedFill = 0xFF0F7A5E.toInt(),
            satisfiedRim = 0xFF0A5B46.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFC4242D.toInt(),
            errorFill = 0xFFFDE8EA.toInt(),
            primaryButton = 0xFF164785.toInt(),
            primaryButtonEnd = 0xFF0F3161.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFC53529.toInt(),
            islandShadow = 0x2E102847,
            rippleTint = 0x24164785,
            isDark = false
        )

        /** Chapter 2 — Bamboo Mist: Lush Matcha Celadon Washi & Deep Forest Pine */
        val BAMBOO_MIST = ThemePalette(
            theme = PaperTheme.BAMBOO_MIST,
            canvas = 0xFFDCECE0.toInt(),
            gridLine = 0xFFBCD6C3.toInt(),
            surfaceTile = 0xFFF7FCF8.toInt(),
            surfaceSubtle = 0xFFCFE3D4.toInt(),
            rim = 0xFF154230.toInt(),
            numeral = 0xFF0E3022.toInt(),
            mutedText = 0xFF3E6352.toInt(),
            bridge = 0xFF196649.toInt(),
            brassPin = 0xFFC88719.toInt(),
            satisfiedFill = 0xFF137C55.toInt(),
            satisfiedRim = 0xFF0B5C3E.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFC42931.toInt(),
            errorFill = 0xFFFCE8EA.toInt(),
            primaryButton = 0xFF175C41.toInt(),
            primaryButtonEnd = 0xFF0E3F2C.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFC1392B.toInt(),
            islandShadow = 0x2C123828,
            rippleTint = 0x24175C41,
            isDark = false
        )

        /** Chapter 3 — Amber Lantern: Warm Hinoki Cedar Parchment & Burnished Gold */
        val SUNLIT_CEDAR = ThemePalette(
            theme = PaperTheme.SUNLIT_CEDAR,
            canvas = 0xFFEFE0C6.toInt(),
            gridLine = 0xFFD8C19B.toInt(),
            surfaceTile = 0xFFFFFAF0.toInt(),
            surfaceSubtle = 0xFFE5D1AF.toInt(),
            rim = 0xFF472C16.toInt(),
            numeral = 0xFF2E1B0C.toInt(),
            mutedText = 0xFF705338.toInt(),
            bridge = 0xFF7D491B.toInt(),
            brassPin = 0xFFCE7D10.toInt(),
            satisfiedFill = 0xFF1E754E.toInt(),
            satisfiedRim = 0xFF135537.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFC22D2A.toInt(),
            errorFill = 0xFFF9E2DF.toInt(),
            primaryButton = 0xFF7A4418.toInt(),
            primaryButtonEnd = 0xFF542D0F.toInt(),
            onPrimaryButton = 0xFFFFFAF0.toInt(),
            stampVermilion = 0xFFB83525.toInt(),
            islandShadow = 0x303C2310,
            rippleTint = 0x247A4418,
            isDark = false
        )

        /** Chapter 4 — Alpine Blueprint: True Architectural Cyanotype Cobalt & Glowing Copper */
        val ALPINE_BLUEPRINT = ThemePalette(
            theme = PaperTheme.ALPINE_BLUEPRINT,
            canvas = 0xFF0D223F.toInt(),
            gridLine = 0xFF1E3F6E.toInt(),
            surfaceTile = 0xFF15325B.toInt(),
            surfaceSubtle = 0xFF11294B.toInt(),
            rim = 0xFF7AB8F8.toInt(),
            numeral = 0xFFF4F9FF.toInt(),
            mutedText = 0xFF93B8E0.toInt(),
            bridge = 0xFF56B4FF.toInt(),
            brassPin = 0xFFF3A738.toInt(),
            satisfiedFill = 0xFF118B6E.toInt(),
            satisfiedRim = 0xFF42DFB7.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFFF666B.toInt(),
            errorFill = 0xFF421922.toInt(),
            primaryButton = 0xFF2375D8.toInt(),
            primaryButtonEnd = 0xFF1653A3.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFE65345.toInt(),
            islandShadow = 0x66040D1B,
            rippleTint = 0x3356B4FF,
            isDark = true
        )

        /** Chapter 5 — Sakura Dawn: Morning Blossom Washi Rose & Deep Plum Ink */
        val SAKURA_DAWN = ThemePalette(
            theme = PaperTheme.SAKURA_DAWN,
            canvas = 0xFFF6DDE5.toInt(),
            gridLine = 0xFFE3B8C7.toInt(),
            surfaceTile = 0xFFFFF8FA.toInt(),
            surfaceSubtle = 0xFFEDCCD7.toInt(),
            rim = 0xFF581D36.toInt(),
            numeral = 0xFF3A1022.toInt(),
            mutedText = 0xFF7B445A.toInt(),
            bridge = 0xFF942D56.toInt(),
            brassPin = 0xFFCE8418.toInt(),
            satisfiedFill = 0xFF147C5E.toInt(),
            satisfiedRim = 0xFF0C5A43.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFC92434.toInt(),
            errorFill = 0xFFFEE6E9.toInt(),
            primaryButton = 0xFF84254B.toInt(),
            primaryButtonEnd = 0xFF5C1733.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFC2323D.toInt(),
            islandShadow = 0x2E4A162C,
            rippleTint = 0x2684254B,
            isDark = false
        )

        /** Chapter 6 — Midnight Observatory: Deep Celestial Obsidian & Starlight Brass */
        val DEEP_HARBOR = ThemePalette(
            theme = PaperTheme.DEEP_HARBOR,
            canvas = 0xFF0B1220.toInt(),
            gridLine = 0xFF1C2C46.toInt(),
            surfaceTile = 0xFF142036.toInt(),
            surfaceSubtle = 0xFF0F192B.toInt(),
            rim = 0xFF7EA2CE.toInt(),
            numeral = 0xFFF3F7FF.toInt(),
            mutedText = 0xFF90A9C9.toInt(),
            bridge = 0xFF6DB6FF.toInt(),
            brassPin = 0xFFF4B93F.toInt(),
            satisfiedFill = 0xFF128C67.toInt(),
            satisfiedRim = 0xFF3CE2B0.toInt(),
            satisfiedNumeral = 0xFFFFFFFF.toInt(),
            errorCrimson = 0xFFFF666B.toInt(),
            errorFill = 0xFF3D1720.toInt(),
            primaryButton = 0xFF2B68D6.toInt(),
            primaryButtonEnd = 0xFF1C479E.toInt(),
            onPrimaryButton = 0xFFF7FAFF.toInt(),
            stampVermilion = 0xFFE65446.toInt(),
            islandShadow = 0x6E030710,
            rippleTint = 0x336DB6FF,
            isDark = true
        )

        fun forTheme(theme: PaperTheme): ThemePalette = when (theme) {
            PaperTheme.PORCELAIN_INDIGO -> PORCELAIN_INDIGO
            PaperTheme.BAMBOO_MIST -> BAMBOO_MIST
            PaperTheme.SUNLIT_CEDAR -> SUNLIT_CEDAR
            PaperTheme.ALPINE_BLUEPRINT -> ALPINE_BLUEPRINT
            PaperTheme.SAKURA_DAWN -> SAKURA_DAWN
            PaperTheme.DEEP_HARBOR -> DEEP_HARBOR
        }

        fun forSeason(season: ChapterSeason): ThemePalette = forTheme(season.theme)

        fun seasonTitle(context: Context, season: ChapterSeason): String = when (season) {
            ChapterSeason.KYOTO_HARBOR -> context.getString(R.string.kake_season_kyoto)
            ChapterSeason.BAMBOO_MIST -> context.getString(R.string.kake_season_bamboo)
            ChapterSeason.AMBER_LANTERN -> context.getString(R.string.kake_season_amber)
            ChapterSeason.ALPINE_BLUEPRINT -> context.getString(R.string.kake_season_alpine)
            ChapterSeason.SAKURA_DAWN -> context.getString(R.string.kake_season_sakura)
            ChapterSeason.MIDNIGHT_OBSERVATORY -> context.getString(R.string.kake_season_midnight)
        }

        fun seasonSubtitle(context: Context, season: ChapterSeason): String = when (season) {
            ChapterSeason.KYOTO_HARBOR -> context.getString(R.string.kake_season_kyoto_sub)
            ChapterSeason.BAMBOO_MIST -> context.getString(R.string.kake_season_bamboo_sub)
            ChapterSeason.AMBER_LANTERN -> context.getString(R.string.kake_season_amber_sub)
            ChapterSeason.ALPINE_BLUEPRINT -> context.getString(R.string.kake_season_alpine_sub)
            ChapterSeason.SAKURA_DAWN -> context.getString(R.string.kake_season_sakura_sub)
            ChapterSeason.MIDNIGHT_OBSERVATORY -> context.getString(R.string.kake_season_midnight_sub)
        }

        fun formatElapsed(seconds: Int): String {
            val safe = seconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return String.format(Locale.US, "%d:%02d", mins, secs)
        }

        fun difficultyLabel(context: Context, difficulty: Difficulty): String = when (difficulty) {
            Difficulty.ZEN -> context.getString(R.string.kake_diff_zen)
            Difficulty.CALM -> context.getString(R.string.kake_diff_calm)
            Difficulty.CRAFT -> context.getString(R.string.kake_diff_craft)
            Difficulty.DEEP -> context.getString(R.string.kake_diff_deep)
            Difficulty.MASTER -> context.getString(R.string.kake_diff_master)
        }

        fun applySavedLocaleIfNeeded(languageTag: String) {
            val desired = if (languageTag.isBlank()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(languageTag)
            }
            val current = AppCompatDelegate.getApplicationLocales()
            if (current.toLanguageTags() != desired.toLanguageTags()) {
                AppCompatDelegate.setApplicationLocales(desired)
            }
        }

        @ColorInt
        fun withAlpha(@ColorInt color: Int, alpha: Int): Int {
            return (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
        }
    }
}
