package com.kakeatelier.bridges

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.kakeatelier.bridges.analytics.AnalyticsTracker
import com.kakeatelier.bridges.audio.TactileAudioEngine
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityTutorialBinding
import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.Island
import com.kakeatelier.bridges.engine.Puzzle
import com.kakeatelier.bridges.ui.HashiBoardView
import com.kakeatelier.bridges.ui.ThemePalette

/**
 * Hands-on 4-step interactive playable tutorial.
 * New players learn drag/tap, double bridges, island numbers, and single-network connectivity
 * directly on tiny 2-to-4 island boards with animated gliding cues.
 */
class TutorialActivity : AppCompatActivity(), HashiBoardView.BoardInteractionListener {

    private data class Lesson(
        val titleRes: Int,
        val bodyRes: Int,
        val hintStatusRes: Int,
        val puzzle: Puzzle
    )

    private lateinit var binding: ActivityTutorialBinding
    private lateinit var progressRepo: ProgressRepository
    private lateinit var audioEngine: TactileAudioEngine
    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO

    private lateinit var lessons: List<Lesson>
    private var currentStepIndex: Int = 0
    private var boardState: BoardState? = null
    private var stepCompleted: Boolean = false
    private var launchZenAfterFinish: Boolean = false
    private var launchCampaignLevel1AfterFinish: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityTutorialBinding.inflate(layoutInflater)
        setContentView(binding.root)

        launchZenAfterFinish = intent.getBooleanExtra(EXTRA_LAUNCH_ZEN_AFTER, false)
        launchCampaignLevel1AfterFinish = intent.getBooleanExtra(EXTRA_LAUNCH_CAMPAIGN_LEVEL_1, false)
        audioEngine = TactileAudioEngine()
        lessons = buildLessons()

        binding.tutBoardView.listener = this
        binding.tutBoardView.allowPanZoom = false
        applyTheme()
        setupControls()
        loadLesson(0)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    override fun onDestroy() {
        audioEngine.release()
        super.onDestroy()
    }

    private fun setupControls() {
        binding.btnTutBack.setOnClickListener { finish() }
        binding.btnTutSkip.setOnClickListener {
            progressRepo.setTutorialSeen(true)
            completeAndExit()
        }
        binding.btnTutAction.setOnClickListener {
            if (currentStepIndex < lessons.lastIndex) {
                loadLesson(currentStepIndex + 1)
            } else {
                progressRepo.setTutorialSeen(true)
                completeAndExit()
            }
        }
    }

    private fun completeAndExit() {
        AnalyticsTracker.logTutorialCompleted()
        when {
            launchCampaignLevel1AfterFinish -> {
                startActivity(GameActivity.createCampaignIntent(this, 1))
            }
            launchZenAfterFinish -> {
                val seed = progressRepo.nextPuzzleSeed(Difficulty.ZEN)
                startActivity(GameActivity.createPracticeIntent(this, Difficulty.ZEN, seed))
            }
        }
        finish()
    }

