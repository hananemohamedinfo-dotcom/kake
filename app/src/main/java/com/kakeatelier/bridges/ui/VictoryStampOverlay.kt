package com.kakeatelier.bridges.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.databinding.SheetVictoryBinding
import java.util.Locale
import kotlin.math.min

/**
 * Tactile Japanese hanko studio seal animation stamped directly onto the solved drafting board.
 */
class VictoryStampOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var stampLabel: String = context.getString(R.string.kake_stamp_solved)
    private var stampProgress: Float = 0f
    private var ringProgress: Float = 0f
    private var stampAnimator: ValueAnimator? = null
    private var ringAnimator: ValueAnimator? = null
    private var settledRunnable: Runnable? = null

    private val density = resources.displayMetrics.density
    private val outerRect = RectF()
    private val innerRect = RectF()

    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sealFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sealStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sealInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sealBrassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val shockwavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val brandTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.14f
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        applyPalette(palette)
    }

    fun applyPalette(newPalette: ThemePalette) {
        palette = newPalette
        veilPaint.color = ThemePalette.withAlpha(newPalette.canvas, 70)
        sealFillPaint.color = ThemePalette.withAlpha(newPalette.surfaceTile, 240)
        sealStrokePaint.color = newPalette.stampVermilion
        sealInnerPaint.color = ThemePalette.withAlpha(newPalette.stampVermilion, 175)
        sealBrassPaint.color = newPalette.brassPin
        shockwavePaint.color = newPalette.stampVermilion
        brandTextPaint.color = newPalette.stampVermilion
        subTextPaint.color = newPalette.stampVermilion
        invalidate()
    }

    fun playStamp(onSettled: () -> Unit) {
        cancelAnimations()
        stampLabel = context.getString(R.string.kake_stamp_solved)
        visibility = VISIBLE
        stampProgress = 0f
        ringProgress = 0f

        stampAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380L
            interpolator = OvershootInterpolator(1.35f)
            addUpdateListener {
                stampProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        ringAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 120L
            duration = 520L
            addUpdateListener {
                ringProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        val runnable = Runnable { onSettled() }
        settledRunnable = runnable
        postDelayed(runnable, 760L)
    }

    fun hideStamp() {
        cancelAnimations()
        visibility = GONE
        stampProgress = 0f
        ringProgress = 0f
    }

    private fun cancelAnimations() {
        stampAnimator?.cancel()
        ringAnimator?.cancel()
        settledRunnable?.let { removeCallbacks(it) }
        settledRunnable = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE || width <= 0 || height <= 0) return

        val clampedAlpha = stampProgress.coerceIn(0f, 1f)
        veilPaint.alpha = (clampedAlpha * 56f).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veilPaint)

        val sealSize = min(width, height).coerceAtMost((116f * density).toInt()).toFloat() * 0.84f
        val half = sealSize * 0.5f
        val margin = 24f * density
        val cx = width - margin - half
        val cy = height - margin - half

        // Expanding subtle vermilion ink impression shockwave
        if (ringProgress > 0f && ringProgress < 1f) {
            val waveR = half * (1.02f + ringProgress * 0.65f)
            shockwavePaint.alpha = ((1f - ringProgress) * 140f).toInt().coerceIn(0, 255)
            shockwavePaint.strokeWidth = 2.2f * density * (1f - ringProgress * 0.5f)
            canvas.drawCircle(cx, cy, waveR, shockwavePaint)
        }

        // Physical stamp drop scale (1.65f down to 1.0f)
        val dropScale = 1.65f - 0.65f * stampProgress
        canvas.withTranslation(cx, cy) {
            rotate(-7.5f)
            scale(dropScale, dropScale)

            val alphaInt = (clampedAlpha * 255f).toInt().coerceIn(0, 255)
            sealFillPaint.alpha = (clampedAlpha * 238f).toInt().coerceIn(0, 255)
            sealStrokePaint.alpha = alphaInt
            sealInnerPaint.alpha = (clampedAlpha * 180f).toInt().coerceIn(0, 255)
            sealBrassPaint.alpha = alphaInt
            brandTextPaint.alpha = alphaInt
            subTextPaint.alpha = alphaInt

            val cornerR = 8f * density
            outerRect.set(-half, -half, half, half)
            val inset = 5.5f * density
            innerRect.set(-half + inset, -half + inset, half - inset, half - inset)

            drawRoundRect(outerRect, cornerR, cornerR, sealFillPaint)
            sealStrokePaint.strokeWidth = 2.6f * density
            drawRoundRect(outerRect, cornerR, cornerR, sealStrokePaint)

            sealInnerPaint.strokeWidth = 1.1f * density
            drawRoundRect(innerRect, cornerR * 0.6f, cornerR * 0.6f, sealInnerPaint)

            // Geometric twin bridge emblem inside top of seal
            val barY1 = -half * 0.44f
            val barY2 = -half * 0.30f
            val barHalfW = half * 0.36f
            sealStrokePaint.strokeWidth = 1.9f * density
            drawLine(-barHalfW, barY1, barHalfW, barY1, sealStrokePaint)
            drawLine(-barHalfW, barY2, barHalfW, barY2, sealStrokePaint)
            val pinR = 2.2f * density
            drawCircle(-barHalfW - pinR * 1.4f, (barY1 + barY2) * 0.5f, pinR, sealBrassPaint)
            drawCircle(barHalfW + pinR * 1.4f, (barY1 + barY2) * 0.5f, pinR, sealBrassPaint)

            // KAKÉ mark
            brandTextPaint.textSize = (sealSize * 0.18f).coerceIn(13f * density, 20f * density)
            drawText(context.getString(R.string.app_name), 0f, half * 0.12f, brandTextPaint)

            // Localized "Solved" / "済" / "مكتمل"
            subTextPaint.textSize = (sealSize * 0.15f).coerceIn(11f * density, 16f * density)
            drawText(stampLabel, 0f, half * 0.56f, subTextPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAnimations()
    }
}

/**
 * Clean celebratory bottom sheet displayed calmly after the hanko seal settles.
 */
object VictorySummarySheet {

    data class SummaryData(
        val puzzleLabel: String,
        val elapsedSeconds: Int,
        val hintsUsed: Int,
        val isDaily: Boolean,
        val streakDays: Int,
        val bestSeconds: Int?
    )

    fun show(
        context: Context,
        palette: ThemePalette,
        data: SummaryData,
        onNextOrDone: () -> Unit,
        onOpenArchive: () -> Unit
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_KakeBridges_BottomSheetDialog)
        val binding = SheetVictoryBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)

        val density = context.resources.displayMetrics.density
        binding.victorySheetRoot.setBackgroundColor(palette.surfaceTile)
        binding.victoryHandle.background = GradientDrawable().apply {
            setColor(palette.gridLine)
            cornerRadius = 2f * density
        }

        binding.tvVictoryTitle.setTextColor(palette.numeral)
        binding.tvVictorySubtitle.setTextColor(palette.mutedText)
        binding.tvVictorySubtitle.text = data.puzzleLabel

        binding.victoryMetricsBar.background = palette.hairlineSurface(
            context,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.victoryMetricDivider1.setBackgroundColor(palette.gridLine)
        binding.victoryMetricDivider2.setBackgroundColor(palette.gridLine)

        binding.tvMetricTimeValue.setTextColor(palette.numeral)
        binding.tvMetricTimeLabel.setTextColor(palette.mutedText)
        val formattedTime = ThemePalette.formatElapsed(data.elapsedSeconds)
        binding.tvMetricTimeValue.text = formattedTime

        binding.tvMetricHintsValue.setTextColor(palette.numeral)
        binding.tvMetricHintsLabel.setTextColor(palette.mutedText)
        binding.tvMetricHintsValue.text = String.format(Locale.getDefault(), "%d", data.hintsUsed)

        binding.tvMetricThirdValue.setTextColor(palette.satisfiedRim)
        binding.tvMetricThirdLabel.setTextColor(palette.mutedText)
        if (data.isDaily) {
            binding.tvMetricThirdLabel.setText(R.string.kake_victory_metric_streak)
            binding.tvMetricThirdValue.text = String.format(Locale.getDefault(), "%d", data.streakDays)
        } else {
            binding.tvMetricThirdLabel.setText(R.string.kake_victory_metric_best)
            binding.tvMetricThirdValue.text = data.bestSeconds?.let {
                ThemePalette.formatElapsed(it)
            } ?: formattedTime
        }

        binding.btnVictoryNext.setText(
            if (data.isDaily) R.string.kake_victory_done else R.string.kake_victory_next_puzzle
        )
        binding.btnVictoryNext.setTextColor(palette.onPrimaryButton)
        binding.btnVictoryNext.background = palette.interactiveSurface(
            context,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 6f,
            strokeWidthDp = 0f
        )

        val secondaryBg = palette.interactiveSurface(
            context,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.btnVictoryShare.background = secondaryBg
        binding.tvVictoryShare.setTextColor(palette.numeral)
        binding.ivVictoryShare.setColorFilter(palette.numeral)

        val secondaryBg2 = palette.interactiveSurface(
            context,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.btnVictoryArchive.background = secondaryBg2
        binding.tvVictoryArchive.setTextColor(palette.numeral)
        binding.ivVictoryArchive.setColorFilter(palette.numeral)

        binding.btnVictoryNext.setOnClickListener {
            dialog.dismiss()
            onNextOrDone()
        }

        binding.btnVictoryShare.setOnClickListener {
            val shareText = context.getString(
                R.string.kake_share_template,
                data.puzzleLabel,
                formattedTime,
                data.hintsUsed
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.kake_share_chooser))
            )
        }

        binding.btnVictoryArchive.setOnClickListener {
            dialog.dismiss()
            onOpenArchive()
        }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(ColorUtils.setAlphaComponent(palette.surfaceTile, 255))
        }
        dialog.show()
        return dialog
    }
}
