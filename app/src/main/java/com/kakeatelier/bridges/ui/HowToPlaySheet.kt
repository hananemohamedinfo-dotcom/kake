package com.kakeatelier.bridges.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.databinding.SheetHowToPlayBinding

/**
 * Lightweight bespoke Canvas illustration view used inside the 3-rule How-To-Play guide.
 * Zero static PNGs, adapts crisply to all 3 drafting paper themes.
 */
class HowToPlayDiagramView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class RuleIllustration {
        MATCH_NUMBER,
        NO_CROSSING,
        ONE_ARCHIPELAGO
    }

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var illustration: RuleIllustration = RuleIllustration.MATCH_NUMBER
    private val density = resources.displayMetrics.density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val errorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun configure(newPalette: ThemePalette, mode: RuleIllustration) {
        palette = newPalette
        illustration = mode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(palette.canvas)

        // Subtle chart lines
        gridPaint.color = palette.gridLine
        gridPaint.strokeWidth = 1f * density
        val step = 22f * density
        var x = step
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, gridPaint)

        when (illustration) {
            RuleIllustration.MATCH_NUMBER -> drawMatchNumber(canvas, w, h)
            RuleIllustration.NO_CROSSING -> drawNoCrossing(canvas, w, h)
            RuleIllustration.ONE_ARCHIPELAGO -> drawOneArchipelago(canvas, w, h)
        }
    }

    private fun drawMatchNumber(canvas: Canvas, w: Float, h: Float) {
        val cy = h * 0.5f
        val r = 17f * density
        val leftX = w * 0.22f
        val midX = w * 0.50f
        val rightX = w * 0.78f

        // Double bridge left-to-mid
        drawSpan(canvas, leftX, cy, midX, cy, r, count = 2)
        // Single bridge mid-to-right
        drawSpan(canvas, midX, cy, rightX, cy, r, count = 1)

        drawIsland(canvas, leftX, cy, r, "2", satisfied = true, error = false)
        drawIsland(canvas, midX, cy, r, "3", satisfied = true, error = false)
        drawIsland(canvas, rightX, cy, r, "1", satisfied = true, error = false)
    }

    private fun drawNoCrossing(canvas: Canvas, w: Float, h: Float) {
        val cy = h * 0.5f
        val r = 15.5f * density
        val leftX = w * 0.24f
        val rightX = w * 0.76f
        val midX = w * 0.50f
        val topY = h * 0.16f
        val botY = h * 0.84f

        // Valid horizontal double bridge
        drawSpan(canvas, leftX, cy, rightX, cy, r, count = 2)

        // Blocked vertical crossing dashed line
        errorPaint.color = palette.errorCrimson
        errorPaint.strokeWidth = 2.2f * density
        errorPaint.pathEffect = DashPathEffect(floatArrayOf(4.5f * density, 4f * density), 0f)
        canvas.drawLine(midX, topY, midX, botY, errorPaint)
        errorPaint.pathEffect = null

        // Crisp crimson X at crossing point
        val xSize = 7.5f * density
        errorPaint.strokeWidth = 2.6f * density
        canvas.drawLine(midX - xSize, cy - xSize, midX + xSize, cy + xSize, errorPaint)
        canvas.drawLine(midX + xSize, cy - xSize, midX - xSize, cy + xSize, errorPaint)

        drawIsland(canvas, leftX, cy, r, "2", satisfied = true, error = false)
        drawIsland(canvas, rightX, cy, r, "2", satisfied = true, error = false)
    }

    private fun drawOneArchipelago(canvas: Canvas, w: Float, h: Float) {
        val cy = h * 0.5f
        val r = 14.5f * density

        // Left: unified 3-island chain
        val aX = w * 0.14f
        val bX = w * 0.34f
        val cX = w * 0.54f
        drawSpan(canvas, aX, cy, bX, cy, r, count = 1)
        drawSpan(canvas, bX, cy, cX, cy, r, count = 2)
        drawIsland(canvas, aX, cy, r, "1", satisfied = true, error = false)
        drawIsland(canvas, bX, cy, r, "3", satisfied = true, error = false)
        drawIsland(canvas, cX, cy, r, "2", satisfied = true, error = false)

        // Vertical hairline divider
        val divX = w * 0.66f
        gridPaint.color = ThemePalette.withAlpha(palette.rim, 80)
        canvas.drawLine(divX, h * 0.14f, divX, h * 0.86f, gridPaint)

        // Right: isolated cut-off mini pair with dashed crimson warning
        val dX = w * 0.76f
        val eX = w * 0.90f
        drawSpan(canvas, dX, cy, eX, cy, r * 0.85f, count = 1)
        drawIsland(canvas, dX, cy, r * 0.85f, "1", satisfied = false, error = true)
        drawIsland(canvas, eX, cy, r * 0.85f, "1", satisfied = false, error = true)
    }

    private fun drawSpan(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        r: Float,
        count: Int
    ) {
        bridgePaint.color = palette.bridge
        bridgePaint.strokeWidth = 2.6f * density
        brassPaint.color = palette.brassPin
        val sx = x1 + r
        val ex = x2 - r
        if (count == 1) {
            canvas.drawLine(sx, y1, ex, y2, bridgePaint)
            canvas.drawCircle(sx + 2.5f * density, y1, 2.0f * density, brassPaint)
            canvas.drawCircle(ex - 2.5f * density, y2, 2.0f * density, brassPaint)
        } else {
            val off = 3.6f * density
            canvas.drawLine(sx, y1 - off, ex, y2 - off, bridgePaint)
            canvas.drawLine(sx, y1 + off, ex, y2 + off, bridgePaint)
            canvas.drawCircle(sx + 2.2f * density, y1 - off, 1.7f * density, brassPaint)
            canvas.drawCircle(sx + 2.2f * density, y1 + off, 1.7f * density, brassPaint)
            canvas.drawCircle(ex - 2.2f * density, y2 - off, 1.7f * density, brassPaint)
            canvas.drawCircle(ex - 2.2f * density, y2 + off, 1.7f * density, brassPaint)
        }
    }

    private fun drawIsland(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        label: String,
        satisfied: Boolean,
        error: Boolean
    ) {
        fillPaint.color = when {
            error -> palette.errorFill
            satisfied -> palette.satisfiedFill
            else -> palette.surfaceTile
        }
        rimPaint.color = when {
            error -> palette.errorCrimson
            satisfied -> palette.satisfiedRim
            else -> palette.rim
        }
        rimPaint.strokeWidth = 1.9f * density

        canvas.drawCircle(cx, cy, r, fillPaint)
        canvas.drawCircle(cx, cy, r, rimPaint)

        if (error) {
            errorPaint.color = palette.errorCrimson
            errorPaint.strokeWidth = 1.6f * density
            errorPaint.pathEffect = DashPathEffect(floatArrayOf(3.5f * density, 3f * density), 0f)
            canvas.drawCircle(cx, cy, r + 3.2f * density, errorPaint)
            errorPaint.pathEffect = null
        }

        numeralPaint.color = when {
            error -> palette.errorCrimson
            satisfied -> palette.satisfiedRim
            else -> palette.numeral
        }
        numeralPaint.textSize = r * 1.15f
        val fm = numeralPaint.fontMetrics
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, numeralPaint)
    }
}

