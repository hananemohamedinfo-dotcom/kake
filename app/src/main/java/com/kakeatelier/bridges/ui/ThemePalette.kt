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
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.PaperTheme
import java.util.Locale

/**
 * Hand-crafted Maritime Porcelain & Aizome Drafting Board color tokens.
 * Zero generic dark/neon defaults; every surface, hairline, island glaze, and brass pin is intentional.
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

        fun forTheme(theme: PaperTheme): ThemePalette = when (theme) {
            PaperTheme.PORCELAIN_INDIGO -> PORCELAIN_INDIGO
            PaperTheme.DEEP_HARBOR -> DEEP_HARBOR
            PaperTheme.SUNLIT_CEDAR -> SUNLIT_CEDAR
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
