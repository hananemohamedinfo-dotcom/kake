package com.kakeatelier.bridges.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * High-contrast 60 FPS celebratory studio seal & confetti overlay stamped over the solved board.
 * Uses a dramatic dark translucent theater scrim, rotating golden sunbeam rays, 60 vibrant
 * multi-shape confetti particles, a gradient primary-color medallion framed in gold, and
 * sequentially popping 3D-rimmed golden stars. Always hides cleanly via [fadeOutAndHide] / [hideStamp].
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
        var colorSlot: Int = 0 // 0..4 vibrant slot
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
    private val rayPath = Path()
    private val bannerOvershoot = OvershootInterpolator(1.28f)
    private val starOvershoot = OvershootInterpolator(1.55f)

    // Pre-allocated 60 geometric confetti/sparkle particles (zero GC allocations in onDraw)
    private val particles: Array<ConfettiParticle> = Array(PARTICLE_COUNT) { ConfettiParticle() }
    private val vibrantColors = intArrayOf(
        0xFFF7C948.toInt(), // Radiant Gold
        0xFF28D898.toInt(), // Emerald Jade
        0xFF56B8FF.toInt(), // Sky Azure
        0xFFFF615C.toInt(), // Coral Vermilion
        0xFFFFF7E0.toInt()  // Warm Champagne
    )

    private var cachedBannerShader: LinearGradient? = null
    private var cachedShaderStartColor: Int = 0
    private var cachedShaderEndColor: Int = 0

    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sealFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val bannerGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
        veilPaint.color = 0xFF081220.toInt()
        sealFillPaint.color = ThemePalette.withAlpha(newPalette.surfaceTile, 246)
        sealShadowPaint.color = 0x88040A14.toInt()
        sealStrokePaint.color = newPalette.stampVermilion
        sealInnerPaint.color = ThemePalette.withAlpha(newPalette.stampVermilion, 175)
        sealBrassPaint.color = GOLD_BRIGHT
        shockwavePaint.color = GOLD_BRIGHT
        brandTextPaint.color = newPalette.stampVermilion
        subTextPaint.color = newPalette.stampVermilion
        headlinePaint.color = 0xFFFFFFFF.toInt()
        cachedBannerShader = null
        invalidate()
    }

    fun playStamp(onSettled: () -> Unit) {
        cancelAnimations()
        animate().cancel()
        alpha = 1f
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

    fun playCelebration(
        headline: String,
        stars: Int = 3,
        onComplete: (() -> Unit)? = null
    ) {
        cancelAnimations()
        animate().cancel()
        alpha = 1f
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

    fun fadeOutAndHide() {
        settledRunnable?.let { removeCallbacks(it) }
        settledRunnable = null
        if (visibility != VISIBLE) {
            hideStamp()
            return
        }
        animate()
            .alpha(0f)
            .setDuration(190L)
            .withEndAction { hideStamp() }
            .start()
    }

    fun hideStamp() {
        animate().cancel()
        cancelAnimations()
        alpha = 1f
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
            val baseDeg = -170f + (160f * (i.toFloat() / (PARTICLE_COUNT - 1))) + (nextUnit() - 0.5f) * 28f
            p.angleRad = (baseDeg * PI / 180.0).toFloat()
            p.speedPx = (180f + nextUnit() * 290f) * density
            p.sizePx = (5.2f + nextUnit() * 6.0f) * density
            p.spinDegPerSec = (if (nextUnit() > 0.5f) 1f else -1f) * (150f + nextUnit() * 280f)
            p.initialRotDeg = nextUnit() * 360f
            p.flutterAmpPx = (7f + nextUnit() * 16f) * density
            p.flutterFreq = 4.6f + nextUnit() * 4.8f
            p.flutterPhase = nextUnit() * (2f * PI.toFloat())
            p.shapeKind = i % 3
            p.colorSlot = i % vibrantColors.size
            p.gravityScale = 0.72f + nextUnit() * 0.45f
            p.spawnDelaySec = nextUnit() * 0.12f
        }
    }

    private fun ensureBannerShader(hw: Float, hh: Float): LinearGradient {
        val existing = cachedBannerShader
        if (existing != null &&
            cachedShaderStartColor == palette.primaryButton &&
            cachedShaderEndColor == palette.primaryButtonEnd
        ) {
            return existing
        }
        val grad = LinearGradient(
            -hw, -hh, hw, hh,
            palette.primaryButton,
            palette.primaryButtonEnd,
            Shader.TileMode.CLAMP
        )
        cachedBannerShader = grad
        cachedShaderStartColor = palette.primaryButton
        cachedShaderEndColor = palette.primaryButtonEnd
        return grad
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

        // 1. Rich dark translucent theater scrim so gold & confetti pop vividly on any chapter
        val veilT = (t / 0.22f).coerceIn(0f, 1f)
        veilPaint.color = 0xFF07111F.toInt()
        veilPaint.alpha = (veilT * 145f).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, w, h, veilPaint)

        val cx = w * 0.5f
        val cy = h * 0.45f

        // 2. Subtle rotating golden sunbeam rays behind the medallion
        val rayAlpha = (veilT * 36f).toInt().coerceIn(0, 255)
        if (rayAlpha > 1) {
            rayPaint.color = ThemePalette.withAlpha(GOLD_BRIGHT, rayAlpha)
            val rayLen = min(w, h) * 0.52f
            val baseRot = t * 18f
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(baseRot)
            for (rIdx in 0 until 12) {
                rayPath.reset()
                rayPath.moveTo(0f, 0f)
                rayPath.lineTo(-14f * density, -rayLen)
                rayPath.lineTo(14f * density, -rayLen)
                rayPath.close()
                canvas.drawPath(rayPath, rayPaint)
                canvas.rotate(30f)
            }
            canvas.restore()
        }

        // 3. 60-particle vibrant multi-shape studio confetti burst
        val originY = h * 0.43f
        val gravity = 500f * density
        val drag = 1.6f

        for (i in 0 until PARTICLE_COUNT) {
            val p = particles[i]
            val pt = t - p.spawnDelaySec
            if (pt <= 0f) continue

            val dragFactor = (1f - exp((-drag * pt).toDouble()).toFloat()) / drag
            val vx = cos(p.angleRad) * p.speedPx
            val vy = sin(p.angleRad) * p.speedPx
            val flutter = sin(pt * p.flutterFreq + p.flutterPhase) * p.flutterAmpPx * pt.coerceAtMost(0.95f)
            val px = cx + vx * dragFactor + flutter
            val py = originY + vy * dragFactor + 0.5f * gravity * p.gravityScale * pt * pt

            val fadeIn = (pt / 0.07f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((pt - 0.92f) / 0.65f)).coerceIn(0f, 1f)
            val alpha = (fadeIn * fadeOut * 248f).toInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            particlePaint.color = ThemePalette.withAlpha(vibrantColors[p.colorSlot], alpha)
            val rot = p.initialRotDeg + p.spinDegPerSec * pt
            val tumble = 0.40f + 0.60f * abs(cos(pt * 5.4f + p.flutterPhase))
            val half = p.sizePx * 0.5f

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(rot)
            canvas.scale(1f, tumble)
            when (p.shapeKind) {
                0 -> {
                    diamondPath.reset()
                    diamondPath.moveTo(0f, -half)
                    diamondPath.lineTo(half * 0.72f, 0f)
                    diamondPath.lineTo(0f, half)
                    diamondPath.lineTo(-half * 0.72f, 0f)
                    diamondPath.close()
                    canvas.drawPath(diamondPath, particlePaint)
                }
                1 -> {
                    particleRect.set(-half * 0.56f, -half, half * 0.56f, half)
                    canvas.drawOval(particleRect, particlePaint)
                }
                else -> {
                    particleRect.set(-half, -half * 0.36f, half, half * 0.36f)
                    canvas.drawRoundRect(particleRect, 1.5f * density, 1.5f * density, particlePaint)
                }
            }
            canvas.restore()
        }

        // 4. Sculpted high-contrast gradient Studio Seal Medallion
        val bannerRaw = (t / 0.36f).coerceIn(0f, 1f)
        val bannerScale = bannerOvershoot.getInterpolation(bannerRaw)
        val bannerAlpha = (bannerRaw * 1.5f).coerceIn(0f, 1f)

        val bannerW = min(w - 36f * density, 316f * density)
        val bannerH = 160f * density

        // Expanding golden celebration shockwave behind the medallion
        val waveT = ((t - 0.06f) / 0.56f).coerceIn(0f, 1f)
        if (waveT > 0f && waveT < 1f) {
            shockwavePaint.color = ThemePalette.withAlpha(
                GOLD_BRIGHT,
                ((1f - waveT) * 185f).toInt().coerceIn(0, 255)
            )
            shockwavePaint.strokeWidth = 2.8f * density * (1f - waveT * 0.45f)
            canvas.drawCircle(cx, cy, bannerW * (0.30f + waveT * 0.36f), shockwavePaint)
        }

        canvas.withTranslation(cx, cy) {
            scale(bannerScale, bannerScale)

            val hw = bannerW * 0.5f
            val hh = bannerH * 0.5f
            val cornerR = 20f * density

            // Deep sculpted elevation shadow
            sealShadowPaint.alpha = (bannerAlpha * 140f).toInt().coerceIn(0, 255)
            bannerRect.set(-hw, -hh + 8f * density, hw, hh + 8f * density)
            drawRoundRect(bannerRect, cornerR, cornerR, sealShadowPaint)

            // Rich chapter-primary gradient medallion body (never washed-out white!)
            bannerGradientPaint.shader = ensureBannerShader(hw, hh)
            bannerGradientPaint.alpha = (bannerAlpha * 255f).toInt().coerceIn(0, 255)
            bannerRect.set(-hw, -hh, hw, hh)
            drawRoundRect(bannerRect, cornerR, cornerR, bannerGradientPaint)

            // Gleaming gold outer rim & crisp inner hairline
            sealStrokePaint.color = ThemePalette.withAlpha(GOLD_BRIGHT, (bannerAlpha * 245f).toInt().coerceIn(0, 255))
            sealStrokePaint.strokeWidth = 2.6f * density
            drawRoundRect(bannerRect, cornerR, cornerR, sealStrokePaint)

            val inset = 7f * density
            bannerInnerRect.set(-hw + inset, -hh + inset, hw - inset, hh - inset)
            sealInnerPaint.color = ThemePalette.withAlpha(0xFFFFFFFF.toInt(), (bannerAlpha * 88f).toInt().coerceIn(0, 255))
            sealInnerPaint.strokeWidth = 1.1f * density
            drawRoundRect(bannerInnerRect, cornerR - 5f * density, cornerR - 5f * density, sealInnerPaint)

            // Miniature gleaming golden twin-bridge emblem at top
            val emblemY = -hh + 28f * density
            val barHalfW = 24f * density
            sealStrokePaint.color = ThemePalette.withAlpha(0xFFFFFFFF.toInt(), (bannerAlpha * 230f).toInt().coerceIn(0, 255))
            sealStrokePaint.strokeWidth = 2.0f * density
            drawLine(-barHalfW, emblemY - 3.4f * density, barHalfW, emblemY - 3.4f * density, sealStrokePaint)
            drawLine(-barHalfW, emblemY + 3.4f * density, barHalfW, emblemY + 3.4f * density, sealStrokePaint)
            sealBrassPaint.color = ThemePalette.withAlpha(GOLD_BRIGHT, (bannerAlpha * 255f).toInt().coerceIn(0, 255))
            drawCircle(-barHalfW - 5f * density, emblemY, 2.8f * density, sealBrassPaint)
            drawCircle(barHalfW + 5f * density, emblemY, 2.8f * density, sealBrassPaint)

            // Crisp pure-white high-contrast headline text (auto-fit width)
            headlinePaint.color = ThemePalette.withAlpha(0xFFFFFFFF.toInt(), (bannerAlpha * 255f).toInt().coerceIn(0, 255))
            var textSize = 21.5f * density
            headlinePaint.textSize = textSize
            val maxTextW = bannerW - 36f * density
            val measured = headlinePaint.measureText(celebrationHeadline)
            if (measured > maxTextW && measured > 0f) {
                textSize = (textSize * (maxTextW / measured)).coerceAtLeast(14f * density)
                headlinePaint.textSize = textSize
            }
            drawText(celebrationHeadline, 0f, -2f * density, headlinePaint)

            // 5. Sequential spring-popping gleaming 1..3 golden stars
            val starY = hh - 40f * density
            val starSpacing = 44f * density
            val starRadius = 17.5f * density

            for (idx in 0 until 3) {
                val sx = (idx - 1) * starSpacing
                val earned = idx < celebrationStars
                val delaySec = 0.20f + idx * 0.13f
                val localRaw = ((t - delaySec) / 0.28f).coerceIn(0f, 1f)

                if (earned) {
                    if (localRaw > 0f) {
                        val sScale = starOvershoot.getInterpolation(localRaw)
                        if (localRaw < 0.85f) {
                            val ringFrac = localRaw / 0.85f
                            shockwavePaint.color = ThemePalette.withAlpha(
                                GOLD_BRIGHT,
                                ((1f - ringFrac) * 210f).toInt().coerceIn(0, 255)
                            )
                            shockwavePaint.strokeWidth = 2.0f * density * (1f - ringFrac * 0.5f)
                            drawCircle(sx, starY, starRadius * (0.9f + ringFrac * 0.9f), shockwavePaint)
                        }

                        save()
                        translate(sx, starY)
                        scale(sScale, sScale)
                        buildFivePointStarPath(starPath, starRadius, starRadius * 0.45f)
                        starFillPaint.color = GOLD_BRIGHT
                        drawPath(starPath, starFillPaint)
                        starStrokePaint.color = 0xFFFFF8DC.toInt()
                        starStrokePaint.strokeWidth = 1.4f * density
                        drawPath(starPath, starStrokePaint)
                        restore()
                    }
                } else {
                    val dimAlpha = (bannerAlpha * 115f).toInt().coerceIn(0, 255)
                    save()
                    translate(sx, starY)
                    buildFivePointStarPath(starPath, starRadius * 0.90f, starRadius * 0.43f)
                    starStrokePaint.color = ThemePalette.withAlpha(0xFFFFFFFF.toInt(), dimAlpha)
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
        veilPaint.color = palette.canvas
        veilPaint.alpha = (clampedAlpha * 64f).toInt()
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
        private const val PARTICLE_COUNT = 60
        private const val CELEBRATION_TOTAL_SEC = 1.55f
        private const val CELEBRATION_CALLBACK_MS = 1050L
        private const val GOLD_BRIGHT = 0xFFF7C948.toInt()
    }
}

/**
 * Clean celebratory bottom sheet displayed calmly after the studio seal celebration settles.
 */
object VictorySummarySheet {

    data class SummaryData(
        val puzzleLabel: String,
        val elapsedSeconds: Int,
        val hintsUsed: Int,
        val isDaily: Boolean,
        val streakDays: Int,
        val bestSeconds: Int?,
        val stars: Int = 3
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

        val clampedStars = data.stars.coerceIn(1, 3)
        binding.tvVictoryStars.text = "★".repeat(clampedStars) + "☆".repeat(3 - clampedStars)
        binding.tvVictoryStars.setTextColor(palette.brassPin)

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

        binding.btnVictoryNext.setText(
            if (data.isDaily) R.string.kake_victory_done else R.string.kake_victory_next_puzzle
        )
        binding.btnVictoryNext.setTextColor(palette.onPrimaryButton)
        binding.btnVictoryNext.background = palette.interactiveGradientSurface(
            context = context,
            startColor = palette.primaryButton,
            endColor = palette.primaryButtonEnd,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 12f,
            strokeWidthDp = 0f
        )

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
