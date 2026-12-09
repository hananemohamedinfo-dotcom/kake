package com.kakeatelier.bridges.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.databinding.SheetVictoryBinding
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Tactile Japanese hanko studio seal & 60 FPS celebratory confetti + Studio Seal Banner
 * with sequential 1..3 star reveal stamped directly onto the solved drafting board.
 */
class VictoryStampOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private class ConfettiParticle {
        var angleRad: Float = 0f
        var speedPx: Float = 0f
        var sizePx: Float = 0f
        var spinDegPerSec: Float = 0f
        var initialRotDeg: Float = 0f
        var flutterAmpPx: Float = 0f
        var flutterFreq: Float = 0f
        var flutterPhase: Float = 0f
        var shapeKind: Int = 0 // 0 = diamond, 1 = petal/oval, 2 = ribbon bar
        var colorSlot: Int = 0 // 0..4 palette slot
        var gravityScale: Float = 1f
        var spawnDelaySec: Float = 0f
    }

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var stampLabel: String = context.getString(R.string.kake_stamp_solved)
    private var celebrationMode: Boolean = false
    private var celebrationHeadline: String = ""
    private var celebrationStars: Int = 3
    private var celebrationElapsedSec: Float = 0f

    private var stampProgress: Float = 0f
    private var ringProgress: Float = 0f
    private var stampAnimator: ValueAnimator? = null
    private var ringAnimator: ValueAnimator? = null
    private var celebrationAnimator: ValueAnimator? = null
    private var settledRunnable: Runnable? = null

    private val density = resources.displayMetrics.density
    private val outerRect = RectF()
    private val innerRect = RectF()
    private val bannerRect = RectF()
    private val bannerInnerRect = RectF()
    private val particleRect = RectF()
    private val starPath = Path()
    private val diamondPath = Path()
    private val bannerOvershoot = OvershootInterpolator(1.32f)
    private val starOvershoot = OvershootInterpolator(1.55f)

    // Pre-allocated 42 geometric confetti/petal particles (zero GC allocations in onDraw)
    private val particles: Array<ConfettiParticle> = Array(PARTICLE_COUNT) { ConfettiParticle() }
    private val particleColors = IntArray(5)

    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sealFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sealShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val starFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val starStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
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
    private val headlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        applyPalette(palette)
        seedParticles(42L)
    }

    fun applyPalette(newPalette: ThemePalette) {
        palette = newPalette
        veilPaint.color = ThemePalette.withAlpha(newPalette.canvas, 70)
        sealFillPaint.color = ThemePalette.withAlpha(newPalette.surfaceTile, 244)
        sealShadowPaint.color = newPalette.islandShadow
        sealStrokePaint.color = newPalette.stampVermilion
        sealInnerPaint.color = ThemePalette.withAlpha(newPalette.stampVermilion, 175)
        sealBrassPaint.color = newPalette.brassPin
        shockwavePaint.color = newPalette.stampVermilion
        brandTextPaint.color = newPalette.stampVermilion
        subTextPaint.color = newPalette.stampVermilion
        headlinePaint.color = newPalette.numeral

        particleColors[0] = newPalette.brassPin
        particleColors[1] = newPalette.satisfiedRim
        particleColors[2] = newPalette.bridge
        particleColors[3] = newPalette.stampVermilion
        particleColors[4] = if (newPalette.isDark) newPalette.numeral else newPalette.rim
        invalidate()
    }

    fun playStamp(onSettled: () -> Unit) {
        cancelAnimations()
        celebrationMode = false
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

    /**
     * Plays a rich 60 FPS celebration overlay:
     * - 42-particle geometric confetti / petal burst with gravity, flutter & fade
     * - Spring-animated Studio Seal Banner displaying [headline]
     * - Sequential spring-animated 1..3 star reveal
     */
    fun playCelebration(
        headline: String,
        stars: Int = 3,
        onComplete: (() -> Unit)? = null
    ) {
        cancelAnimations()
        celebrationMode = true
        celebrationHeadline = headline.ifBlank { context.getString(R.string.kake_stamp_solved) }
        celebrationStars = stars.coerceIn(1, 3)
        celebrationElapsedSec = 0f
        seedParticles(System.nanoTime() xor headline.hashCode().toLong())
        visibility = VISIBLE

        celebrationAnimator = ValueAnimator.ofFloat(0f, CELEBRATION_TOTAL_SEC).apply {
            duration = (CELEBRATION_TOTAL_SEC * 1000f).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                celebrationElapsedSec = anim.animatedValue as Float
                invalidate()
            }
            start()
        }

        if (onComplete != null) {
            val runnable = Runnable { onComplete() }
            settledRunnable = runnable
            postDelayed(runnable, CELEBRATION_CALLBACK_MS)
        }
    }

    fun hideStamp() {
        cancelAnimations()
        visibility = GONE
        celebrationMode = false
        stampProgress = 0f
        ringProgress = 0f
        celebrationElapsedSec = 0f
    }

    private fun cancelAnimations() {
        stampAnimator?.cancel()
        ringAnimator?.cancel()
        celebrationAnimator?.cancel()
        settledRunnable?.let { removeCallbacks(it) }
        settledRunnable = null
    }

    private fun seedParticles(seed: Long) {
        var s = seed xor -0x61C8864680B583EBL
        fun nextUnit(): Float {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 40).toInt() and 0xFFFFFF) / 16777216f
        }

        for (i in 0 until PARTICLE_COUNT) {
            val p = particles[i]
            // Fan burst predominantly upward & outward (-165° to -15°, plus gentle lateral wrap)
            val baseDeg = -165f + (150f * (i.toFloat() / (PARTICLE_COUNT - 1))) + (nextUnit() - 0.5f) * 26f
            p.angleRad = (baseDeg * PI / 180.0).toFloat()
            p.speedPx = (165f + nextUnit() * 255f) * density
            p.sizePx = (4.8f + nextUnit() * 5.4f) * density
            p.spinDegPerSec = (if (nextUnit() > 0.5f) 1f else -1f) * (140f + nextUnit() * 260f)
            p.initialRotDeg = nextUnit() * 360f
            p.flutterAmpPx = (6f + nextUnit() * 14f) * density
            p.flutterFreq = 4.5f + nextUnit() * 4.5f
            p.flutterPhase = nextUnit() * (2f * PI.toFloat())
            p.shapeKind = i % 3
            p.colorSlot = i % 5
            p.gravityScale = 0.78f + nextUnit() * 0.45f
            p.spawnDelaySec = nextUnit() * 0.10f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE || width <= 0 || height <= 0) return

        if (celebrationMode) {
            drawCelebration(canvas)
        } else {
            drawClassicHankoStamp(canvas)
        }
    }

    private fun drawCelebration(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val t = celebrationElapsedSec

        // Soft translucent canvas veil
        val veilT = (t / 0.24f).coerceIn(0f, 1f)
        veilPaint.alpha = (veilT * if (palette.isDark) 130f else 95f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, w, h, veilPaint)

        // 1. 42-particle geometric confetti/petal burst
        val originX = w * 0.5f
        val originY = h * 0.44f
        val gravity = 520f * density
        val drag = 1.65f

        for (i in 0 until PARTICLE_COUNT) {
            val p = particles[i]
            val pt = t - p.spawnDelaySec
            if (pt <= 0f) continue

            // Smooth exponential air drag + gravity + horizontal flutter
            val dragFactor = (1f - kotlin.math.exp((-drag * pt).toDouble()).toFloat()) / drag
            val vx = cos(p.angleRad) * p.speedPx
            val vy = sin(p.angleRad) * p.speedPx
            val flutter = sin(pt * p.flutterFreq + p.flutterPhase) * p.flutterAmpPx * (pt.coerceAtMost(0.9f))
            val px = originX + vx * dragFactor + flutter
            val py = originY + vy * dragFactor + 0.5f * gravity * p.gravityScale * pt * pt

            val fadeIn = (pt / 0.08f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((pt - 0.88f) / 0.65f)).coerceIn(0f, 1f)
            val alpha = (fadeIn * fadeOut * 235f).toInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            particlePaint.color = ThemePalette.withAlpha(particleColors[p.colorSlot], alpha)
            val rot = p.initialRotDeg + p.spinDegPerSec * pt
            val tumble = 0.42f + 0.58f * kotlin.math.abs(cos(pt * 5.2f + p.flutterPhase))
            val half = p.sizePx * 0.5f

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(rot)
            canvas.scale(1f, tumble)
            when (p.shapeKind) {
                0 -> {
                    // Origami diamond
                    diamondPath.reset()
                    diamondPath.moveTo(0f, -half)
                    diamondPath.lineTo(half * 0.72f, 0f)
                    diamondPath.lineTo(0f, half)
                    diamondPath.lineTo(-half * 0.72f, 0f)
                    diamondPath.close()
                    canvas.drawPath(diamondPath, particlePaint)
                }
                1 -> {
                    // Blossom petal oval
                    particleRect.set(-half * 0.55f, -half, half * 0.55f, half)
                    canvas.drawOval(particleRect, particlePaint)
                }
                else -> {
                    // Architectural ribbon bar
                    particleRect.set(-half, -half * 0.36f, half, half * 0.36f)
                    canvas.drawRoundRect(particleRect, 1.5f * density, 1.5f * density, particlePaint)
                }
            }
            canvas.restore()
        }

        // 2. Spring-animated Studio Seal Banner
        val bannerRaw = (t / 0.40f).coerceIn(0f, 1f)
        val bannerScale = bannerOvershoot.getInterpolation(bannerRaw)
        val bannerAlpha = (bannerRaw * 1.4f).coerceIn(0f, 1f)

        val bannerW = min(w - 40f * density, 310f * density)
        val bannerH = 148f * density
        val cx = w * 0.5f
        val cy = h * 0.46f

        // Subtle expanding celebration shockwave behind the banner
        val waveT = ((t - 0.08f) / 0.58f).coerceIn(0f, 1f)
        if (waveT > 0f && waveT < 1f) {
            shockwavePaint.color = ThemePalette.withAlpha(
                palette.brassPin,
                ((1f - waveT) * 145f).toInt().coerceIn(0, 255)
            )
            shockwavePaint.strokeWidth = 2.4f * density * (1f - waveT * 0.45f)
            canvas.drawCircle(cx, cy, bannerW * (0.32f + waveT * 0.34f), shockwavePaint)
        }

        canvas.withTranslation(cx, cy) {
            scale(bannerScale, bannerScale)

            val hw = bannerW * 0.5f
            val hh = bannerH * 0.5f
            val cornerR = 16f * density

            // Soft elevation shadow
            sealShadowPaint.alpha = (bannerAlpha * if (palette.isDark) 130f else 62f).toInt().coerceIn(0, 255)
            bannerRect.set(-hw, -hh + 6f * density, hw, hh + 6f * density)
            drawRoundRect(bannerRect, cornerR, cornerR, sealShadowPaint)

            // Ceramic/parchment banner body
            sealFillPaint.alpha = (bannerAlpha * 246f).toInt().coerceIn(0, 255)
            bannerRect.set(-hw, -hh, hw, hh)
            drawRoundRect(bannerRect, cornerR, cornerR, sealFillPaint)

            // Crisp outer brass-emerald rim & inner drafting hairline
            sealStrokePaint.color = ThemePalette.withAlpha(palette.satisfiedRim, (bannerAlpha * 235f).toInt().coerceIn(0, 255))
            sealStrokePaint.strokeWidth = 2.2f * density
            drawRoundRect(bannerRect, cornerR, cornerR, sealStrokePaint)

            val inset = 6f * density
            bannerInnerRect.set(-hw + inset, -hh + inset, hw - inset, hh - inset)
            sealInnerPaint.color = ThemePalette.withAlpha(palette.brassPin, (bannerAlpha * 140f).toInt().coerceIn(0, 255))
            sealInnerPaint.strokeWidth = 1.0f * density
            drawRoundRect(bannerInnerRect, cornerR - 4f * density, cornerR - 4f * density, sealInnerPaint)

            // Miniature twin-bridge emblem + KAKÉ studio mark at top
            val emblemY = -hh + 26f * density
            val barHalfW = 22f * density
            sealStrokePaint.color = ThemePalette.withAlpha(palette.bridge, (bannerAlpha * 215f).toInt().coerceIn(0, 255))
            sealStrokePaint.strokeWidth = 1.8f * density
            drawLine(-barHalfW, emblemY - 3.2f * density, barHalfW, emblemY - 3.2f * density, sealStrokePaint)
            drawLine(-barHalfW, emblemY + 3.2f * density, barHalfW, emblemY + 3.2f * density, sealStrokePaint)
            sealBrassPaint.color = ThemePalette.withAlpha(palette.brassPin, (bannerAlpha * 255f).toInt().coerceIn(0, 255))
            drawCircle(-barHalfW - 4.5f * density, emblemY, 2.5f * density, sealBrassPaint)
            drawCircle(barHalfW + 4.5f * density, emblemY, 2.5f * density, sealBrassPaint)

            // Headline text (auto-fit width)
            headlinePaint.color = ThemePalette.withAlpha(palette.numeral, (bannerAlpha * 255f).toInt().coerceIn(0, 255))
            var textSize = 20f * density
            headlinePaint.textSize = textSize
            val maxTextW = bannerW - 36f * density
            val measured = headlinePaint.measureText(celebrationHeadline)
            if (measured > maxTextW && measured > 0f) {
                textSize = (textSize * (maxTextW / measured)).coerceAtLeast(13f * density)
                headlinePaint.textSize = textSize
            }
            drawText(celebrationHeadline, 0f, -2f * density, headlinePaint)

            // 3. Sequential animated 1..3 stars reveal
            val starY = hh - 38f * density
            val starSpacing = 40f * density
            val starRadius = 15.5f * density

            for (idx in 0 until 3) {
                val sx = (idx - 1) * starSpacing
                val earned = idx < celebrationStars
                val delaySec = 0.24f + idx * 0.14f
                val localRaw = ((t - delaySec) / 0.30f).coerceIn(0f, 1f)

                if (earned) {
                    if (localRaw > 0f) {
                        val sScale = starOvershoot.getInterpolation(localRaw)
                        // Mini starburst ring on star pop-in
                        if (localRaw < 0.85f) {
                            val ringFrac = localRaw / 0.85f
                            shockwavePaint.color = ThemePalette.withAlpha(
                                palette.brassPin,
                                ((1f - ringFrac) * 185f).toInt().coerceIn(0, 255)
                            )
                            shockwavePaint.strokeWidth = 1.8f * density * (1f - ringFrac * 0.5f)
                            drawCircle(sx, starY, starRadius * (0.9f + ringFrac * 0.85f), shockwavePaint)
                        }

                        save()
                        translate(sx, starY)
                        scale(sScale, sScale)
                        buildFivePointStarPath(starPath, starRadius, starRadius * 0.44f)
                        starFillPaint.color = palette.brassPin
                        drawPath(starPath, starFillPaint)
                        starStrokePaint.color = ThemePalette.withAlpha(palette.surfaceTile, 165)
                        starStrokePaint.strokeWidth = 1.2f * density
                        drawPath(starPath, starStrokePaint)
                        restore()
                    }
                } else {
                    // Refined subtle outlined unearned star
                    val dimAlpha = (bannerAlpha * 95f).toInt().coerceIn(0, 255)
                    save()
                    translate(sx, starY)
                    buildFivePointStarPath(starPath, starRadius * 0.92f, starRadius * 0.42f)
                    starStrokePaint.color = ThemePalette.withAlpha(palette.mutedText, dimAlpha)
                    starStrokePaint.strokeWidth = 1.6f * density
                    drawPath(starPath, starStrokePaint)
                    restore()
                }
            }
        }
    }

    private fun buildFivePointStarPath(outPath: Path, outerR: Float, innerR: Float) {
        outPath.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = (-90.0 + i * 36.0) * PI / 180.0
            val x = (cos(angle) * r).toFloat()
            val y = (sin(angle) * r).toFloat()
            if (i == 0) outPath.moveTo(x, y) else outPath.lineTo(x, y)
        }
        outPath.close()
    }

    private fun drawClassicHankoStamp(canvas: Canvas) {
        val clampedAlpha = stampProgress.coerceIn(0f, 1f)
        veilPaint.alpha = (clampedAlpha * 56f).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veilPaint)

        val sealSize = min(width, height).coerceAtMost((116f * density).toInt()).toFloat() * 0.84f
        val half = sealSize * 0.5f
        val margin = 24f * density
        val cx = width - margin - half
        val cy = height - margin - half

        if (ringProgress > 0f && ringProgress < 1f) {
            val waveR = half * (1.02f + ringProgress * 0.65f)
            shockwavePaint.color = palette.stampVermilion
            shockwavePaint.alpha = ((1f - ringProgress) * 140f).toInt().coerceIn(0, 255)
            shockwavePaint.strokeWidth = 2.2f * density * (1f - ringProgress * 0.5f)
            canvas.drawCircle(cx, cy, waveR, shockwavePaint)
        }

        val dropScale = 1.65f - 0.65f * stampProgress
        canvas.withTranslation(cx, cy) {
            rotate(-7.5f)
            scale(dropScale, dropScale)

            val alphaInt = (clampedAlpha * 255f).toInt().coerceIn(0, 255)
            sealFillPaint.alpha = (clampedAlpha * 238f).toInt().coerceIn(0, 255)
            sealStrokePaint.color = ThemePalette.withAlpha(palette.stampVermilion, alphaInt)
            sealInnerPaint.color = ThemePalette.withAlpha(palette.stampVermilion, (clampedAlpha * 180f).toInt().coerceIn(0, 255))
            sealBrassPaint.color = ThemePalette.withAlpha(palette.brassPin, alphaInt)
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

            val barY1 = -half * 0.44f
            val barY2 = -half * 0.30f
            val barHalfW = half * 0.36f
            sealStrokePaint.strokeWidth = 1.9f * density
            drawLine(-barHalfW, barY1, barHalfW, barY1, sealStrokePaint)
            drawLine(-barHalfW, barY2, barHalfW, barY2, sealStrokePaint)
            val pinR = 2.2f * density
            drawCircle(-barHalfW - pinR * 1.4f, (barY1 + barY2) * 0.5f, pinR, sealBrassPaint)
            drawCircle(barHalfW + pinR * 1.4f, (barY1 + barY2) * 0.5f, pinR, sealBrassPaint)

            brandTextPaint.textSize = (sealSize * 0.18f).coerceIn(13f * density, 20f * density)
            drawText(context.getString(R.string.app_name), 0f, half * 0.12f, brandTextPaint)

            subTextPaint.textSize = (sealSize * 0.15f).coerceIn(11f * density, 16f * density)
            drawText(stampLabel, 0f, half * 0.56f, subTextPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAnimations()
    }

    companion object {
        private const val PARTICLE_COUNT = 42
        private const val CELEBRATION_TOTAL_SEC = 1.55f
        private const val CELEBRATION_CALLBACK_MS = 1120L
    }
}

/**
 * Clean celebratory bottom sheet displayed calmly after the seal/celebration settles.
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
