package com.kakeatelier.bridges.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.HintStep
import com.kakeatelier.bridges.engine.Island
import com.kakeatelier.bridges.engine.Puzzle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Custom high-FPS hydrographic drafting board view for KAKÉ.
 *
 * Supports:
 * - Procedural maritime porcelain grain & chart coordinate hairlines
 * - Glazed island tiles with crisp rim elevation, tabular numerals, sea-pine satisfied pulse,
 *   and colorblind-accessible crimson dashed error rings
 * - Single & parallel double bridges with warm-brass anchor rivets
 * - Three fluid input methods: drag island-to-island, tap span corridor, tap-island then tap-neighbor
 * - Long-press cluster inspection highlighting connected components
 * - Pinch-to-zoom, panning, and animated resetViewport()
 * - Hint pulse reticle and live previewOnly mode for the Home screen hero panel
 */
class HashiBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface BoardInteractionListener {
        fun onEdgeToggleRequested(edge: EdgeKey)
        fun onCrossingBlocked(edge: EdgeKey)
        fun onClusterHighlightChanged(islandId: Int?, clusterSize: Int)
        fun onViewportTransformChanged(isZoomedOrPanned: Boolean)
    }

    var listener: BoardInteractionListener? = null
    var previewMode: Boolean = false
        set(value) {
            field = value
            isClickable = !value
            isFocusable = !value
            invalidate()
        }

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var boardState: BoardState? = null
    private var islandById: Map<Int, Island> = emptyMap()
    private var activeHint: HintStep? = null
    private var selectedIslandId: Int? = null
    private var highlightedCluster: Set<Int> = emptySet()

    // Viewport geometry (board-space to screen-space)
    private var baseCellSize: Float = 64f
    private var baseOriginX: Float = 0f
    private var baseOriginY: Float = 0f
    private var zoomScale: Float = 1f
    private var panX: Float = 0f
    private var panY: Float = 0f

    private val density: Float = resources.displayMetrics.density
    private val touchSlop: Float = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressTimeoutMs: Long = ViewConfiguration.getLongPressTimeout().toLong()

    // Procedural subtle paper grain points (precomputed on size change, zero draw allocations)
    private var grainPoints: FloatArray = FloatArray(0)

    // Gesture tracking
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastPanX: Float = 0f
    private var lastPanY: Float = 0f
    private var dragStartIslandId: Int? = null
    private var dragCandidateEdge: EdgeKey? = null
    private var isPanning: Boolean = false
    private var isScaling: Boolean = false
    private var longPressTriggered: Boolean = false
    private var downPointerId: Int = MotionEvent.INVALID_POINTER_ID

    private val longPressRunnable = Runnable {
        val islandId = dragStartIslandId ?: return@Runnable
        val state = boardState ?: return@Runnable
        if (!isPanning && !isScaling && dragCandidateEdge == null) {
            longPressTriggered = true
            selectedIslandId = null
            highlightedCluster = state.connectedComponentOf(islandId)
            listener?.onClusterHighlightChanged(islandId, highlightedCluster.size)
            invalidate()
        }
    }

    // Animations
    private var satisfiedIslandIds: Set<Int> = emptySet()
    private val pulseStartTimes = HashMap<Int, Long>()
    private var pulseAnimator: ValueAnimator? = null

    private var blockedFlashEdge: EdgeKey? = null
    private var blockedFlashAlpha: Float = 0f
    private var blockedFlashAnimator: ValueAnimator? = null

    private var hintPulseFraction: Float = 0f
    private var hintPulseAnimator: ValueAnimator? = null

    // Interactive tutorial animated drag-arrow cue
    private var tutorialTargetEdge: EdgeKey? = null
    private var tutorialFlowFraction: Float = 0f
    private var tutorialAnimator: ValueAnimator? = null

    private var resetViewportAnimator: ValueAnimator? = null

    // Reusable Paints (zero allocations in onDraw)
    private val corridorDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tutorialDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tutorialTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val frameTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val sightlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bridgePreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val clusterBridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val brassPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val islandInnerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val errorDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
    }
    private val pulseRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val hintReticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val blockedFlashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                if (previewMode) return false
                isScaling = true
                removeCallbacks(longPressRunnable)
                dragStartIslandId = null
                dragCandidateEdge = null
                resetViewportAnimator?.cancel()
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val previousScale = zoomScale
                val targetScale = (zoomScale * detector.scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
                val factor = targetScale / previousScale
                if (factor != 1f) {
                    val focusX = detector.focusX
                    val focusY = detector.focusY
                    panX = focusX - (focusX - panX) * factor
                    panY = focusY - (focusY - panY) * factor
                    zoomScale = targetScale
                    clampPan()
                    notifyViewportChanged()
                    invalidate()
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    init {
        applyPalette(palette)
        isClickable = true
        isFocusable = true
    }

    fun applyPalette(newPalette: ThemePalette) {
        palette = newPalette
        grainPaint.color = ThemePalette.withAlpha(newPalette.rim, if (newPalette.isDark) 18 else 14)
        gridPaint.color = newPalette.gridLine
        corridorDotPaint.color = ThemePalette.withAlpha(newPalette.bridge, if (newPalette.isDark) 62 else 48)
        tutorialTrackPaint.color = ThemePalette.withAlpha(newPalette.brassPin, 145)
        tutorialDotPaint.color = newPalette.brassPin
        frameTickPaint.color = ThemePalette.withAlpha(newPalette.rim, if (newPalette.isDark) 75 else 60)
        sightlinePaint.color = ThemePalette.withAlpha(newPalette.bridge, 120)
        bridgePaint.color = newPalette.bridge
        bridgePreviewPaint.color = ThemePalette.withAlpha(newPalette.brassPin, 190)
        clusterBridgePaint.color = ThemePalette.withAlpha(newPalette.brassPin, 115)
        brassPinPaint.color = newPalette.brassPin
        islandShadowPaint.color = newPalette.islandShadow
        errorDashPaint.color = newPalette.errorCrimson
        blockedFlashPaint.color = newPalette.errorCrimson
        invalidate()
    }

    fun setBoardState(newState: BoardState, resetView: Boolean = false) {
        val puzzleChanged = boardState?.puzzle?.id != newState.puzzle.id
        val previousSatisfied = if (puzzleChanged) emptySet() else satisfiedIslandIds

        boardState = newState
        if (puzzleChanged) {
            islandById = newState.puzzle.islands.associateBy { it.id }
            selectedIslandId = null
            highlightedCluster = emptySet()
            activeHint = null
            stopHintPulse()
            pulseStartTimes.clear()
        }

        val nowSatisfied = newState.puzzle.islands
            .filter { newState.isIslandSatisfied(it.id) }
            .map { it.id }
            .toSet()

        if (!puzzleChanged && !previewMode) {
            val newlySatisfied = nowSatisfied - previousSatisfied
            if (newlySatisfied.isNotEmpty()) {
                val now = System.currentTimeMillis()
                newlySatisfied.forEach { pulseStartTimes[it] = now }
                startSatisfiedPulseAnimation()
            }
        }
        satisfiedIslandIds = nowSatisfied

        if (highlightedCluster.isNotEmpty()) {
            val anchor = highlightedCluster.firstOrNull()
            highlightedCluster = if (anchor != null && islandById.containsKey(anchor)) {
                newState.connectedComponentOf(anchor)
            } else {
                emptySet()
            }
        }

        if (puzzleChanged || resetView) {
            computeBaseMetrics()
            zoomScale = 1f
            panX = 0f
            panY = 0f
            notifyViewportChanged()
        }
        invalidate()
    }

    fun setPreviewPuzzle(puzzle: Puzzle, bridges: Map<EdgeKey, Int> = emptyMap()) {
        previewMode = true
        setBoardState(BoardState(puzzle = puzzle, bridges = bridges), resetView = true)
    }

    fun setActiveHint(hint: HintStep?) {
        activeHint = hint
        if (hint != null) {
            selectedIslandId = null
            highlightedCluster = emptySet()
            startHintPulse()
        } else {
            stopHintPulse()
        }
        invalidate()
    }

    fun setTutorialTargetEdge(edge: EdgeKey?) {
        tutorialTargetEdge = edge
        tutorialAnimator?.cancel()
        if (edge != null) {
            tutorialAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1250L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    tutorialFlowFraction = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            tutorialAnimator = null
            tutorialFlowFraction = 0f
        }
        invalidate()
    }

    fun triggerCrossingBlockedFlash(edge: EdgeKey) {
        blockedFlashEdge = edge
        blockedFlashAnimator?.cancel()
        blockedFlashAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 360L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                blockedFlashAlpha = anim.animatedValue as Float
                if (blockedFlashAlpha <= 0.01f) {
                    blockedFlashEdge = null
                }
                invalidate()
            }
            start()
        }
    }

    fun clearClusterHighlight() {
        if (highlightedCluster.isNotEmpty()) {
            highlightedCluster = emptySet()
            listener?.onClusterHighlightChanged(null, 0)
            invalidate()
        }
    }

    fun resetViewport(animate: Boolean = true) {
        resetViewportAnimator?.cancel()
        if (!animate || (abs(zoomScale - 1f) < 0.01f && abs(panX) < 1f && abs(panY) < 1f)) {
            zoomScale = 1f
            panX = 0f
            panY = 0f
            notifyViewportChanged()
            invalidate()
            return
        }
        val startScale = zoomScale
        val startPanX = panX
        val startPanY = panY
        resetViewportAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                zoomScale = startScale + (1f - startScale) * t
                panX = startPanX * (1f - t)
                panY = startPanY * (1f - t)
                if (t >= 1f) {
                    notifyViewportChanged()
                }
                invalidate()
            }
            start()
        }
    }

    fun isViewportTransformed(): Boolean {
        return abs(zoomScale - 1f) > 0.03f || abs(panX) > 4f * density || abs(panY) > 4f * density
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeBaseMetrics()
        generatePaperGrain(w, h)
        clampPan()
        updateGestureExclusion(w, h)
    }

    private fun updateGestureExclusion(w: Int, h: Int) {
        if (previewMode || w <= 0 || h <= 0) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android limits exclusion to 200dp vertical per edge; center band covers main drag area
            val edgeWidth = (36f * density).toInt().coerceAtMost(w / 4)
            val maxBand = (196f * density).toInt().coerceAtMost(h)
            val topY = ((h - maxBand) / 2).coerceAtLeast(0)
            val botY = (topY + maxBand).coerceAtMost(h)
            ViewCompat.setSystemGestureExclusionRects(
                this,
                listOf(
                    Rect(0, topY, edgeWidth, botY),
                    Rect((w - edgeWidth).coerceAtLeast(0), topY, w, botY)
                )
            )
        }
    }

    private fun computeBaseMetrics() {
        val puzzle = boardState?.puzzle ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pad = if (previewMode) 12f * density else 24f * density
        val availW = (w - pad * 2f).coerceAtLeast(1f)
        val availH = (h - pad * 2f).coerceAtLeast(1f)

        val cellW = availW / puzzle.cols.coerceAtLeast(1)
        val cellH = availH / puzzle.rows.coerceAtLeast(1)
        baseCellSize = min(cellW, cellH)

        val boardW = baseCellSize * puzzle.cols
        val boardH = baseCellSize * puzzle.rows
        baseOriginX = (w - boardW) / 2f + baseCellSize * 0.5f
        baseOriginY = (h - boardH) / 2f + baseCellSize * 0.5f
    }

    private fun generatePaperGrain(w: Int, h: Int) {
        if (w <= 0 || h <= 0) {
            grainPoints = FloatArray(0)
            return
        }
        val count = if (previewMode) 60 else 180
        val pts = FloatArray(count * 2)
        var state = (w.toLong() * 31L + h.toLong() * 17L) xor 0x5DEECE66DL
        for (i in 0 until count) {
            state = state * 6364136223846793005L + 1442695040888963407L
            val rx = ((state ushr 33).toInt() and 0x7FFFFFFF) % w
            state = state * 6364136223846793005L + 1442695040888963407L
            val ry = ((state ushr 33).toInt() and 0x7FFFFFFF) % h
            pts[i * 2] = rx.toFloat()
            pts[i * 2 + 1] = ry.toFloat()
        }
        grainPoints = pts
    }

    private fun screenX(col: Int): Float = (baseOriginX + col * baseCellSize) * zoomScale + panX
    private fun screenY(row: Int): Float = (baseOriginY + row * baseCellSize) * zoomScale + panY
    private fun scaledCell(): Float = baseCellSize * zoomScale
    private fun islandRadius(): Float = scaledCell() * if (previewMode) 0.35f else 0.36f

    private fun clampPan() {
        val puzzle = boardState?.puzzle ?: return
        if (width <= 0 || height <= 0) return
        val boardW = baseCellSize * puzzle.cols * zoomScale
        val boardH = baseCellSize * puzzle.rows * zoomScale
        val maxOffsetX = max(boardW * 0.45f, width * 0.35f)
        val maxOffsetY = max(boardH * 0.45f, height * 0.35f)
        val centerShiftX = (width * 0.5f) * (1f - zoomScale)
        val centerShiftY = (height * 0.5f) * (1f - zoomScale)
        panX = panX.coerceIn(centerShiftX - maxOffsetX, centerShiftX + maxOffsetX)
        panY = panY.coerceIn(centerShiftY - maxOffsetY, centerShiftY + maxOffsetY)
    }

    private fun notifyViewportChanged() {
        listener?.onViewportTransformChanged(isViewportTransformed())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(palette.canvas)

        // Subtle procedural paper grain speckles
        if (grainPoints.isNotEmpty()) {
            grainPaint.strokeWidth = 1.15f * density
            canvas.drawPoints(grainPoints, grainPaint)
        }

        val state = boardState ?: return
        val puzzle = state.puzzle
        if (baseCellSize <= 0f) computeBaseMetrics()

        val cell = scaledCell()
        val radius = islandRadius()

        // 1. Faint hydrographic drafting chart grid & registration corners
        drawDraftingGrid(canvas, puzzle, cell)

        // 1b. Subtle dotted bridge corridor guides so players immediately see valid connections
        if (!previewMode) {
            drawCorridorGuides(canvas, state, radius)
        }

        // 2. Active island selection sightlines
        if (!previewMode) {
            drawSelectionSightlines(canvas, state, cell)
        }

        // 3. Placed bridges (single & parallel double) + brass anchor rivets
        drawPlacedBridges(canvas, state, cell, radius)

        // 3b. Interactive tutorial animated drag cue
        val tutEdge = tutorialTargetEdge
        if (!previewMode && tutEdge != null) {
            drawTutorialCue(canvas, tutEdge, cell, radius)
        }

        // 4. Live drag candidate preview bridge
        val candidate = dragCandidateEdge
        if (!previewMode && candidate != null) {
            drawCandidateBridgePreview(canvas, state, candidate, cell, radius)
        }

        // 5. Blocked crossing flash feedback
        val blocked = blockedFlashEdge
        if (!previewMode && blocked != null && blockedFlashAlpha > 0.01f) {
            drawBlockedFlash(canvas, blocked, cell, radius)
        }

        // 6. Hint target span dashed guide
        val hint = activeHint
        if (!previewMode && hint != null) {
            drawHintEdgeGuide(canvas, hint, cell, radius)
        }

        // 7. Glazed islands, tabular numerals, satisfied pulses, and colorblind error rings
        drawIslands(canvas, state, cell, radius)

        // 8. Hint primary island reticle
        if (!previewMode && hint != null) {
            drawHintIslandReticle(canvas, hint, radius)
        }
    }

    private fun drawDraftingGrid(canvas: Canvas, puzzle: Puzzle, cell: Float) {
        val left = screenX(0) - cell * 0.5f
        val right = screenX(puzzle.cols - 1) + cell * 0.5f
        val top = screenY(0) - cell * 0.5f
        val bottom = screenY(puzzle.rows - 1) + cell * 0.5f

        gridPaint.strokeWidth = (if (previewMode) 0.75f else 1f) * density
        for (c in 0 until puzzle.cols) {
            val x = screenX(c)
            canvas.drawLine(x, top, x, bottom, gridPaint)
        }
        for (r in 0 until puzzle.rows) {
            val y = screenY(r)
            canvas.drawLine(left, y, right, y, gridPaint)
        }

        // Architectural corner registration ticks framing the chart
        if (!previewMode) {
            val tick = (cell * 0.28f).coerceIn(6f * density, 14f * density)
            frameTickPaint.strokeWidth = 1.25f * density
            // Top-left
            canvas.drawLine(left, top, left + tick, top, frameTickPaint)
            canvas.drawLine(left, top, left, top + tick, frameTickPaint)
            // Top-right
            canvas.drawLine(right - tick, top, right, top, frameTickPaint)
            canvas.drawLine(right, top, right, top + tick, frameTickPaint)
            // Bottom-left
            canvas.drawLine(left, bottom, left + tick, bottom, frameTickPaint)
            canvas.drawLine(left, bottom - tick, left, bottom, frameTickPaint)
            // Bottom-right
            canvas.drawLine(right - tick, bottom, right, bottom, frameTickPaint)
            canvas.drawLine(right, bottom - tick, right, bottom, frameTickPaint)
        }
    }

    private fun drawCorridorGuides(canvas: Canvas, state: BoardState, radius: Float) {
        corridorDotPaint.strokeWidth = (1.35f * density).coerceAtLeast(1f)
        corridorDotPaint.pathEffect = DashPathEffect(floatArrayOf(2.5f * density, 6.5f * density), 0f)
        val inset = radius * 1.15f

        for (edge in state.puzzle.validEdges) {
            if (state.countOn(edge) > 0) continue
            if (state.wouldCrossExisting(edge)) continue
            val a = islandById[edge.a] ?: continue
            val b = islandById[edge.b] ?: continue
            val ax = screenX(a.col)
            val ay = screenY(a.row)
            val bx = screenX(b.col)
            val by = screenY(b.row)
            val dx = bx - ax
            val dy = by - ay
            val dist = hypot(dx, dy)
            if (dist <= inset * 2f) continue
            val ux = dx / dist
            val uy = dy / dist
            canvas.drawLine(ax + ux * inset, ay + uy * inset, bx - ux * inset, by - uy * inset, corridorDotPaint)
        }
        corridorDotPaint.pathEffect = null
    }

    private fun drawTutorialCue(canvas: Canvas, edge: EdgeKey, cell: Float, radius: Float) {
        val a = islandById[edge.a] ?: return
        val b = islandById[edge.b] ?: return
        val ax = screenX(a.col)
        val ay = screenY(a.row)
        val bx = screenX(b.col)
        val by = screenY(b.row)
        val dx = bx - ax
        val dy = by - ay
        val dist = hypot(dx, dy)
        if (dist <= radius * 2f) return
        val ux = dx / dist
        val uy = dy / dist
        val sx = ax + ux * (radius * 1.1f)
        val sy = ay + uy * (radius * 1.1f)
        val ex = bx - ux * (radius * 1.1f)
        val ey = by - uy * (radius * 1.1f)

        tutorialTrackPaint.strokeWidth = (cell * 0.08f).coerceIn(2.5f * density, 5.5f * density)
        tutorialTrackPaint.pathEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
        canvas.drawLine(sx, sy, ex, ey, tutorialTrackPaint)
        tutorialTrackPaint.pathEffect = null

        // Gliding brass beacon showing drag direction A -> B
        val t = tutorialFlowFraction
        val gx = sx + (ex - sx) * t
        val gy = sy + (ey - sy) * t
        val fadeAlpha = (kotlin.math.sin(t * Math.PI).toFloat() * 235f).toInt().coerceIn(30, 235)
        tutorialDotPaint.color = ThemePalette.withAlpha(palette.brassPin, fadeAlpha)
        canvas.drawCircle(gx, gy, (8f * density).coerceIn(6f * density, radius * 0.45f), tutorialDotPaint)
        tutorialDotPaint.color = ThemePalette.withAlpha(palette.surfaceTile, fadeAlpha)
        canvas.drawCircle(gx, gy, (3.2f * density), tutorialDotPaint)
    }

    private fun drawSelectionSightlines(canvas: Canvas, state: BoardState, cell: Float) {
        val activeId = dragStartIslandId ?: selectedIslandId ?: return
        val origin = islandById[activeId] ?: return
        sightlinePaint.strokeWidth = (1.5f * density).coerceAtLeast(1.2f)
        sightlinePaint.pathEffect = DashPathEffect(floatArrayOf(4f * density, 5f * density), 0f)

        val ox = screenX(origin.col)
        val oy = screenY(origin.row)
        for (edge in state.puzzle.validEdges) {
            if (edge.a != activeId && edge.b != activeId) continue
            if (state.countOn(edge) == 0 && state.wouldCrossExisting(edge)) continue
            val otherId = if (edge.a == activeId) edge.b else edge.a
            val other = islandById[otherId] ?: continue
            canvas.drawLine(ox, oy, screenX(other.col), screenY(other.row), sightlinePaint)
        }
        sightlinePaint.pathEffect = null
    }

    private fun drawPlacedBridges(
        canvas: Canvas,
        state: BoardState,
        cell: Float,
        radius: Float
    ) {
        val strokeW = (cell * if (previewMode) 0.085f else 0.082f)
            .coerceIn(1.8f * density, 5.2f * density)
        val doubleOffset = (cell * 0.095f).coerceIn(2.6f * density, 6.2f * density)
        val pinRadius = (strokeW * 0.56f).coerceIn(1.5f * density, 3.2f * density)
        val inset = radius * 0.96f

        bridgePaint.strokeWidth = strokeW
        clusterBridgePaint.strokeWidth = strokeW * 2.5f

        for ((edge, count) in state.bridges) {
            if (count <= 0) continue
            val islandA = islandById[edge.a] ?: continue
            val islandB = islandById[edge.b] ?: continue
            val ax = screenX(islandA.col)
            val ay = screenY(islandA.row)
            val bx = screenX(islandB.col)
            val by = screenY(islandB.row)

            val dx = bx - ax
            val dy = by - ay
            val dist = hypot(dx, dy)
            if (dist <= inset * 2f) continue
            val ux = dx / dist
            val uy = dy / dist
            val px = -uy
            val py = ux

            val sx = ax + ux * inset
            val sy = ay + uy * inset
            val ex = bx - ux * inset
            val ey = by - uy * inset

            // Luminous brass cluster aura on long-press highlight
            val inCluster = highlightedCluster.isNotEmpty() &&
                edge.a in highlightedCluster && edge.b in highlightedCluster
            if (inCluster) {
                canvas.drawLine(sx, sy, ex, ey, clusterBridgePaint)
            }

            if (count == 1) {
                canvas.drawLine(sx, sy, ex, ey, bridgePaint)
                if (!previewMode) {
                    val pinOff = inset + pinRadius * 0.65f
                    canvas.drawCircle(ax + ux * pinOff, ay + uy * pinOff, pinRadius, brassPinPaint)
                    canvas.drawCircle(bx - ux * pinOff, by - uy * pinOff, pinRadius, brassPinPaint)
                }
            } else {
                canvas.drawLine(
                    sx + px * doubleOffset,
                    sy + py * doubleOffset,
                    ex + px * doubleOffset,
                    ey + py * doubleOffset,
                    bridgePaint
                )
                canvas.drawLine(
                    sx - px * doubleOffset,
                    sy - py * doubleOffset,
                    ex - px * doubleOffset,
                    ey - py * doubleOffset,
                    bridgePaint
                )
                if (!previewMode) {
                    val pinOff = inset + pinRadius * 0.55f
                    val smallPin = pinRadius * 0.84f
                    canvas.drawCircle(
                        ax + ux * pinOff + px * doubleOffset,
                        ay + uy * pinOff + py * doubleOffset,
                        smallPin,
                        brassPinPaint
                    )
                    canvas.drawCircle(
                        ax + ux * pinOff - px * doubleOffset,
                        ay + uy * pinOff - py * doubleOffset,
                        smallPin,
                        brassPinPaint
                    )
                    canvas.drawCircle(
                        bx - ux * pinOff + px * doubleOffset,
                        by - uy * pinOff + py * doubleOffset,
                        smallPin,
                        brassPinPaint
                    )
                    canvas.drawCircle(
                        bx - ux * pinOff - px * doubleOffset,
                        by - uy * pinOff - py * doubleOffset,
                        smallPin,
                        brassPinPaint
                    )
                }
            }
        }
    }

    private fun drawCandidateBridgePreview(
        canvas: Canvas,
        state: BoardState,
        edge: EdgeKey,
        cell: Float,
        radius: Float
    ) {
        val a = islandById[edge.a] ?: return
        val b = islandById[edge.b] ?: return
        val ax = screenX(a.col)
        val ay = screenY(a.row)
        val bx = screenX(b.col)
        val by = screenY(b.row)

        val blocked = state.countOn(edge) == 0 && state.wouldCrossExisting(edge)
        bridgePreviewPaint.color = if (blocked) {
            ThemePalette.withAlpha(palette.errorCrimson, 200)
        } else {
            ThemePalette.withAlpha(palette.brassPin, 210)
        }
        bridgePreviewPaint.strokeWidth = (cell * 0.10f).coerceIn(2.4f * density, 5.6f * density)
        bridgePreviewPaint.pathEffect = if (blocked) {
            DashPathEffect(floatArrayOf(5f * density, 5f * density), 0f)
        } else {
            null
        }
        canvas.drawLine(ax, ay, bx, by, bridgePreviewPaint)
        bridgePreviewPaint.pathEffect = null
    }

    private fun drawBlockedFlash(canvas: Canvas, edge: EdgeKey, cell: Float, radius: Float) {
        val a = islandById[edge.a] ?: return
        val b = islandById[edge.b] ?: return
        blockedFlashPaint.alpha = (blockedFlashAlpha * 230).toInt().coerceIn(0, 255)
        blockedFlashPaint.strokeWidth = (cell * 0.095f).coerceIn(2.5f * density, 5f * density)
        blockedFlashPaint.pathEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
        canvas.drawLine(screenX(a.col), screenY(a.row), screenX(b.col), screenY(b.row), blockedFlashPaint)
        blockedFlashPaint.pathEffect = null
    }

    private fun drawHintEdgeGuide(canvas: Canvas, hint: HintStep, cell: Float, radius: Float) {
        val edge = hint.targetEdge ?: return
        val a = islandById[edge.a] ?: return
        val b = islandById[edge.b] ?: return
        val ax = screenX(a.col)
        val ay = screenY(a.row)
        val bx = screenX(b.col)
        val by = screenY(b.row)
        val dx = bx - ax
        val dy = by - ay
        val dist = hypot(dx, dy)
        if (dist <= radius * 2f) return
        val ux = dx / dist
        val uy = dy / dist
        val px = -uy
        val py = ux

        val sx = ax + ux * radius
        val sy = ay + uy * radius
        val ex = bx - ux * radius
        val ey = by - uy * radius

        val isRemoval = hint.recommendedCount == 0
        val guideColor = if (isRemoval) palette.errorCrimson else palette.brassPin
        val alpha = (145 + (95 * hintPulseFraction)).toInt().coerceIn(0, 255)
        hintReticlePaint.color = ThemePalette.withAlpha(guideColor, alpha)
        hintReticlePaint.strokeWidth = (cell * 0.095f).coerceIn(2.4f * density, 5.2f * density)
        hintReticlePaint.pathEffect = DashPathEffect(floatArrayOf(6f * density, 4.5f * density), 0f)

        val doubleOff = (cell * 0.095f).coerceIn(2.6f * density, 6.2f * density)
        if (hint.recommendedCount == 2) {
            canvas.drawLine(sx + px * doubleOff, sy + py * doubleOff, ex + px * doubleOff, ey + py * doubleOff, hintReticlePaint)
            canvas.drawLine(sx - px * doubleOff, sy - py * doubleOff, ex - px * doubleOff, ey - py * doubleOff, hintReticlePaint)
        } else {
            canvas.drawLine(sx, sy, ex, ey, hintReticlePaint)
        }
        hintReticlePaint.pathEffect = null
    }

    private fun drawIslands(
        canvas: Canvas,
        state: BoardState,
        cell: Float,
        radius: Float
    ) {
        val rimStroke = (cell * if (previewMode) 0.055f else 0.052f)
            .coerceIn(1.3f * density, 3.0f * density)
        val shadowOffX = (1.2f * density) * zoomScale.coerceAtMost(1.4f)
        val shadowOffY = (2.2f * density) * zoomScale.coerceAtMost(1.4f)
        val now = System.currentTimeMillis()

        numeralPaint.textSize = (radius * 1.18f).coerceIn(8.5f * density, 34f * density)
        val fm = numeralPaint.fontMetrics
        val textCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        for (island in state.puzzle.islands) {
            val cx = screenX(island.col)
            val cy = screenY(island.row)

            val isSatisfied = state.isIslandSatisfied(island.id)
            val isOver = state.isIslandOverConnected(island.id)
            val isSelected = !previewMode && (island.id == selectedIslandId || island.id == dragStartIslandId)
            val isClustered = !previewMode && island.id in highlightedCluster

            // Satisfied subtle ripple wave
            val pulseStart = pulseStartTimes[island.id]
            var scaleBoost = 1f
            if (pulseStart != null && !previewMode) {
                val elapsed = (now - pulseStart).toFloat()
                val progress = (elapsed / PULSE_DURATION_MS).coerceIn(0f, 1f)
                if (progress < 1f) {
                    val eased = 1f - (1f - progress) * (1f - progress)
                    pulseRingPaint.color = ThemePalette.withAlpha(
                        palette.satisfiedRim,
                        ((1f - eased) * 165f).toInt().coerceIn(0, 255)
                    )
                    pulseRingPaint.strokeWidth = 2.2f * density * (1f - eased * 0.5f)
                    canvas.drawCircle(cx, cy, radius * (1.02f + eased * 0.52f), pulseRingPaint)
                    scaleBoost = 1f + 0.07f * kotlin.math.sin(progress * Math.PI).toFloat()
                }
            }

            val r = radius * scaleBoost

            // Cluster highlight brass aura
            if (isClustered) {
                pulseRingPaint.color = ThemePalette.withAlpha(palette.brassPin, 195)
                pulseRingPaint.strokeWidth = 2.6f * density
                canvas.drawCircle(cx, cy, r + 3.8f * density, pulseRingPaint)
            }

            // Active selection drafting ring
            if (isSelected) {
                pulseRingPaint.color = palette.brassPin
                pulseRingPaint.strokeWidth = 2.4f * density
                canvas.drawCircle(cx, cy, r + 3.2f * density, pulseRingPaint)
            }

            // Directional glazed tile shadow
            canvas.drawCircle(cx + shadowOffX, cy + shadowOffY, r, islandShadowPaint)

            // Tile glaze fill
            islandFillPaint.color = when {
                isOver -> palette.errorFill
                isSatisfied -> palette.satisfiedFill
                else -> palette.surfaceTile
            }
            canvas.drawCircle(cx, cy, r, islandFillPaint)

            // Tile outer rim
            islandRimPaint.strokeWidth = rimStroke
            islandRimPaint.color = when {
                isOver -> palette.errorCrimson
                isSatisfied -> palette.satisfiedRim
                isSelected -> palette.brassPin
                else -> palette.rim
            }
            canvas.drawCircle(cx, cy, r, islandRimPaint)

            // Subtle inner porcelain glaze ring on satisfied islands (non-color redundancy)
            if (isSatisfied && !previewMode) {
                islandInnerRingPaint.strokeWidth = 1.0f * density
                islandInnerRingPaint.color = ThemePalette.withAlpha(palette.satisfiedRim, 95)
                canvas.drawCircle(cx, cy, r * 0.78f, islandInnerRingPaint)
            }

            // Colorblind accessibility: dashed crimson halo on over-connected islands
            if (isOver && !previewMode) {
                errorDashPaint.strokeWidth = 2.0f * density
                errorDashPaint.pathEffect = DashPathEffect(floatArrayOf(4.5f * density, 3.5f * density), 0f)
                canvas.drawCircle(cx, cy, r + 3.6f * density, errorDashPaint)
                errorDashPaint.pathEffect = null
            }

            // Crisp tabular numeral
            numeralPaint.color = when {
                isOver -> palette.errorCrimson
                isSatisfied -> palette.satisfiedRim
                else -> palette.numeral
            }
            canvas.drawText(island.targetDegree.toString(), cx, cy + textCenterOffset, numeralPaint)
        }
    }

    private fun drawHintIslandReticle(canvas: Canvas, hint: HintStep, radius: Float) {
        val island = islandById[hint.primaryIslandId] ?: return
        val cx = screenX(island.col)
        val cy = screenY(island.row)
        val isMistake = hint.rule.name.startsWith("MISTAKE_")
        val color = if (isMistake) palette.errorCrimson else palette.brassPin
        val expansion = 1.14f + 0.18f * hintPulseFraction
        val alpha = (230 - 110 * hintPulseFraction).toInt().coerceIn(70, 255)
        hintReticlePaint.color = ThemePalette.withAlpha(color, alpha)
        hintReticlePaint.strokeWidth = 2.4f * density
        canvas.drawCircle(cx, cy, radius * expansion, hintReticlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (previewMode) return false
        val state = boardState ?: return false

        scaleDetector.onTouchEvent(event)
        if (isScaling) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downPointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                lastPanX = event.x
                lastPanY = event.y
                isPanning = false
                longPressTriggered = false
                dragCandidateEdge = null

                val hitIsland = findIslandAt(event.x, event.y, hitMultiplier = 1.38f)
                dragStartIslandId = hitIsland?.id
                if (hitIsland != null) {
                    postDelayed(longPressRunnable, longPressTimeoutMs)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(longPressRunnable)
                dragStartIslandId = null
                dragCandidateEdge = null
                isPanning = true
                lastPanX = averageX(event)
                lastPanY = averageY(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val avgX = averageX(event)
                    val avgY = averageY(event)
                    panX += avgX - lastPanX
                    panY += avgY - lastPanY
                    lastPanX = avgX
                    lastPanY = avgY
                    clampPan()
                    notifyViewportChanged()
                    invalidate()
                    return true
                }

                val pointerIndex = event.findPointerIndex(downPointerId)
                if (pointerIndex < 0) return true
                val curX = event.getX(pointerIndex)
                val curY = event.getY(pointerIndex)
                val moved = hypot(curX - downX, curY - downY)

                if (moved > touchSlop) {
                    removeCallbacks(longPressRunnable)
                }

                val startId = dragStartIslandId
                if (startId != null && !longPressTriggered) {
                    val startIsland = islandById[startId]
                    if (startIsland != null) {
                        val candidate = resolveDragNeighborEdge(state, startIsland, curX, curY)
                        if (candidate != dragCandidateEdge) {
                            dragCandidateEdge = candidate
                            invalidate()
                        }
                    }
                    return true
                }

                // Single-finger pan when dragging on empty chart water (especially while zoomed)
                if (startId == null && (isPanning || moved > touchSlop * 1.15f)) {
                    isPanning = true
                    panX += curX - lastPanX
                    panY += curY - lastPanY
                    lastPanX = curX
                    lastPanY = curY
                    clampPan()
                    notifyViewportChanged()
                    invalidate()
                    return true
                }

                lastPanX = curX
                lastPanY = curY
                return true
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                val candidate = dragCandidateEdge
                val startId = dragStartIslandId
                dragCandidateEdge = null
                dragStartIslandId = null

                if (longPressTriggered) {
                    longPressTriggered = false
                    invalidate()
                    return true
                }

                if (isPanning) {
                    isPanning = false
                    invalidate()
                    return true
                }

                // 1. Completed drag from Island A toward valid orthogonal neighbor B
                if (candidate != null) {
                    selectedIslandId = null
                    clearClusterHighlight()
                    dispatchEdgeToggle(state, candidate)
                    invalidate()
                    return true
                }

                // 2. Tap interaction
                val moved = hypot(event.x - downX, event.y - downY)
                if (moved <= touchSlop * 1.4f) {
                    handleTap(state, event.x, event.y, startId)
                    performClick()
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                dragStartIslandId = null
                dragCandidateEdge = null
                isPanning = false
                longPressTriggered = false
                invalidate()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun handleTap(state: BoardState, x: Float, y: Float, downIslandId: Int?) {
        if (highlightedCluster.isNotEmpty()) {
            clearClusterHighlight()
        }

        val tappedIsland = downIslandId?.let { islandById[it] } ?: findIslandAt(x, y, hitMultiplier = 1.32f)
        if (tappedIsland != null) {
            val prevSelected = selectedIslandId
            if (prevSelected != null && prevSelected != tappedIsland.id) {
                val edge = state.puzzle.edgeBetween(prevSelected, tappedIsland.id)
                if (edge != null) {
                    selectedIslandId = null
                    dispatchEdgeToggle(state, edge)
                    return
                }
            }
            selectedIslandId = if (prevSelected == tappedIsland.id) null else tappedIsland.id
            return
        }

        // Not on an island -> check direct corridor tap between two visible orthogonal islands
        val tappedEdge = findEdgeAt(state, x, y)
        if (tappedEdge != null) {
            selectedIslandId = null
            dispatchEdgeToggle(state, tappedEdge)
            return
        }

        // Tapped empty chart water -> deselect
        selectedIslandId = null
    }

    private fun dispatchEdgeToggle(state: BoardState, edge: EdgeKey) {
        if (state.countOn(edge) == 0 && state.wouldCrossExisting(edge)) {
            triggerCrossingBlockedFlash(edge)
            listener?.onCrossingBlocked(edge)
        } else {
            listener?.onEdgeToggleRequested(edge)
        }
    }

    private fun findIslandAt(x: Float, y: Float, hitMultiplier: Float): Island? {
        val puzzle = boardState?.puzzle ?: return null
        val maxDist = (islandRadius() * hitMultiplier).coerceAtLeast(24f * density)
        var best: Island? = null
        var bestDist = maxDist
        for (island in puzzle.islands) {
            val d = hypot(x - screenX(island.col), y - screenY(island.row))
            if (d < bestDist) {
                bestDist = d
                best = island
            }
        }
        return best
    }

    private fun resolveDragNeighborEdge(
        state: BoardState,
        origin: Island,
        curX: Float,
        curY: Float
    ): EdgeKey? {
        val ox = screenX(origin.col)
        val oy = screenY(origin.row)
        val dx = curX - ox
        val dy = curY - oy
        val dist = hypot(dx, dy)
        val threshold = (scaledCell() * 0.34f).coerceAtLeast(16f * density)
        if (dist < threshold) return null

        val horizontal = abs(dx) >= abs(dy)
        val sign = if (horizontal) {
            if (dx > 0f) 1 else -1
        } else {
            if (dy > 0f) 1 else -1
        }

        for (edge in state.puzzle.validEdges) {
            if (edge.a != origin.id && edge.b != origin.id) continue
            val otherId = if (edge.a == origin.id) edge.b else edge.a
            val other = islandById[otherId] ?: continue
            if (horizontal && other.row == origin.row) {
                if ((other.col - origin.col) * sign > 0) return edge
            } else if (!horizontal && other.col == origin.col) {
                if ((other.row - origin.row) * sign > 0) return edge
            }
        }
        return null
    }

    private fun findEdgeAt(state: BoardState, x: Float, y: Float): EdgeKey? {
        val radius = islandRadius()
        val perpTolerance = (scaledCell() * 0.38f).coerceAtLeast(20f * density)
        var bestEdge: EdgeKey? = null
        var bestDist = perpTolerance

        for (edge in state.puzzle.validEdges) {
            val a = islandById[edge.a] ?: continue
            val b = islandById[edge.b] ?: continue
            val ax = screenX(a.col)
            val ay = screenY(a.row)
            val bx = screenX(b.col)
            val by = screenY(b.row)

            val dist = if (a.row == b.row) {
                val minX = min(ax, bx) + radius * 0.85f
                val maxX = max(ax, bx) - radius * 0.85f
                if (x in minX..maxX) abs(y - ay) else Float.MAX_VALUE
            } else if (a.col == b.col) {
                val minY = min(ay, by) + radius * 0.85f
                val maxY = max(ay, by) - radius * 0.85f
                if (y in minY..maxY) abs(x - ax) else Float.MAX_VALUE
            } else {
                Float.MAX_VALUE
            }

            if (dist < bestDist) {
                bestDist = dist
                bestEdge = edge
            }
        }
        return bestEdge
    }

    private fun averageX(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) sum += event.getX(i)
        return sum / event.pointerCount.coerceAtLeast(1)
    }

    private fun averageY(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) sum += event.getY(i)
        return sum / event.pointerCount.coerceAtLeast(1)
    }

    private fun startSatisfiedPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_DURATION_MS + 40L
            addUpdateListener {
                val now = System.currentTimeMillis()
                val itMap = pulseStartTimes.entries.iterator()
                while (itMap.hasNext()) {
                    if (now - itMap.next().value > PULSE_DURATION_MS) {
                        itMap.remove()
                    }
                }
                invalidate()
            }
            start()
        }
    }

    private fun startHintPulse() {
        hintPulseAnimator?.cancel()
        hintPulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                hintPulseFraction = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopHintPulse() {
        hintPulseAnimator?.cancel()
        hintPulseAnimator = null
        hintPulseFraction = 0f
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(longPressRunnable)
        pulseAnimator?.cancel()
        blockedFlashAnimator?.cancel()
        hintPulseAnimator?.cancel()
        tutorialAnimator?.cancel()
        resetViewportAnimator?.cancel()
    }

    companion object {
        private const val MIN_SCALE = 0.85f
        private const val MAX_SCALE = 3.2f
        private const val PULSE_DURATION_MS = 340L
    }
}
