package com.kakeatelier.bridges.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.PaperTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom Canvas View rendering a crisp miniature glazed 3-island + double-bridge studio emblem
 * in any [ThemePalette] + [ChapterSeason] procedural backdrop motif.
 * Used in LevelsActivity chapter headers and SettingsActivity 6-theme visual picker.
 */
class ChapterBadgeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var season: ChapterSeason? = null

    private val density = resources.displayMetrics.density
    private val cardRect = RectF()
    private val motifRect = RectF()
    private val clipPath = Path()
    private val motifPath = Path()
    private val sheenMatrix = Matrix()

    private val lightSheen = RadialGradient(
        -0.34f, -0.34f, 1.25f,
        intArrayOf(0xAAFFFFFF.toInt(), 0x1EFFFFFF, 0x1418283C),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    private val darkSheen = RadialGradient(
        -0.34f, -0.34f, 1.25f,
        intArrayOf(0x32FFFFFF, 0x0AFFFFFF, 0x26000000),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val motifStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val motifFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val islandFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val islandSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val islandRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }

    fun configure(palette: ThemePalette, season: ChapterSeason? = null) {
        this.palette = palette
        this.season = season
        invalidate()
    }

    private fun resolveSeason(): ChapterSeason {
        season?.let { return it }
        return when (palette.theme) {
            PaperTheme.PORCELAIN_INDIGO -> ChapterSeason.KYOTO_HARBOR
            PaperTheme.BAMBOO_MIST -> ChapterSeason.BAMBOO_MIST
            PaperTheme.SUNLIT_CEDAR -> ChapterSeason.AMBER_LANTERN
            PaperTheme.ALPINE_BLUEPRINT -> ChapterSeason.ALPINE_BLUEPRINT
            PaperTheme.SAKURA_DAWN -> ChapterSeason.SAKURA_DAWN
            PaperTheme.DEEP_HARBOR -> ChapterSeason.MIDNIGHT_OBSERVATORY
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val strokeW = (1.2f * density).coerceAtLeast(1f)
        val halfStroke = strokeW * 0.5f
        val cornerR = (min(w, h) * 0.22f).coerceIn(6f * density, 16f * density)
        cardRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)

        clipPath.reset()
        clipPath.addRoundRect(cardRect, cornerR, cornerR, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Canvas fill
        bgPaint.color = palette.canvas
        canvas.drawRect(cardRect, bgPaint)

        // 2. Miniature procedural chapter backdrop motif
        drawMiniBackdrop(canvas, w, h, resolveSeason())

        // 3. Miniature 3-island + double-bridge studio emblem
        val unit = min(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val span = unit * 0.36f
        val r = unit * 0.145f

        // 3 islands in crisp L-formation: Top-Left (3), Top-Right (2), Bottom-Left (1)
        val x1 = cx - span * 0.52f
        val y1 = cy - span * 0.44f
        val x2 = cx + span * 0.56f
        val y2 = y1
        val x3 = x1
        val y3 = cy + span * 0.52f

        val bridgeW = (unit * 0.044f).coerceIn(1.3f * density, 3.2f * density)
        val doubleOff = bridgeW * 1.15f
        val pinR = bridgeW * 0.55f

        bridgePaint.color = palette.bridge
        bridgePaint.strokeWidth = bridgeW
        pinPaint.color = palette.brassPin

        // Double horizontal bridge between Top-Left (3) and Top-Right (2)
        canvas.drawLine(x1 + r * 0.9f, y1 - doubleOff, x2 - r * 0.9f, y2 - doubleOff, bridgePaint)
        canvas.drawLine(x1 + r * 0.9f, y1 + doubleOff, x2 - r * 0.9f, y2 + doubleOff, bridgePaint)
        canvas.drawCircle(x1 + r * 1.05f, y1 - doubleOff, pinR, pinPaint)
        canvas.drawCircle(x1 + r * 1.05f, y1 + doubleOff, pinR, pinPaint)
        canvas.drawCircle(x2 - r * 1.05f, y2 - doubleOff, pinR, pinPaint)
        canvas.drawCircle(x2 - r * 1.05f, y2 + doubleOff, pinR, pinPaint)

        // Single vertical bridge between Top-Left (3) and Bottom-Left (1)
        canvas.drawLine(x1, y1 + r * 0.9f, x3, y3 - r * 0.9f, bridgePaint)
        canvas.drawCircle(x1, y1 + r * 1.08f, pinR, pinPaint)
        canvas.drawCircle(x3, y3 - r * 1.08f, pinR, pinPaint)

        // Draw 3 glazed 3D ceramic islands
        val sheen = if (palette.isDark) darkSheen else lightSheen
        islandSheenPaint.shader = sheen
        shadowPaint.color = palette.islandShadow
        val rimW = (unit * 0.028f).coerceIn(1.0f * density, 2.2f * density)
        islandRimPaint.strokeWidth = rimW
        numeralPaint.textSize = (r * 1.18f).coerceIn(6.5f * density, 18f * density)
        val fm = numeralPaint.fontMetrics
        val textOff = -(fm.ascent + fm.descent) * 0.5f

        drawMiniIsland(canvas, x1, y1, r, "3", satisfied = true, sheen = sheen, textOff = textOff)
        drawMiniIsland(canvas, x2, y2, r, "2", satisfied = true, sheen = sheen, textOff = textOff)
        drawMiniIsland(canvas, x3, y3, r, "1", satisfied = false, sheen = sheen, textOff = textOff)

        canvas.restore()

        // 4. Crisp outer card hairline border
        borderPaint.color = palette.gridLine
        borderPaint.strokeWidth = strokeW
        canvas.drawRoundRect(cardRect, cornerR, cornerR, borderPaint)
    }

    private fun drawMiniIsland(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        label: String,
        satisfied: Boolean,
        sheen: RadialGradient,
        textOff: Float
    ) {
        canvas.drawCircle(cx + 0.8f * density, cy + 1.4f * density, r, shadowPaint)

        islandFillPaint.color = if (satisfied) palette.satisfiedFill else palette.surfaceTile
        canvas.drawCircle(cx, cy, r, islandFillPaint)

        sheenMatrix.setScale(r, r)
        sheenMatrix.postTranslate(cx, cy)
        sheen.setLocalMatrix(sheenMatrix)
        canvas.drawCircle(cx, cy, r, islandSheenPaint)

        islandRimPaint.color = if (satisfied) palette.satisfiedRim else palette.rim
        canvas.drawCircle(cx, cy, r, islandRimPaint)

        numeralPaint.color = if (satisfied) palette.satisfiedNumeral else palette.numeral
        canvas.drawText(label, cx, cy + textOff, numeralPaint)
    }

    private fun drawMiniBackdrop(canvas: Canvas, w: Float, h: Float, activeSeason: ChapterSeason) {
        val unit = min(w, h)
        motifStrokePaint.color = ThemePalette.withAlpha(palette.bridge, if (palette.isDark) 52 else 36)
        motifStrokePaint.strokeWidth = (unit * 0.022f).coerceIn(0.8f * density, 1.5f * density)
        motifFillPaint.color = ThemePalette.withAlpha(palette.brassPin, if (palette.isDark) 48 else 32)

        when (activeSeason) {
            ChapterSeason.KYOTO_HARBOR -> {
                val rBase = unit * 0.22f
                for (ring in 1..3) {
                    val r = rBase * ring * 0.48f
                    motifRect.set(w - r, h - r, w + r, h + r)
                    canvas.drawArc(motifRect, 180f, 90f, false, motifStrokePaint)
                }
            }
            ChapterSeason.BAMBOO_MIST -> {
                val sx = w * 0.86f
                canvas.drawLine(sx, h * 0.1f, sx - 2f * density, h * 0.9f, motifStrokePaint)
                canvas.drawLine(sx - 3f * density, h * 0.45f, sx + 3f * density, h * 0.45f, motifStrokePaint)
                canvas.drawLine(sx, h * 0.45f, sx - unit * 0.16f, h * 0.34f, motifStrokePaint)
            }
            ChapterSeason.AMBER_LANTERN -> {
                val r = unit * 0.16f
                val cx = w * 0.80f
                val cy = h * 0.78f
                motifPath.reset()
                motifPath.moveTo(cx, cy - r)
                motifPath.lineTo(cx + r, cy)
                motifPath.lineTo(cx, cy + r)
                motifPath.lineTo(cx - r, cy)
                motifPath.close()
                canvas.drawPath(motifPath, motifStrokePaint)
                canvas.drawLine(cx - r * 0.6f, cy, cx + r * 0.6f, cy, motifStrokePaint)
                canvas.drawLine(cx, cy - r * 0.6f, cx, cy + r * 0.6f, motifStrokePaint)
            }
            ChapterSeason.ALPINE_BLUEPRINT -> {
                val r = unit * 0.32f
                motifRect.set(w - r, h - r, w + r, h + r)
                canvas.drawArc(motifRect, 180f, 90f, false, motifStrokePaint)
                for (deg in 195..255 step 20) {
                    val rad = deg * PI / 180.0
                    canvas.drawLine(
                        w + cos(rad).toFloat() * r * 0.78f,
                        h + sin(rad).toFloat() * r * 0.78f,
                        w + cos(rad).toFloat() * r,
                        h + sin(rad).toFloat() * r,
                        motifStrokePaint
                    )
                }
            }
            ChapterSeason.SAKURA_DAWN -> {
                val cx = w * 0.80f
                val cy = h * 0.78f
                val pr = unit * 0.14f
                canvas.save()
                canvas.translate(cx, cy)
                for (i in 0 until 5) {
                    motifPath.reset()
                    motifPath.moveTo(0f, -pr * 0.2f)
                    motifPath.quadTo(pr * 0.45f, -pr * 0.55f, 0f, -pr)
                    motifPath.quadTo(-pr * 0.45f, -pr * 0.55f, 0f, -pr * 0.2f)
                    motifPath.close()
                    canvas.drawPath(motifPath, motifStrokePaint)
                    canvas.rotate(72f)
                }
                canvas.drawCircle(0f, 0f, pr * 0.16f, motifFillPaint)
                canvas.restore()
            }
            ChapterSeason.MIDNIGHT_OBSERVATORY -> {
                val r = unit * 0.36f
                motifRect.set(w - r, h - r, w + r, h + r)
                canvas.drawArc(motifRect, 180f, 90f, false, motifStrokePaint)
                val sx = w * 0.80f
                val sy = h * 0.76f
                val sr = unit * 0.08f
                motifPath.reset()
                motifPath.moveTo(sx, sy - sr)
                motifPath.quadTo(sx, sy, sx + sr, sy)
                motifPath.quadTo(sx, sy, sx, sy + sr)
                motifPath.quadTo(sx, sy, sx - sr, sy)
                motifPath.quadTo(sx, sy, sx, sy - sr)
                motifPath.close()
                canvas.drawPath(motifPath, motifFillPaint)
            }
        }
    }
}