/**
 * Clean 3-rule visual guide sheet with zero text walls.
 */
object HowToPlaySheet {

    fun show(
        context: Context,
        palette: ThemePalette,
        onDismissed: (() -> Unit)? = null
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_KakeBridges_BottomSheetDialog)
        val binding = SheetHowToPlayBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        val density = context.resources.displayMetrics.density
        binding.guideSheetScroll.setBackgroundColor(palette.surfaceTile)
        binding.guideSheetRoot.setBackgroundColor(palette.surfaceTile)
        binding.guideHandle.background = GradientDrawable().apply {
            setColor(palette.gridLine)
            cornerRadius = 2f * density
        }

        binding.tvGuideTitle.setTextColor(palette.numeral)
        binding.btnGuideClose.setColorFilter(palette.numeral)

        val containers = listOf(binding.rule1Container, binding.rule2Container, binding.rule3Container)
        for (container in containers) {
            container.background = palette.hairlineSurface(
                context,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 6f,
                strokeWidthDp = 1f
            )
        }

        binding.diagramRule1.configure(palette, HowToPlayDiagramView.RuleIllustration.MATCH_NUMBER)
        binding.diagramRule2.configure(palette, HowToPlayDiagramView.RuleIllustration.NO_CROSSING)
        binding.diagramRule3.configure(palette, HowToPlayDiagramView.RuleIllustration.ONE_ARCHIPELAGO)

        listOf(binding.tvRule1Title, binding.tvRule2Title, binding.tvRule3Title).forEach {
            it.setTextColor(palette.numeral)
        }
        listOf(binding.tvRule1Body, binding.tvRule2Body, binding.tvRule3Body).forEach {
            it.setTextColor(palette.mutedText)
        }

        binding.btnGuideGotIt.setTextColor(palette.onPrimaryButton)
        binding.btnGuideGotIt.background = palette.interactiveSurface(
            context,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 6f,
            strokeWidthDp = 0f
        )

        binding.btnGuideClose.setOnClickListener { dialog.dismiss() }
        binding.btnGuideGotIt.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { onDismissed?.invoke() }

        dialog.show()
        return dialog
    }
}
