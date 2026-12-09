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
 * Hand-crafted Studio Color Palettes for KAKÉ's 6 Chapter Worlds.
 * Every surface, hairline, ceramic glaze, brass pin, and numeral is tuned for WCAG-AA/AAA legibility.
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
    @ColorInt val errorCrimson: Int,
    @ColorInt val errorFill: Int,
    @ColorInt val primaryButton: Int,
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
        /** Season 1 — Kyoto Harbor: Maritime Porcelain & Aizome Indigo */
        val PORCELAIN_INDIGO = ThemePalette(
            theme = PaperTheme.PORCELAIN_INDIGO,
            canvas = 0xFFF2F5F8.toInt(),
            gridLine = 0xFFDCE4EC.toInt(),
            surfaceTile = 0xFFFFFFFF.toInt(),
            surfaceSubtle = 0xFFE8EEF4.toInt(),
            rim = 0xFF183153.toInt(),
            numeral = 0xFF13263E.toInt(),
            mutedText = 0xFF526780.toInt(),
            bridge = 0xFF1D4E89.toInt(),
            brassPin = 0xFFB5822A.toInt(),
            satisfiedFill = 0xFFE3F1EC.toInt(),
            satisfiedRim = 0xFF1D6F5A.toInt(),
            errorCrimson = 0xFFB8292F.toInt(),
            errorFill = 0xFFFCECED.toInt(),
            primaryButton = 0xFF163C6B.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFB83227.toInt(),
            islandShadow = 0x24183153,
            rippleTint = 0x1E183153,
            isDark = false
        )

        /** Season 2 — Bamboo Mist: Celadon Washi & Forest Pine */
        val BAMBOO_MIST = ThemePalette(
            theme = PaperTheme.BAMBOO_MIST,
            canvas = 0xFFEDF3EE.toInt(),
            gridLine = 0xFFD5E2D8.toInt(),
            surfaceTile = 0xFFFCFDFB.toInt(),
            surfaceSubtle = 0xFFE2ECE4.toInt(),
            rim = 0xFF1E4335.toInt(),
            numeral = 0xFF163328.toInt(),
            mutedText = 0xFF4B695C.toInt(),
            bridge = 0xFF235D47.toInt(),
            brassPin = 0xFFB58228.toInt(),
            satisfiedFill = 0xFFD8EEE3.toInt(),
            satisfiedRim = 0xFF186B4E.toInt(),
            errorCrimson = 0xFFB82D32.toInt(),
            errorFill = 0xFFFCECED.toInt(),
            primaryButton = 0xFF1D4D3B.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFB5352A.toInt(),
            islandShadow = 0x241E4335,
            rippleTint = 0x1F1E4335,
            isDark = false
        )

        /** Season 3 — Amber Lantern: Sunlit Hinoki Cedar & Warm Brass */
        val SUNLIT_CEDAR = ThemePalette(
            theme = PaperTheme.SUNLIT_CEDAR,
            canvas = 0xFFEAE1D0.toInt(),
            gridLine = 0xFFD8CCB6.toInt(),
            surfaceTile = 0xFFFAF6EE.toInt(),
            surfaceSubtle = 0xFFE2D7C3.toInt(),
            rim = 0xFF3B3126.toInt(),
            numeral = 0xFF2A241E.toInt(),
            mutedText = 0xFF6D6050.toInt(),
            bridge = 0xFF4A3B2B.toInt(),
            brassPin = 0xFF9B6B1E.toInt(),
            satisfiedFill = 0xFFDCE8DD.toInt(),
            satisfiedRim = 0xFF3B6E4C.toInt(),
            errorCrimson = 0xFFB5302D.toInt(),
            errorFill = 0xFFF5E2DF.toInt(),
            primaryButton = 0xFF3B3126.toInt(),
            onPrimaryButton = 0xFFFAF6EE.toInt(),
            stampVermilion = 0xFFA63429.toInt(),
            islandShadow = 0x263B3126,
            rippleTint = 0x1F3B3126,
            isDark = false
        )

        /** Season 4 — Alpine Blueprint: Cyanotype Drafting Vellum & Copper */
        val ALPINE_BLUEPRINT = ThemePalette(
            theme = PaperTheme.ALPINE_BLUEPRINT,
            canvas = 0xFFEBF1F8.toInt(),
            gridLine = 0xFFD0DEEE.toInt(),
            surfaceTile = 0xFFFBFDFF.toInt(),
            surfaceSubtle = 0xFFDFE9F4.toInt(),
            rim = 0xFF1B3C63.toInt(),
            numeral = 0xFF122A47.toInt(),
            mutedText = 0xFF496584.toInt(),
            bridge = 0xFF1C5494.toInt(),
            brassPin = 0xFFC07B29.toInt(),
            satisfiedFill = 0xFFDDF0EC.toInt(),
            satisfiedRim = 0xFF176D61.toInt(),
            errorCrimson = 0xFFBA2A32.toInt(),
            errorFill = 0xFFFCEBEE.toInt(),
            primaryButton = 0xFF174478.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFB83329.toInt(),
            islandShadow = 0x241B3C63,
            rippleTint = 0x1E1B3C63,
            isDark = false
        )

        /** Season 5 — Sakura Dawn: Morning Blossom Washi & Deep Plum Ink */
        val SAKURA_DAWN = ThemePalette(
            theme = PaperTheme.SAKURA_DAWN,
            canvas = 0xFFF7EFF1.toInt(),
            gridLine = 0xFFE6D4D9.toInt(),
            surfaceTile = 0xFFFFFDFD.toInt(),
            surfaceSubtle = 0xFFEFE3E6.toInt(),
            rim = 0xFF4D2A38.toInt(),
            numeral = 0xFF341B25.toInt(),
            mutedText = 0xFF735460.toInt(),
            bridge = 0xFF7A3850.toInt(),
            brassPin = 0xFFB58028.toInt(),
            satisfiedFill = 0xFFE1EFE8.toInt(),
            satisfiedRim = 0xFF276B51.toInt(),
            errorCrimson = 0xFFBD2834.toInt(),
            errorFill = 0xFFFDEBED.toInt(),
            primaryButton = 0xFF642D42.toInt(),
            onPrimaryButton = 0xFFFFFFFF.toInt(),
            stampVermilion = 0xFFB33238.toInt(),
            islandShadow = 0x244D2A38,
            rippleTint = 0x1F4D2A38,
            isDark = false
        )

        /** Season 6 — Midnight Observatory: Deep Pelagic Indigo & Starlight Brass */
        val DEEP_HARBOR = ThemePalette(
            theme = PaperTheme.DEEP_HARBOR,
            canvas = 0xFF0F1722.toInt(),
            gridLine = 0xFF1C2A3B.toInt(),
            surfaceTile = 0xFF172231.toInt(),
            surfaceSubtle = 0xFF131D2B.toInt(),
            rim = 0xFF6889B0.toInt(),
            numeral = 0xFFEFF4F8.toInt(),
            mutedText = 0xFF8DA2BC.toInt(),
            bridge = 0xFF8CB8E8.toInt(),
            brassPin = 0xFFD9A441.toInt(),
            satisfiedFill = 0xFF15372E.toInt(),
            satisfiedRim = 0xFF38A387.toInt(),
            errorCrimson = 0xFFE05A5F.toInt(),
            errorFill = 0xFF31191D.toInt(),
            primaryButton = 0xFF2A5C99.toInt(),
            onPrimaryButton = 0xFFF4F8FC.toInt(),
            stampVermilion = 0xFFD94F44.toInt(),
            islandShadow = 0x5505090F,
            rippleTint = 0x2B8CB8E8,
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
