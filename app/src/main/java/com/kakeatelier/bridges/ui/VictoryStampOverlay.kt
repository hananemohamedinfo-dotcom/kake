package com.kakeatelier.bridges.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.databinding.SheetVictoryBinding
import com.kakeatelier.bridges.databinding.ViewVictoryCelebrationBinding
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Native Android ViewGroup celebratory overlay combining a lightweight 60 FPS confetti canvas
 * behind a rock-solid native XML celebration card (congratulations headline, 3 sequentially
 * animated golden stars, "+XX points" reward badge, and speed feedback).
 *
 * Using native Android TextViews + GradientDrawable eliminates GPU/Canvas text clipping across
 * all Android versions (including Android 16 / HyperOS 3.0 / Mali-G52) and guarantees crisp RTL
 * Arabic typography.
 */
class VictoryStampOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val confettiLayer: ConfettiBurstView
    private val cardBinding: ViewVictoryCelebrationBinding
    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var settledRunnable: Runnable? = null
    private var onCompleteCallback: (() -> Unit)? = null
    private var canTapDismiss: Boolean = false

    init {
        confettiLayer = ConfettiBurstView(context)
        addView(
            confettiLayer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        cardBinding = ViewVictoryCelebrationBinding.inflate(LayoutInflater.from(context), this, true)
        cardBinding.celebrationScrim.setOnClickListener {
            if (canTapDismiss) {
                val cb = onCompleteCallback
                onCompleteCallback = null
                settledRunnable?.let { removeCallbacks(it) }
                settledRunnable = null
                cb?.invoke()
            }
        }
        applyPalette(palette)
    }

    fun applyPalette(newPalette: ThemePalette) {
        palette = newPalette
        cardBinding.celebrationCard.background = newPalette.gradientSurface(
            context = context,
            startColor = newPalette.primaryButton,
            endColor = newPalette.primaryButtonEnd,
            strokeColor = GOLD_BRIGHT,
            cornerRadiusDp = 22f,
            strokeWidthDp = 2.4f
        )
        cardBinding.tvCelebrationPoints.background = newPalette.hairlineSurface(
            context = context,
            fillColor = GOLD_BRIGHT,
            strokeColor = 0xFFFFF8DC.toInt(),
            cornerRadiusDp = 999f,
            strokeWidthDp = 1.2f
        )
        cardBinding.tvCelebrationPoints.setTextColor(0xFF0E2340.toInt())
    }

    /** Lightweight celebration used on interactive Tutorial completion. */
    fun playStamp(onSettled: () -> Unit) {
        playCelebration(
            headline = context.getString(R.string.kake_stamp_solved),
            stars = 3,
            pointsBadgeText = context.getString(R.string.kake_celebration_mastered_badge),
            timeNoteText = "",
            onComplete = onSettled
        )
    }

    /**
     * Plays the full native studio celebration:
     * - 60 vibrant confetti particles exploding behind the card
     * - Spring-animated congratulation banner with level headline
     * - Sequential 1..3 golden star pop-in
     * - Glowing "+10 / +20 / +30 points" reward badge & time target note
     */
    fun playCelebration(
        headline: String,
        stars: Int = 3,
        pointsBadgeText: String = "",
        timeNoteText: String = "",
        onComplete: (() -> Unit)? = null
    ) {
        cancelTimersAndAnims()
        alpha = 1f
        visibility = VISIBLE
        canTapDismiss = false
        onCompleteCallback = onComplete

        val clampedStars = stars.coerceIn(1, 3)
        cardBinding.tvCelebrationHeadline.text = headline.ifBlank {
            context.getString(R.string.kake_stamp_solved)
        }

        if (pointsBadgeText.isNotBlank()) {
            cardBinding.tvCelebrationPoints.text = pointsBadgeText
            cardBinding.tvCelebrationPoints.visibility = VISIBLE
        } else {
            cardBinding.tvCelebrationPoints.visibility = GONE
        }

        if (timeNoteText.isNotBlank()) {
            cardBinding.tvCelebrationTimeNote.text = timeNoteText
            cardBinding.tvCelebrationTimeNote.visibility = VISIBLE
        } else {
            cardBinding.tvCelebrationTimeNote.visibility = GONE
        }

        // Prepare scrim & card entrance animation
        cardBinding.celebrationScrim.alpha = 0f
        cardBinding.celebrationScrim.animate()
            .alpha(1f)
            .setDuration(220L)
            .start()

        cardBinding.celebrationCard.alpha = 0f
        cardBinding.celebrationCard.scaleX = 0.78f
        cardBinding.celebrationCard.scaleY = 0.78f
        cardBinding.celebrationCard.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(360L)
            .setInterpolator(OvershootInterpolator(1.25f))
            .start()

        // Animate 1..3 stars sequentially
        val starViews = listOf(
            cardBinding.tvCelebrationStar1,
            cardBinding.tvCelebrationStar2,
            cardBinding.tvCelebrationStar3
        )
        starViews.forEachIndexed { idx, starView ->
            starView.animate().cancel()
            val earned = idx < clampedStars
            if (earned) {
                starView.text = "★"
                starView.setTextColor(GOLD_BRIGHT)
                starView.alpha = 0f
                starView.scaleX = 0.25f
                starView.scaleY = 0.25f
                starView.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(180L + idx * 140L)
                    .setDuration(320L)
                    .setInterpolator(OvershootInterpolator(1.8f))
                    .start()
            } else {
                starView.text = "☆"
                starView.setTextColor(0x66FFFFFF)
                starView.alpha = 0.75f
                starView.scaleX = 1f
                starView.scaleY = 1f
            }
        }

        // Points badge subtle pop
        if (cardBinding.tvCelebrationPoints.visibility == VISIBLE) {
            cardBinding.tvCelebrationPoints.alpha = 0f
            cardBinding.tvCelebrationPoints.scaleX = 0.8f
            cardBinding.tvCelebrationPoints.scaleY = 0.8f
            cardBinding.tvCelebrationPoints.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(320L)
                .setDuration(280L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        }

        confettiLayer.startBurst(System.nanoTime() xor headline.hashCode().toLong())

        postDelayed({ canTapDismiss = true }, 400L)

        if (onComplete != null) {
            val runnable = Runnable {
                val cb = onCompleteCallback
                onCompleteCallback = null
                cb?.invoke()
            }
            settledRunnable = runnable
            postDelayed(runnable, CELEBRATION_CALLBACK_MS)
        }
    }

    fun fadeOutAndHide() {
        settledRunnable?.let { removeCallbacks(it) }
        settledRunnable = null
        onCompleteCallback = null
        if (visibility != VISIBLE) {
            hideStamp()
            return
        }
        animate()
            .alpha(0f)
            .setDuration(190L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { hideStamp() }
            .start()
    }

    fun hideStamp() {
        cancelTimersAndAnims()
        confettiLayer.stop()
        alpha = 1f
        visibility = GONE
    }

    private fun cancelTimersAndAnims() {
        animate().cancel()
        cardBinding.celebrationScrim.animate().cancel()
        cardBinding.celebrationCard.animate().cancel()
        cardBinding.tvCelebrationPoints.animate().cancel()
        cardBinding.tvCelebrationStar1.animate().cancel()
        cardBinding.tvCelebrationStar2.animate().cancel()
        cardBinding.tvCelebrationStar3.animate().cancel()
        settledRunnable?.let { removeCallbacks(it) }
        settledRunnable = null
        onCompleteCallback = null
        canTapDismiss = false
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelTimersAndAnims()
        confettiLayer.stop()
    }

    companion object {
        private const val CELEBRATION_CALLBACK_MS = 1480L
        private const val GOLD_BRIGHT = 0xFFF7C948.toInt()
    }
}

/**
 * Lightweight confetti burst canvas rendered strictly behind the native celebration card.
 */
private class ConfettiBurstView(context: Context) : View(context) {

    private class Particle {
        var angleRad = 0f
        var speedPx = 0f
        var sizePx = 0f
        var spinDeg = 0f
        var initRot = 0f
        var flutterAmp = 0f
        var flutterFreq = 0f
        var flutterPhase = 0f
        var colorIdx = 0
        var gravityScale = 1f
        var delaySec = 0f
    }

    private val density = resources.displayMetrics.density
    private val particles = Array(54) { Particle() }
    private val colors = intArrayOf(
        0xFFF7C948.toInt(),
        0xFF28D898.toInt(),
        0xFF56B8FF.toInt(),
        0xFFFF615C.toInt(),
        0xFFFFF7E0.toInt()
    )
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()
    private var elapsedSec = 0f
    private var animator: ValueAnimator? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun startBurst(seed: Long) {
        stop()
        var s = seed xor -0x61C8864680B583EBL
        fun nextUnit(): Float {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 40).toInt() and 0xFFFFFF) / 16777216f
        }
        for (i in particles.indices) {
            val p = particles[i]
            val deg = -170f + (160f * i / (particles.size - 1)) + (nextUnit() - 0.5f) * 24f
            p.angleRad = (deg * PI / 180.0).toFloat()
            p.speedPx = (180f + nextUnit() * 280f) * density
            p.sizePx = (5f + nextUnit() * 5.5f) * density
            p.spinDeg = (if (nextUnit() > 0.5f) 1f else -1f) * (150f + nextUnit() * 260f)
            p.initRot = nextUnit() * 360f
            p.flutterAmp = (6f + nextUnit() * 14f) * density
            p.flutterFreq = 4.5f + nextUnit() * 4.5f
            p.flutterPhase = nextUnit() * (2f * PI.toFloat())
            p.colorIdx = i % colors.size
            p.gravityScale = 0.75f + nextUnit() * 0.45f
            p.delaySec = nextUnit() * 0.12f
        }
        elapsedSec = 0f
        animator = ValueAnimator.ofFloat(0f, 1.65f).apply {
            duration = 1650L
            interpolator = LinearInterpolator()
            addUpdateListener {
                elapsedSec = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
        elapsedSec = 0f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (animator == null || width <= 0 || height <= 0) return
        val cx = width * 0.5f
        val cy = height * 0.42f
        val gravity = 490f * density
        val drag = 1.6f

        for (p in particles) {
            val pt = elapsedSec - p.delaySec
            if (pt <= 0f) continue
            val dragF = (1f - exp((-drag * pt).toDouble()).toFloat()) / drag
            val px = cx + cos(p.angleRad) * p.speedPx * dragF +
                sin(pt * p.flutterFreq + p.flutterPhase) * p.flutterAmp * pt.coerceAtMost(0.9f)
            val py = cy + sin(p.angleRad) * p.speedPx * dragF +
                0.5f * gravity * p.gravityScale * pt * pt

            val fadeIn = (pt / 0.08f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((pt - 0.95f) / 0.65f)).coerceIn(0f, 1f)
            val alpha = (fadeIn * fadeOut * 245f).toInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            paint.color = ThemePalette.withAlpha(colors[p.colorIdx], alpha)
            val half = p.sizePx * 0.5f
            val tumble = 0.4f + 0.6f * abs(cos(pt * 5f + p.flutterPhase))

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(p.initRot + p.spinDeg * pt)
            canvas.scale(1f, tumble)
            rect.set(-half, -half * 0.45f, half, half * 0.45f)
            canvas.drawRoundRect(rect, 1.5f * density, 1.5f * density, paint)
            canvas.restore()
        }
    }
}

/**
 * Clean celebratory bottom sheet displayed calmly after the studio celebration card settles.
 * Displays earned stars, points gained, speed thresholds, replay button (when < 3★),
 * and any chapter points gate requirement clearly.
 */
object VictorySummarySheet {

    data class SummaryData(
        val puzzleLabel: String,
        val elapsedSeconds: Int,
        val hintsUsed: Int,
        val isDaily: Boolean,
        val streakDays: Int,
        val bestSeconds: Int?,
        val stars: Int = 3,
        val pointsPillText: String = "",
        val speedGoalText: String = "",
        val chapterGateMessage: String = "",
        val showReplayButton: Boolean = false,
        val primaryCtaOverride: String? = null
    )

    fun show(
        context: Context,
        palette: ThemePalette,
        data: SummaryData,
        onNextOrDone: () -> Unit,
        onReplay: (() -> Unit)? = null,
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

        val clampedStars = data.stars.coerceIn(1, 3)
        binding.tvVictoryStars.text = "★".repeat(clampedStars) + "☆".repeat(3 - clampedStars)
        binding.tvVictoryStars.setTextColor(palette.brassPin)

        if (data.pointsPillText.isNotBlank()) {
            binding.tvVictoryPointsPill.visibility = View.VISIBLE
            binding.tvVictoryPointsPill.text = data.pointsPillText
            binding.tvVictoryPointsPill.setTextColor(palette.satisfiedNumeral)
            binding.tvVictoryPointsPill.background = palette.hairlineSurface(
                context = context,
                fillColor = palette.satisfiedFill,
                strokeColor = palette.satisfiedRim,
                cornerRadiusDp = 999f,
                strokeWidthDp = 1f
            )
        } else {
            binding.tvVictoryPointsPill.visibility = View.GONE
        }

        binding.tvVictoryTitle.setTextColor(palette.numeral)
        binding.tvVictorySubtitle.setTextColor(palette.mutedText)
        binding.tvVictorySubtitle.text = data.puzzleLabel

        binding.victoryMetricsBar.background = palette.hairlineSurface(
            context,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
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

        if (data.speedGoalText.isNotBlank()) {
            binding.tvVictorySpeedGoal.visibility = View.VISIBLE
            binding.tvVictorySpeedGoal.text = data.speedGoalText
            binding.tvVictorySpeedGoal.setTextColor(palette.mutedText)
        } else {
            binding.tvVictorySpeedGoal.visibility = View.GONE
        }

        if (data.chapterGateMessage.isNotBlank()) {
            binding.tvVictoryChapterGateNote.visibility = View.VISIBLE
            binding.tvVictoryChapterGateNote.text = data.chapterGateMessage
            binding.tvVictoryChapterGateNote.setTextColor(palette.numeral)
            binding.tvVictoryChapterGateNote.background = palette.hairlineSurface(
                context = context,
                fillColor = ThemePalette.withAlpha(palette.brassPin, if (palette.isDark) 42 else 30),
                strokeColor = palette.brassPin,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1.25f
            )
        } else {
            binding.tvVictoryChapterGateNote.visibility = View.GONE
        }

        if (!data.primaryCtaOverride.isNullOrBlank()) {
            binding.btnVictoryNext.text = data.primaryCtaOverride
        } else {
            binding.btnVictoryNext.setText(
                if (data.isDaily) R.string.kake_victory_done else R.string.kake_victory_next_puzzle
            )
        }
        binding.btnVictoryNext.setTextColor(palette.onPrimaryButton)
        binding.btnVictoryNext.background = palette.interactiveGradientSurface(
            context = context,
            startColor = palette.primaryButton,
            endColor = palette.primaryButtonEnd,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 12f,
            strokeWidthDp = 0f
        )

        if (data.showReplayButton && onReplay != null) {
            binding.btnVictoryReplay.visibility = View.VISIBLE
            binding.btnVictoryReplay.setTextColor(palette.brassPin)
            binding.btnVictoryReplay.background = palette.interactiveSurface(
                context = context,
                fillColor = ThemePalette.withAlpha(palette.brassPin, if (palette.isDark) 34 else 22),
                strokeColor = palette.brassPin,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1.25f
            )
            binding.btnVictoryReplay.setOnClickListener {
                dialog.dismiss()
                onReplay()
            }
        } else {
            binding.btnVictoryReplay.visibility = View.GONE
        }

        val secondaryBg = palette.interactiveSurface(
            context,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 10f,
            strokeWidthDp = 1f
        )
        binding.btnVictoryShare.background = secondaryBg
        binding.tvVictoryShare.setTextColor(palette.numeral)
        binding.ivVictoryShare.setColorFilter(palette.numeral)

        val secondaryBg2 = palette.interactiveSurface(
            context,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 10f,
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
