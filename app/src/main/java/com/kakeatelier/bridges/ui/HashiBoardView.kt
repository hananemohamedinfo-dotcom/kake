package com.kakeatelier.bridges.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.HintStep
import com.kakeatelier.bridges.engine.Island
import com.kakeatelier.bridges.engine.PaperTheme
import com.kakeatelier.bridges.engine.Puzzle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom high-FPS studio drafting board view for KAKÉ V3.
 *
 * Features:
 * - 6 procedural chapter atmosphere canvas backdrops (Seigaiha waves, Bamboo Mist, Kumiko lattice,
 *   Alpine compass ticks, Sakura blossom watermarks, Midnight Observatory orbital arcs)
 * - 3D sculpted ceramic/stone island discs with dual-layer shadows, radial specular glaze sheen,
 *   live radial progress arc (currentDegree / targetDegree), satisfied metallic double rim + pip,
 *   and colorblind-accessible crimson dashed error halos
 * - Single & parallel double bridges with warm-brass anchor rivets
 * - BFS celebratory luminous completion wave sweeping across bridges and islands
 * - Fluid drag, tap-corridor, tap-island-to-neighbor, long-press cluster highlight, pinch/pan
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
    var allowPanZoom: Boolean = true
    var previewMode: Boolean = false
        set(value) {
            field = value
            isClickable = !value
            isFocusable = !value
            invalidate()
        }

    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var chapterSeason: ChapterSeason? = null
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
    private var dragPointerX: Float = 0f
    private var dragPointerY: Float = 0f
    private var isDraggingFromIsland: Boolean = false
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

    private var previousBridges: Map<EdgeKey, Int> = emptyMap()
    private val bridgeAnimStartTimes = HashMap<EdgeKey, Long>()
    private var bridgeDrawAnimator: ValueAnimator? = null

    private var blockedFlashEdge: EdgeKey? = null
    private var blockedFlashAlpha: Float = 0f
    private var blockedFlashAnimator: ValueAnimator? = null

    private var hintPulseFraction: Float = 0f
    private var hintPulseAnimator: ValueAnimator? = null

    // Interactive tutorial animated drag-arrow cue
    private var tutorialTargetEdge: EdgeKey? = null
    private var tutorialFlowFraction: Float = 0f
    private var tutorialAnimator: ValueAnimator? = null

    // Celebratory BFS completion wave state
    private var completionWaveProgress: Float = -1f
    private var completionWaveAnimator: ValueAnimator? = null
    private val completionIslandDepth = HashMap<Int, Float>()

    private var resetViewportAnimator: ValueAnimator? = null

    // Reusable geometry & shaders (zero allocations in onDraw)
    private val arcRect = RectF()
    private val motifRect = RectF()
    private val motifPath = Path()
    private val sheenMatrix = Matrix()
    private var lightSheenShader: RadialGradient = createSheenShader(isDark = false)
    private var darkSheenShader: RadialGradient = createSheenShader(isDark = true)
    private val corridorDashEffect = DashPathEffect(floatArrayOf(2.5f * density, 6.5f * density), 0f)
    private val tutorialDashEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
    private val sightlineDashEffect = DashPathEffect(floatArrayOf(4f * density, 5f * density), 0f)
    private val blockedDashEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
    private val previewBlockedDashEffect = DashPathEffect(floatArrayOf(5f * density, 5f * density), 0f)
    private val hintDashEffect = DashPathEffect(floatArrayOf(6f * density, 4.5f * density), 0f)
    private val errorDashEffect = DashPathEffect(floatArrayOf(4.5f * density, 3.5f * density), 0f)

    // Reusable Paints (zero allocations in onDraw)
    private val backdropStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val backdropFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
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
    private val bridgeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private val ambientShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val islandRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val progressArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val islandInnerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val pipFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pipStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val errorDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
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
                if (previewMode || !allowPanZoom) return false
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

    private fun createSheenShader(isDark: Boolean): RadialGradient {
        val highlight = if (isDark) 0x30FFFFFF else 0xA8FFFFFF.toInt()
        val mid = if (isDark) 0x0AFFFFFF else 0x1EFFFFFF
        val edge = if (isDark) 0x26000000 else 0x1218283C
        return RadialGradient(
            -0.34f,
            -0.34f,
            1.28f,
            intArrayOf(highlight, mid, edge),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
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
        ambientShadowPaint.color = ThemePalette.withAlpha(
            newPalette.rim,
            if (newPalette.isDark) 42 else 18
        )
        islandBevelPaint.color = ThemePalette.withAlpha(
            newPalette.rim,
            if (newPalette.isDark) 58 else 26
        )
        errorDashPaint.color = newPalette.errorCrimson
        blockedFlashPaint.color = newPalette.errorCrimson
        invalidate()
    }

    fun setChapterSeason(season: ChapterSeason?) {
        chapterSeason = season
        invalidate()
    }

    /**
     * Sweeps a luminous golden-emerald BFS cascade wave across all bridges and islands over ~650ms,
     * with subtle island scale-pop & glowing halos when a board is solved.
     */
    fun playCompletionWave(onComplete: (() -> Unit)? = null) {
        completionWaveAnimator?.cancel()
        val state = boardState
        if (state == null || state.puzzle.islands.isEmpty()) {
            completionWaveProgress = -1f
            onComplete?.invoke()
            return
        }

        // Compute BFS hop distance from the island closest to the geometric center of the grid
        val islands = state.puzzle.islands
        val centerCol = (state.puzzle.cols - 1) * 0.5f
        val centerRow = (state.puzzle.rows - 1) * 0.5f
        val startIsland = islands.minByOrNull {
            hypot((it.col - centerCol).toDouble(), (it.row - centerRow).toDouble())
        } ?: islands.first()

        val adj = HashMap<Int, MutableList<Int>>(islands.size * 2)
        for ((edge, count) in state.bridges) {
            if (count > 0) {
                adj.getOrPut(edge.a) { ArrayList(4) }.add(edge.b)
                adj.getOrPut(edge.b) { ArrayList(4) }.add(edge.a)
            }
        }

        val depthMap = HashMap<Int, Int>(islands.size * 2)
        val queue = ArrayDeque<Int>()
        depthMap[startIsland.id] = 0
        queue.addLast(startIsland.id)
        var maxDepth = 0

        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            val currD = depthMap[curr] ?: 0
            val neighbors = adj[curr] ?: continue
            for (next in neighbors) {
                if (!depthMap.containsKey(next)) {
                    val nd = currD + 1
                    depthMap[next] = nd
                    if (nd > maxDepth) maxDepth = nd
                    queue.addLast(next)
                }
            }
        }

        val denom = maxDepth.coerceAtLeast(1).toFloat()
        completionIslandDepth.clear()
        for (island in islands) {
            val d = depthMap[island.id]
            completionIslandDepth[island.id] = if (d != null) d / denom else 1f
        }

        var cancelled = false
        completionWaveProgress = 0f
        completionWaveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = COMPLETION_WAVE_DURATION_MS
            interpolator = DecelerateInterpolator(1.15f)
            addUpdateListener { anim ->
                completionWaveProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    completionWaveProgress = -1f
                    invalidate()
                    if (!cancelled) {
                        onComplete?.invoke()
                    }
                }
            })
            start()
        }
    }

    fun setBoardState(newState: BoardState, resetView: Boolean = false) {
        val puzzleChanged = boardState?.puzzle?.id != newState.puzzle.id
        val previousSatisfied = if (puzzleChanged) emptySet() else satisfiedIslandIds
        val oldBridges = if (puzzleChanged) emptyMap() else previousBridges

        boardState = newState
        if (puzzleChanged) {
            islandById = newState.puzzle.islands.associateBy { it.id }
            selectedIslandId = null
            highlightedCluster = emptySet()
            activeHint = null
            stopHintPulse()
            pulseStartTimes.clear()
            bridgeAnimStartTimes.clear()
            bridgeDrawAnimator?.cancel()
            completionWaveAnimator?.cancel()
            completionWaveProgress = -1f
            completionIslandDepth.clear()
        }

        // Trigger crisp 145ms bridge draw-in animation for newly added or upgraded bridges
        if (!puzzleChanged && !previewMode) {
            val now = System.currentTimeMillis()
            var addedAny = false
            for ((edge, newCount) in newState.bridges) {
                val oldCount = oldBridges[edge] ?: 0
                if (newCount > oldCount) {
                    bridgeAnimStartTimes[edge] = now
                    addedAny = true
                }
            }
            if (addedAny) {
                startBridgeDrawAnimation()
            }
        }
        previousBridges = newState.bridges.toMap()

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
    private fun islandRadius(): Float = scaledCell() * if (previewMode) 0.36f else 0.39f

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

    private fun resolveActiveSeason(): ChapterSeason {
        chapterSeason?.let { return it }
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
        canvas.drawColor(palette.canvas)

        // Subtle procedural paper grain speckles
        if (grainPoints.isNotEmpty()) {
            grainPaint.strokeWidth = 1.15f * density
            canvas.drawPoints(grainPoints, grainPaint)
        }

        // 0. Procedural chapter atmosphere corner/margin motifs
        drawChapterBackdrop(canvas, resolveActiveSeason())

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
            drawSelectionSightlines(canvas, state)
        }

        // 3. Placed bridges (single & parallel double) + brass anchor rivets + completion wave glow
        drawPlacedBridges(canvas, state, cell, radius)

        // 3b. Interactive tutorial animated drag cue
        val tutEdge = tutorialTargetEdge
        if (!previewMode && tutEdge != null) {
            drawTutorialCue(canvas, tutEdge, cell, radius)
        }

        // 4. Live drag candidate preview bridge or finger-following rubber-band line
        val candidate = dragCandidateEdge
        if (!previewMode && candidate != null) {
            drawCandidateBridgePreview(canvas, state, candidate, cell)
        } else if (!previewMode && isDraggingFromIsland) {
            dragStartIslandId?.let { startId ->
                drawFingerDragLine(canvas, startId, cell)
            }
        }

        // 5. Blocked crossing flash feedback
        val blocked = blockedFlashEdge
        if (!previewMode && blocked != null && blockedFlashAlpha > 0.01f) {
            drawBlockedFlash(canvas, blocked, cell)
        }

        // 6. Hint target span dashed guide
        val hint = activeHint
        if (!previewMode && hint != null) {
            drawHintEdgeGuide(canvas, hint, cell, radius)
        }

        // 7. 3D sculpted ceramic islands, live progress arcs, numerals, satisfied pulses & wave pop
        drawIslands(canvas, state, cell, radius)

        // 8. Hint primary island reticle
        if (!previewMode && hint != null) {
            drawHintIslandReticle(canvas, hint, radius)
        }
    }

    private fun drawChapterBackdrop(canvas: Canvas, season: ChapterSeason) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val strokeAlpha = if (palette.isDark) 52 else 38
        val accentAlpha = if (palette.isDark) 44 else 30
        backdropStrokePaint.color = ThemePalette.withAlpha(palette.bridge, strokeAlpha)
        backdropStrokePaint.strokeWidth = (if (previewMode) 0.9f else 1.25f) * density
        backdropFillPaint.color = ThemePalette.withAlpha(palette.brassPin, accentAlpha)

        when (season) {
            ChapterSeason.KYOTO_HARBOR -> drawSeigaihaWaves(canvas, w, h)
            ChapterSeason.BAMBOO_MIST -> drawBambooStalks(canvas, w, h)
            ChapterSeason.AMBER_LANTERN -> drawKumikoLattice(canvas, w, h)
            ChapterSeason.ALPINE_BLUEPRINT -> drawAlpineCompass(canvas, w, h)
            ChapterSeason.SAKURA_DAWN -> drawSakuraWatermarks(canvas, w, h)
            ChapterSeason.MIDNIGHT_OBSERVATORY -> drawObservatoryArcs(canvas, w, h)
        }
    }

    private fun drawSeigaihaWaves(canvas: Canvas, w: Float, h: Float) {
        val unit = min(w, h) * (if (previewMode) 0.16f else 0.115f)
        // Bottom-left concentric wave scallops
        for (row in 0..1) {
            val y = h - row * unit * 0.58f
            val xOffset = if (row % 2 == 0) 0f else unit * 0.85f
            for (col in 0..2) {
                val cx = xOffset + col * unit * 1.7f
                for (ring in 1..3) {
                    val r = unit * (0.34f * ring)
                    motifRect.set(cx - r, y - r, cx + r, y + r)
                    canvas.drawArc(motifRect, 180f, 180f, false, backdropStrokePaint)
                }
            }
        }
        // Top-right mirrored wave scallops
        for (col in 0..1) {
            val cx = w - col * unit * 1.65f - unit * 0.35f
            val cy = unit * 0.15f
            for (ring in 1..3) {
                val r = unit * (0.32f * ring)
                motifRect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawArc(motifRect, 0f, 180f, false, backdropStrokePaint)
            }
        }
    }

    private fun drawBambooStalks(canvas: Canvas, w: Float, h: Float) {
        val margin = min(w, h) * 0.045f
        val seg = h * 0.22f
        val stalkPositions = floatArrayOf(margin, margin * 2.1f, w - margin * 1.3f)
        for (idx in stalkPositions.indices) {
            val sx = stalkPositions[idx]
            val tilt = if (idx == 1) 4f * density else -3f * density
            backdropStrokePaint.strokeWidth = (if (idx == 0) 1.6f else 1.15f) * density
            canvas.drawLine(sx, h * 0.08f, sx + tilt, h * 0.92f, backdropStrokePaint)
            var ny = h * 0.18f + (idx * seg * 0.27f)
            while (ny < h * 0.88f) {
                val t = (ny - h * 0.08f) / (h * 0.84f)
                val cx = sx + tilt * t
                // Bamboo internode joint
                canvas.drawLine(cx - 4.5f * density, ny, cx + 4.5f * density, ny, backdropStrokePaint)
                // Delicate bamboo leaf stroke
                val dir = if (idx == 2) -1f else 1f
                val leafLen = (if (previewMode) 12f else 22f) * density
                canvas.drawLine(cx, ny, cx + dir * leafLen, ny - leafLen * 0.55f, backdropStrokePaint)
                canvas.drawLine(cx, ny + 3f * density, cx + dir * leafLen * 0.72f, ny - leafLen * 0.12f, backdropStrokePaint)
                ny += seg
            }
        }
    }

    private fun drawKumikoLattice(canvas: Canvas, w: Float, h: Float) {
        val step = min(w, h) * (if (previewMode) 0.14f else 0.095f)
        // Top-left geometric kumiko diamonds
        for (i in 0..2) {
            for (j in 0..(2 - i)) {
                val cx = step * (0.6f + i * 1.15f)
                val cy = step * (0.6f + j * 1.15f)
                drawKumikoDiamond(canvas, cx, cy, step * 0.48f)
            }
        }
        // Bottom-right geometric kumiko diamonds
        for (i in 0..2) {
            for (j in 0..(2 - i)) {
                val cx = w - step * (0.6f + i * 1.15f)
                val cy = h - step * (0.6f + j * 1.15f)
                drawKumikoDiamond(canvas, cx, cy, step * 0.48f)
            }
        }
    }

    private fun drawKumikoDiamond(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        motifPath.reset()
        motifPath.moveTo(cx, cy - r)
        motifPath.lineTo(cx + r, cy)
        motifPath.lineTo(cx, cy + r)
        motifPath.lineTo(cx - r, cy)
        motifPath.close()
        canvas.drawPath(motifPath, backdropStrokePaint)
        canvas.drawLine(cx - r * 0.55f, cy, cx + r * 0.55f, cy, backdropStrokePaint)
        canvas.drawLine(cx, cy - r * 0.55f, cx, cy + r * 0.55f, backdropStrokePaint)
    }

    private fun drawAlpineCompass(canvas: Canvas, w: Float, h: Float) {
        val r = min(w, h) * (if (previewMode) 0.24f else 0.17f)
        // Top-right drafting protractor arc + calibrated degree ticks
        val trX = w - r * 0.12f
        val trY = r * 0.12f
        motifRect.set(trX - r, trY - r, trX + r, trY + r)
        canvas.drawArc(motifRect, 90f, 90f, false, backdropStrokePaint)
        motifRect.set(trX - r * 0.72f, trY - r * 0.72f, trX + r * 0.72f, trY + r * 0.72f)
        canvas.drawArc(motifRect, 90f, 90f, false, backdropStrokePaint)

        for (deg in 90..180 step 15) {
            val rad = deg * PI / 180.0
            val inner = if (deg % 30 == 0) r * 0.80f else r * 0.88f
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            canvas.drawLine(
                trX + cosA * inner,
                trY + sinA * inner,
                trX + cosA * r,
                trY + sinA * r,
                backdropStrokePaint
            )
        }

        // Bottom-left architectural crosshair & compass arc
        val blX = r * 0.12f
        val blY = h - r * 0.12f
        motifRect.set(blX - r * 0.85f, blY - r * 0.85f, blX + r * 0.85f, blY + r * 0.85f)
        canvas.drawArc(motifRect, 270f, 90f, false, backdropStrokePaint)
        val cross = r * 0.26f
        canvas.drawLine(blX + r * 0.22f, blY - r * 0.35f, blX + r * 0.22f + cross, blY - r * 0.35f, backdropStrokePaint)
        canvas.drawLine(blX + r * 0.22f + cross * 0.5f, blY - r * 0.35f - cross * 0.5f, blX + r * 0.22f + cross * 0.5f, blY - r * 0.35f + cross * 0.5f, backdropStrokePaint)
    }

    private fun drawSakuraWatermarks(canvas: Canvas, w: Float, h: Float) {
        val petalR = min(w, h) * (if (previewMode) 0.12f else 0.085f)
        drawSakuraBlossom(canvas, w - petalR * 1.15f, petalR * 1.15f, petalR, 14f)
        drawSakuraBlossom(canvas, petalR * 1.25f, h - petalR * 1.2f, petalR * 0.85f, -22f)
        // Subtle drifting single petal accents
        canvas.drawCircle(w * 0.18f, h * 0.12f, 2.2f * density, backdropFillPaint)
        canvas.drawCircle(w * 0.84f, h * 0.86f, 2.6f * density, backdropFillPaint)
    }

    private fun drawSakuraBlossom(canvas: Canvas, cx: Float, cy: Float, radius: Float, rotationDeg: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotationDeg)
        for (i in 0 until 5) {
            motifPath.reset()
            motifPath.moveTo(0f, -radius * 0.18f)
            motifPath.quadTo(radius * 0.42f, -radius * 0.52f, radius * 0.14f, -radius)
            motifPath.lineTo(0f, -radius * 0.84f)
            motifPath.lineTo(-radius * 0.14f, -radius)
            motifPath.quadTo(-radius * 0.42f, -radius * 0.52f, 0f, -radius * 0.18f)
            motifPath.close()
            canvas.drawPath(motifPath, backdropStrokePaint)
            canvas.rotate(72f)
        }
        canvas.drawCircle(0f, 0f, radius * 0.14f, backdropFillPaint)
        canvas.restore()
    }

    private fun drawObservatoryArcs(canvas: Canvas, w: Float, h: Float) {
        val r = min(w, h) * (if (previewMode) 0.28f else 0.22f)
        // Upper-right orbital arcs
        val ox = w * 0.94f
        val oy = h * 0.08f
        motifRect.set(ox - r, oy - r, ox + r, oy + r)
        canvas.drawArc(motifRect, 80f, 110f, false, backdropStrokePaint)
        motifRect.set(ox - r * 0.65f, oy - r * 0.65f, ox + r * 0.65f, oy + r * 0.65f)
        canvas.drawArc(motifRect, 95f, 95f, false, backdropStrokePaint)

        // Lower-left celestial meridian
        val lx = w * 0.06f
        val ly = h * 0.92f
        motifRect.set(lx - r * 0.85f, ly - r * 0.85f, lx + r * 0.85f, ly + r * 0.85f)
        canvas.drawArc(motifRect, 260f, 105f, false, backdropStrokePaint)

        // 4-point star sparkles
        val starR = (if (previewMode) 4f else 6f) * density
        drawFourPointStar(canvas, w * 0.82f, h * 0.13f, starR)
        drawFourPointStar(canvas, w * 0.14f, h * 0.85f, starR * 0.85f)
        drawFourPointStar(canvas, w * 0.11f, h * 0.16f, starR * 0.6f)
        canvas.drawCircle(w * 0.74f, h * 0.08f, 1.8f * density, backdropFillPaint)
        canvas.drawCircle(w * 0.24f, h * 0.91f, 1.8f * density, backdropFillPaint)
    }

    private fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        motifPath.reset()
        motifPath.moveTo(cx, cy - r)
        motifPath.quadTo(cx, cy, cx + r, cy)
        motifPath.quadTo(cx, cy, cx, cy + r)
        motifPath.quadTo(cx, cy, cx - r, cy)
        motifPath.quadTo(cx, cy, cx, cy - r)
        motifPath.close()
        canvas.drawPath(motifPath, backdropFillPaint)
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
            canvas.drawLine(left, top, left + tick, top, frameTickPaint)
            canvas.drawLine(left, top, left, top + tick, frameTickPaint)
            canvas.drawLine(right - tick, top, right, top, frameTickPaint)
            canvas.drawLine(right, top, right, top + tick, frameTickPaint)
            canvas.drawLine(left, bottom, left + tick, bottom, frameTickPaint)
            canvas.drawLine(left, bottom - tick, left, bottom, frameTickPaint)
            canvas.drawLine(right - tick, bottom, right, bottom, frameTickPaint)
            canvas.drawLine(right, bottom - tick, right, bottom, frameTickPaint)
        }
    }

    private fun drawCorridorGuides(canvas: Canvas, state: BoardState, radius: Float) {
        corridorDotPaint.strokeWidth = (1.35f * density).coerceAtLeast(1f)
        corridorDotPaint.pathEffect = corridorDashEffect
        val inset = radius * 1.14f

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
        tutorialTrackPaint.pathEffect = tutorialDashEffect
        canvas.drawLine(sx, sy, ex, ey, tutorialTrackPaint)
        tutorialTrackPaint.pathEffect = null

        val t = tutorialFlowFraction
        val gx = sx + (ex - sx) * t
        val gy = sy + (ey - sy) * t
        val fadeAlpha = (sin(t * PI).toFloat() * 235f).toInt().coerceIn(30, 235)
        tutorialDotPaint.color = ThemePalette.withAlpha(palette.brassPin, fadeAlpha)
        canvas.drawCircle(gx, gy, (8f * density).coerceIn(6f * density, radius * 0.45f), tutorialDotPaint)
        tutorialDotPaint.color = ThemePalette.withAlpha(palette.surfaceTile, fadeAlpha)
        canvas.drawCircle(gx, gy, 3.2f * density, tutorialDotPaint)
    }

    private fun drawSelectionSightlines(canvas: Canvas, state: BoardState) {
        val activeId = dragStartIslandId ?: selectedIslandId ?: return
        val origin = islandById[activeId] ?: return
        sightlinePaint.strokeWidth = (1.5f * density).coerceAtLeast(1.2f)
        sightlinePaint.pathEffect = sightlineDashEffect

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
        val strokeW = (cell * if (previewMode) 0.085f else 0.084f)
            .coerceIn(1.8f * density, 5.4f * density)
        val doubleOffset = (cell * 0.098f).coerceIn(2.6f * density, 6.4f * density)
        val pinRadius = (strokeW * 0.56f).coerceIn(1.5f * density, 3.3f * density)
        val inset = radius * 0.96f

        bridgePaint.strokeWidth = strokeW
        clusterBridgePaint.strokeWidth = strokeW * 2.5f
        val waveActive = completionWaveProgress >= 0f
        val nowMs = System.currentTimeMillis()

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

            val fullSx = ax + ux * inset
            val fullSy = ay + uy * inset
            val fullEx = bx - ux * inset
            val fullEy = by - uy * inset

            // Smooth center-outward bridge draw-in animation (145ms) for newly placed spans
            val animStart = bridgeAnimStartTimes[edge]
            val drawFrac = if (animStart != null && !previewMode) {
                val raw = ((nowMs - animStart).toFloat() / BRIDGE_DRAW_DURATION_MS).coerceIn(0f, 1f)
                1f - (1f - raw) * (1f - raw) * (1f - raw) // cubic ease-out
            } else {
                1f
            }
            val midX = (fullSx + fullEx) * 0.5f
            val midY = (fullSy + fullEy) * 0.5f
            val sx = midX + (fullSx - midX) * drawFrac
            val sy = midY + (fullSy - midY) * drawFrac
            val ex = midX + (fullEx - midX) * drawFrac
            val ey = midY + (fullEy - midY) * drawFrac

            // Luminous brass cluster aura on long-press highlight
            val inCluster = highlightedCluster.isNotEmpty() &&
                edge.a in highlightedCluster && edge.b in highlightedCluster
            if (inCluster) {
                canvas.drawLine(sx, sy, ex, ey, clusterBridgePaint)
            }

            // Celebratory BFS wave golden-emerald glow on bridges
            var waveGlow = 0f
            if (waveActive) {
                val depthA = completionIslandDepth[edge.a] ?: 0f
                val depthB = completionIslandDepth[edge.b] ?: 0f
                val edgeStart = min(depthA, depthB) * 0.62f
                val local = ((completionWaveProgress - edgeStart) / 0.36f).coerceIn(0f, 1f)
                if (local > 0f && local < 1f) {
                    waveGlow = sin(local * PI).toFloat()
                }
            }

            if (waveGlow > 0.02f) {
                bridgeGlowPaint.strokeWidth = strokeW * (2.3f + waveGlow * 0.9f)
                bridgeGlowPaint.color = ThemePalette.withAlpha(
                    palette.brassPin,
                    (waveGlow * 170f).toInt().coerceIn(0, 255)
                )
                if (count == 1) {
                    canvas.drawLine(sx, sy, ex, ey, bridgeGlowPaint)
                } else {
                    canvas.drawLine(sx + px * doubleOffset, sy + py * doubleOffset, ex + px * doubleOffset, ey + py * doubleOffset, bridgeGlowPaint)
                    canvas.drawLine(sx - px * doubleOffset, sy - py * doubleOffset, ex - px * doubleOffset, ey - py * doubleOffset, bridgeGlowPaint)
                }
            }

            bridgePaint.color = if (waveGlow > 0.25f) palette.satisfiedRim else palette.bridge

            if (count == 1) {
                canvas.drawLine(sx, sy, ex, ey, bridgePaint)
                if (!previewMode && drawFrac > 0.85f) {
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
                if (!previewMode && drawFrac > 0.85f) {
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
        bridgePaint.color = palette.bridge
    }

    private fun drawCandidateBridgePreview(
        canvas: Canvas,
        state: BoardState,
        edge: EdgeKey,
        cell: Float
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
        bridgePreviewPaint.pathEffect = if (blocked) previewBlockedDashEffect else null
        canvas.drawLine(ax, ay, bx, by, bridgePreviewPaint)
        bridgePreviewPaint.pathEffect = null
    }

    private fun drawFingerDragLine(canvas: Canvas, startIslandId: Int, cell: Float) {
        val a = islandById[startIslandId] ?: return
        val ax = screenX(a.col)
        val ay = screenY(a.row)
        bridgePreviewPaint.color = ThemePalette.withAlpha(palette.brassPin, 195)
        bridgePreviewPaint.strokeWidth = (cell * 0.09f).coerceIn(2.2f * density, 5.0f * density)
        bridgePreviewPaint.pathEffect = null
        canvas.drawLine(ax, ay, dragPointerX, dragPointerY, bridgePreviewPaint)

        val tipRadius = (cell * 0.11f).coerceIn(4f * density, 9f * density)
        val prevStyle = bridgePreviewPaint.style
        bridgePreviewPaint.style = Paint.Style.FILL
        bridgePreviewPaint.color = ThemePalette.withAlpha(palette.brassPin, 140)
        canvas.drawCircle(dragPointerX, dragPointerY, tipRadius, bridgePreviewPaint)
        bridgePreviewPaint.style = prevStyle
    }

    private fun drawBlockedFlash(canvas: Canvas, edge: EdgeKey, cell: Float) {
        val a = islandById[edge.a] ?: return
        val b = islandById[edge.b] ?: return
        val shake = sin(blockedFlashAlpha * 4f * PI).toFloat() * 4.5f * density * blockedFlashAlpha
        val isHorizontal = a.row == b.row
        val ox = if (isHorizontal) 0f else shake
        val oy = if (isHorizontal) shake else 0f
        blockedFlashPaint.alpha = (blockedFlashAlpha * 235).toInt().coerceIn(0, 255)
        blockedFlashPaint.strokeWidth = (cell * 0.098f).coerceIn(2.6f * density, 5.2f * density)
        blockedFlashPaint.pathEffect = blockedDashEffect
        canvas.drawLine(
            screenX(a.col) + ox,
            screenY(a.row) + oy,
            screenX(b.col) + ox,
            screenY(b.row) + oy,
            blockedFlashPaint
        )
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
        hintReticlePaint.pathEffect = hintDashEffect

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
        val rimStroke = (cell * if (previewMode) 0.052f else 0.050f)
            .coerceIn(1.3f * density, 2.9f * density)
        val progressStroke = (rimStroke * 1.45f).coerceIn(2.2f * density, 4.2f * density)
        val shadowOffX = (1.3f * density) * zoomScale.coerceAtMost(1.4f)
        val shadowOffY = (2.6f * density) * zoomScale.coerceAtMost(1.4f)
        val now = System.currentTimeMillis()
        val activeSheen = if (palette.isDark) darkSheenShader else lightSheenShader
        islandSheenPaint.shader = activeSheen
        val waveActive = completionWaveProgress >= 0f

        numeralPaint.textSize = (radius * 1.12f).coerceIn(8.5f * density, 34f * density)
        val fm = numeralPaint.fontMetrics
        val textCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        for (island in state.puzzle.islands) {
            val cx = screenX(island.col)
            val cy = screenY(island.row)

            val currentDeg = state.currentDegree(island.id)
            val targetDeg = island.targetDegree.coerceAtLeast(1)
            val isSatisfied = currentDeg == island.targetDegree
            val isOver = currentDeg > island.targetDegree
            val isSelected = !previewMode && (island.id == selectedIslandId || island.id == dragStartIslandId)
            val isClustered = !previewMode && island.id in highlightedCluster

            // Satisfied subtle ripple wave + 8-point golden-emerald spark burst
            val pulseStart = pulseStartTimes[island.id]
            var scaleBoost = 1f
            if (pulseStart != null && !previewMode) {
                val elapsed = (now - pulseStart).toFloat()
                val progress = (elapsed / PULSE_DURATION_MS).coerceIn(0f, 1f)
                if (progress < 1f) {
                    val eased = 1f - (1f - progress) * (1f - progress)
                    pulseRingPaint.color = ThemePalette.withAlpha(
                        palette.satisfiedRim,
                        ((1f - eased) * 195f).toInt().coerceIn(0, 255)
                    )
                    pulseRingPaint.strokeWidth = 2.4f * density * (1f - eased * 0.45f)
                    canvas.drawCircle(cx, cy, radius * (1.02f + eased * 0.58f), pulseRingPaint)

                    // 8 tiny radial studio sparks bursting cleanly from rim
                    val sparkAlpha = ((1f - progress) * 235f).toInt().coerceIn(0, 255)
                    val sparkDist = radius * (1.08f + eased * 0.62f)
                    val sparkR = (2.4f * density) * (1f - eased * 0.6f)
                    for (sIdx in 0 until 8) {
                        val ang = (sIdx * 45.0 + 22.5) * PI / 180.0
                        pipFillPaint.color = ThemePalette.withAlpha(
                            if (sIdx % 2 == 0) palette.brassPin else palette.satisfiedRim,
                            sparkAlpha
                        )
                        canvas.drawCircle(
                            cx + cos(ang).toFloat() * sparkDist,
                            cy + sin(ang).toFloat() * sparkDist,
                            sparkR,
                            pipFillPaint
                        )
                    }
                    scaleBoost = 1f + 0.095f * sin(progress * PI).toFloat()
                }
            }

            // Celebratory BFS completion wave island scale-pop & golden-emerald halo
            var wavePop = 0f
            if (waveActive) {
                val depth = completionIslandDepth[island.id] ?: 0f
                val startT = depth * 0.65f
                val local = ((completionWaveProgress - startT) / 0.34f).coerceIn(0f, 1f)
                if (local > 0f && local < 1f) {
                    wavePop = sin(local * PI).toFloat()
                    scaleBoost *= (1f + 0.12f * wavePop)
                    pulseRingPaint.color = ThemePalette.withAlpha(
                        palette.brassPin,
                        ((1f - local) * 205f).toInt().coerceIn(0, 255)
                    )
                    pulseRingPaint.strokeWidth = (2.6f * density) * (1f - local * 0.45f)
                    canvas.drawCircle(cx, cy, radius * (1.04f + local * 0.58f), pulseRingPaint)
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

            // 1. Multi-layer directional ceramic drop shadow (soft ambient + crisp contact)
            canvas.drawCircle(cx + shadowOffX * 0.55f, cy + shadowOffY * 1.55f, r * 1.035f, ambientShadowPaint)
            canvas.drawCircle(cx + shadowOffX, cy + shadowOffY, r, islandShadowPaint)

            // 2. Ceramic glaze base fill
            islandFillPaint.color = when {
                isOver -> palette.errorFill
                isSatisfied -> palette.satisfiedFill
                else -> palette.surfaceTile
            }
            canvas.drawCircle(cx, cy, r, islandFillPaint)

            // 3. Subtle top-left radial specular ceramic sheen (zero-allocation Matrix transform)
            sheenMatrix.setScale(r, r)
            sheenMatrix.postTranslate(cx, cy)
            activeSheen.setLocalMatrix(sheenMatrix)
            canvas.drawCircle(cx, cy, r, islandSheenPaint)

            // 4. Subtle bottom-right inner bevel arc for 3D stone/ceramic tactile depth
            val bevelR = r - rimStroke * 0.85f
            if (bevelR > 2f) {
                arcRect.set(cx - bevelR, cy - bevelR, cx + bevelR, cy + bevelR)
                islandBevelPaint.strokeWidth = (1.1f * density).coerceAtMost(rimStroke * 0.8f)
                canvas.drawArc(arcRect, 18f, 92f, false, islandBevelPaint)
            }

            // 5. Crisp outer rim (softened slightly when showing partial live radial progress arc)
            val hasPartialProgress = currentDeg > 0 && !isSatisfied && !isOver
            islandRimPaint.strokeWidth = rimStroke
            islandRimPaint.color = when {
                isOver -> palette.errorCrimson
                isSatisfied -> if (wavePop > 0.25f) palette.brassPin else palette.satisfiedRim
                isSelected -> palette.brassPin
                hasPartialProgress -> ThemePalette.withAlpha(palette.rim, if (palette.isDark) 115 else 85)
                else -> palette.rim
            }
            canvas.drawCircle(cx, cy, r, islandRimPaint)

            // 6. LIVE RADIAL PROGRESS ARC (sweeps from -90° proportional to currentDegree / targetDegree)
            if (hasPartialProgress) {
                val fraction = (currentDeg.toFloat() / targetDeg.toFloat()).coerceIn(0f, 1f)
                val sweep = 360f * fraction
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                progressArcPaint.strokeWidth = progressStroke
                progressArcPaint.color = palette.bridge
                canvas.drawArc(arcRect, -90f, sweep, false, progressArcPaint)

                // Gleaming leading bead at arc tip
                if (!previewMode) {
                    val tipRad = (-90.0 + sweep) * PI / 180.0
                    val tx = cx + cos(tipRad).toFloat() * r
                    val ty = cy + sin(tipRad).toFloat() * r
                    progressTipPaint.color = palette.brassPin
                    canvas.drawCircle(tx, ty, progressStroke * 0.52f, progressTipPaint)
                }
            }

            // 7. Satisfied ceramic jewel inner metallic highlight ring (clean, zero awkward corner dot)
            if (isSatisfied) {
                islandInnerRingPaint.strokeWidth = (1.35f * density).coerceAtLeast(1f)
                islandInnerRingPaint.color = ThemePalette.withAlpha(
                    if (wavePop > 0.25f) palette.brassPin else palette.satisfiedNumeral,
                    if (wavePop > 0.25f) 210 else 92
                )
                canvas.drawCircle(cx, cy, r * 0.80f, islandInnerRingPaint)
            }

            // 8. Colorblind accessibility: dashed crimson halo on over-connected islands
            if (isOver && !previewMode) {
                errorDashPaint.strokeWidth = 2.0f * density
                errorDashPaint.pathEffect = errorDashEffect
                canvas.drawCircle(cx, cy, r + 3.6f * density, errorDashPaint)
                errorDashPaint.pathEffect = null
            }

            // 9. Crisp bold tabular numeral (pure high-contrast white on satisfied jewel glaze)
            numeralPaint.color = when {
                isOver -> palette.errorCrimson
                isSatisfied -> palette.satisfiedNumeral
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
                dragPointerX = event.x
                dragPointerY = event.y
                isDraggingFromIsland = false

                val hitIsland = findIslandAt(event.x, event.y, hitMultiplier = 1.38f)
                dragStartIslandId = hitIsland?.id
                if (hitIsland != null) {
                    postDelayed(longPressRunnable, longPressTimeoutMs)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!allowPanZoom) return true
                removeCallbacks(longPressRunnable)
                dragStartIslandId = null
                dragCandidateEdge = null
                isDraggingFromIsland = false
                isPanning = true
                lastPanX = averageX(event)
                lastPanY = averageY(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    if (!allowPanZoom) return true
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
                    dragPointerX = curX
                    dragPointerY = curY
                    if (moved > touchSlop * 0.6f) {
                        isDraggingFromIsland = true
                    }
                    val startIsland = islandById[startId]
                    if (startIsland != null) {
                        val candidate = resolveDragNeighborEdge(state, startIsland, curX, curY)
                        if (candidate != dragCandidateEdge) {
                            dragCandidateEdge = candidate
                        }
                    }
                    if (isDraggingFromIsland) {
                        invalidate()
                    }
                    return true
                }

                if (allowPanZoom && startId == null && (isPanning || moved > touchSlop * 1.15f)) {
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
                isDraggingFromIsland = false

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

                if (candidate != null) {
                    selectedIslandId = null
                    clearClusterHighlight()
                    dispatchEdgeToggle(state, candidate)
                    invalidate()
                    return true
                }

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
                isDraggingFromIsland = false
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

        val tappedEdge = findEdgeAt(state, x, y)
        if (tappedEdge != null) {
            selectedIslandId = null
            dispatchEdgeToggle(state, tappedEdge)
            return
        }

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

    private fun startBridgeDrawAnimation() {
        bridgeDrawAnimator?.cancel()
        bridgeDrawAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BRIDGE_DRAW_DURATION_MS + 35L
            addUpdateListener {
                val now = System.currentTimeMillis()
                val itMap = bridgeAnimStartTimes.entries.iterator()
                while (itMap.hasNext()) {
                    if (now - itMap.next().value > BRIDGE_DRAW_DURATION_MS) {
                        itMap.remove()
                    }
                }
                invalidate()
            }
            start()
        }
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
        bridgeDrawAnimator?.cancel()
        blockedFlashAnimator?.cancel()
        hintPulseAnimator?.cancel()
        tutorialAnimator?.cancel()
        completionWaveAnimator?.cancel()
        resetViewportAnimator?.cancel()
    }

    companion object {
        private const val MIN_SCALE = 0.85f
        private const val MAX_SCALE = 3.2f
        private const val PULSE_DURATION_MS = 380L
        private const val BRIDGE_DRAW_DURATION_MS = 145L
        private const val COMPLETION_WAVE_DURATION_MS = 650L
    }
}