    private fun applyTheme() {
        palette = ThemePalette.forTheme(progressRepo.getSelectedTheme())
        palette.applySystemBars(this)

        binding.tutorialRoot.setBackgroundColor(palette.canvas)
        binding.btnTutBack.setColorFilter(palette.numeral)
        binding.tvTutStepCounter.setTextColor(palette.mutedText)
        binding.btnTutSkip.setTextColor(palette.mutedText)

        binding.tutProgressBar.progressTintList = ColorStateList.valueOf(palette.primaryButton)
        binding.tutProgressBar.progressBackgroundTintList = ColorStateList.valueOf(palette.gridLine)

        binding.tutPromptCard.background = palette.sculptedCard(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 14f,
            strokeWidthDp = 1f
        )
        binding.tvTutTitle.setTextColor(palette.numeral)
        binding.tvTutBody.setTextColor(palette.mutedText)

        binding.tutBoardView.applyPalette(palette)
        binding.tutStampOverlay.applyPalette(palette)

        binding.tutFooter.setBackgroundColor(palette.surfaceTile)
        binding.tvTutStatusPill.setTextColor(palette.mutedText)
        binding.btnTutAction.setTextColor(palette.onPrimaryButton)
        binding.btnTutAction.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 12f,
            strokeWidthDp = 0f
        )
    }

    private fun loadLesson(index: Int) {
        currentStepIndex = index
        stepCompleted = false
        val lesson = lessons[index]

        binding.tutProgressBar.progress = index + 1
        binding.tvTutStepCounter.text = getString(R.string.kake_tut_step_counter, index + 1, lessons.size)
        binding.tvTutTitle.setText(lesson.titleRes)
        binding.tvTutBody.setText(lesson.bodyRes)
        binding.tvTutStatusPill.setText(lesson.hintStatusRes)
        binding.tvTutStatusPill.setTextColor(palette.mutedText)
        binding.btnTutAction.visibility = View.GONE
        binding.tutStampOverlay.hideStamp()

        val state = BoardState(puzzle = lesson.puzzle)
        boardState = state
        binding.tutBoardView.setBoardState(state, resetView = true)
        updateAnimatedGuide(state)
    }

    private fun updateAnimatedGuide(state: BoardState) {
        if (state.isSolved()) {
            binding.tutBoardView.setTutorialTargetEdge(null)
            return
        }
        // Highlight the first edge that still needs bridges to match the verified lesson solution
        val nextNeeded = state.puzzle.solution.entries.firstOrNull { (edge, target) ->
            state.countOn(edge) != target
        }?.key
        binding.tutBoardView.setTutorialTargetEdge(nextNeeded)
    }

    override fun onEdgeToggleRequested(edge: EdgeKey) {
        val current = boardState ?: return
        if (stepCompleted) return

        val next = current.toggleBridge(edge) ?: return
        boardState = next
        binding.tutBoardView.setBoardState(next)

        val count = next.countOn(edge)
        if (progressRepo.isSoundEnabled()) {
            when {
                next.isIslandSatisfied(edge.a) || next.isIslandSatisfied(edge.b) -> audioEngine.playIslandSatisfied()
                count == 1 -> audioEngine.playBridgeSingle()
                count == 2 -> audioEngine.playBridgeDouble()
                else -> audioEngine.playBridgeErase()
            }
        }
        if (progressRepo.isHapticsEnabled()) {
            val h = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && next.isSolved()) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            binding.tutBoardView.performHapticFeedback(h)
        }

        // Dynamic nudge on Lesson 2 after first bridge is placed
        if (currentStepIndex == 1 && count == 1 && !next.isSolved()) {
            binding.tvTutStatusPill.setText(R.string.kake_tut_step2_second_tap)
            binding.tvTutStatusPill.setTextColor(palette.brassPin)
        }

        updateAnimatedGuide(next)

        if (next.isSolved()) {
            stepCompleted = true
            binding.tvTutStatusPill.setText(
                if (currentStepIndex < lessons.lastIndex) R.string.kake_tut_step_done
                else R.string.kake_tut_all_done
            )
            binding.tvTutStatusPill.setTextColor(palette.satisfiedRim)
            binding.btnTutAction.setText(
                if (currentStepIndex < lessons.lastIndex) R.string.kake_tut_next
                else R.string.kake_tut_start_playing
            )
            binding.btnTutAction.visibility = View.VISIBLE

            if (currentStepIndex == lessons.lastIndex) {
                progressRepo.setTutorialSeen(true)
                if (progressRepo.isSoundEnabled()) audioEngine.playVictoryStamp()
                binding.tutStampOverlay.playStamp {}
            }
        }
    }

    override fun onCrossingBlocked(edge: EdgeKey) {
        if (progressRepo.isSoundEnabled()) audioEngine.playErrorTap()
    }

    override fun onClusterHighlightChanged(islandId: Int?, clusterSize: Int) = Unit
    override fun onViewportTransformChanged(isZoomedOrPanned: Boolean) = Unit

    private fun buildLessons(): List<Lesson> {
        // Lesson 1: Single bridge between two 1s
        val p1 = Puzzle(
            id = "tut_1",
            seed = 1L,
            difficulty = Difficulty.ZEN,
            cols = 4,
            rows = 3,
            islands = listOf(Island(0, 0, 1, 1), Island(1, 3, 1, 1)),
            validEdges = listOf(EdgeKey(0, 1)),
            solution = mapOf(EdgeKey(0, 1) to 1)
        )

        // Lesson 2: Double bridge between two 2s
        val p2 = Puzzle(
            id = "tut_2",
            seed = 2L,
            difficulty = Difficulty.ZEN,
            cols = 4,
            rows = 3,
            islands = listOf(Island(0, 0, 1, 2), Island(1, 3, 1, 2)),
            validEdges = listOf(EdgeKey(0, 1)),
            solution = mapOf(EdgeKey(0, 1) to 2)
        )

        // Lesson 3: 3-island L-shape (2 == 3 — 1)
        val p3 = Puzzle(
            id = "tut_3",
            seed = 3L,
            difficulty = Difficulty.ZEN,
            cols = 4,
            rows = 4,
            islands = listOf(
                Island(0, 0, 1, 2),
                Island(1, 3, 1, 3),
                Island(2, 3, 3, 1)
            ),
            validEdges = listOf(EdgeKey(0, 1), EdgeKey(1, 2)),
            solution = mapOf(EdgeKey(0, 1) to 2, EdgeKey(1, 2) to 1)
        )

        // Lesson 4: 4-island connected network (unique solution: 1—2—3==2)
        val p4 = Puzzle(
            id = "tut_4",
            seed = 4L,
            difficulty = Difficulty.ZEN,
            cols = 4,
            rows = 4,
            islands = listOf(
                Island(0, 0, 0, 2),
                Island(1, 3, 0, 3),
                Island(2, 3, 3, 2),
                Island(3, 0, 3, 1)
            ),
            validEdges = listOf(
                EdgeKey(0, 1),
                EdgeKey(1, 2),
                EdgeKey(0, 3),
                EdgeKey(2, 3)
            ),
            solution = mapOf(
                EdgeKey(0, 1) to 1,
                EdgeKey(1, 2) to 2,
                EdgeKey(0, 3) to 1,
                EdgeKey(2, 3) to 0
            )
        )

        return listOf(
            Lesson(R.string.kake_tut_1_title, R.string.kake_tut_1_body, R.string.kake_tut_1_status, p1),
            Lesson(R.string.kake_tut_2_title, R.string.kake_tut_2_body, R.string.kake_tut_2_status, p2),
            Lesson(R.string.kake_tut_3_title, R.string.kake_tut_3_body, R.string.kake_tut_3_status, p3),
            Lesson(R.string.kake_tut_4_title, R.string.kake_tut_4_body, R.string.kake_tut_4_status, p4)
        )
    }

    companion object {
        private const val EXTRA_LAUNCH_ZEN_AFTER = "extra_launch_zen_after"
        private const val EXTRA_LAUNCH_CAMPAIGN_LEVEL_1 = "extra_launch_campaign_level_1"

        fun createIntent(context: Context, launchZenAfter: Boolean = false): Intent {
            return Intent(context, TutorialActivity::class.java).apply {
                putExtra(EXTRA_LAUNCH_ZEN_AFTER, launchZenAfter)
            }
        }

        fun createOnboardingIntent(context: Context): Intent {
            return Intent(context, TutorialActivity::class.java).apply {
                putExtra(EXTRA_LAUNCH_CAMPAIGN_LEVEL_1, true)
            }
        }
    }
}
