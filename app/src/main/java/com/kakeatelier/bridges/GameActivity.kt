package com.kakeatelier.bridges

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kakeatelier.bridges.analytics.AnalyticsTracker
import com.kakeatelier.bridges.audio.TactileAudioEngine
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityGameBinding
import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.DeductionRule
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.HintStep
import com.kakeatelier.bridges.engine.InfiniteCampaign
import com.kakeatelier.bridges.engine.LogicalSolver
import com.kakeatelier.bridges.engine.Puzzle
import com.kakeatelier.bridges.engine.PuzzleGenerator
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager
import com.kakeatelier.bridges.ui.DailyArchiveSheet
import com.kakeatelier.bridges.ui.HashiBoardView
import com.kakeatelier.bridges.ui.ThemePalette
import com.kakeatelier.bridges.ui.VictorySummarySheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameActivity : AppCompatActivity(), HashiBoardView.BoardInteractionListener {

    private lateinit var binding: ActivityGameBinding
    private lateinit var progressRepo: ProgressRepository
    private lateinit var audioEngine: TactileAudioEngine
    private lateinit var adsManager: ConsentAndAdsManager

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null

    private var currentPalette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var boardState: BoardState? = null
    private var activeHint: HintStep? = null
    private var isSolvedSession: Boolean = false
    private var mistakesAndErases: Int = 0

    // Active puzzle parameters (preserved across configuration changes)
    private var currentCampaignLevel: Int = 0
    private var currentDailyDateKey: String? = null
    private var currentDifficulty: Difficulty = Difficulty.CRAFT
    private var currentSeed: Long = 0L

    private val timerHandler = Handler(Looper.getMainLooper())
    private var isTimerRunning: Boolean = false
    private val timerTick = object : Runnable {
        override fun run() {
            val state = boardState
            if (isTimerRunning && state != null && !isSolvedSession) {
                val updated = state.copy(elapsedSeconds = state.elapsedSeconds + 1)
                boardState = updated
                updateTimerDisplay(updated)
                timerHandler.postDelayed(this, 1000L)
            }
        }
    }

    private fun updateTimerDisplay(state: BoardState) {
        val elapsedStr = ThemePalette.formatElapsed(state.elapsedSeconds)
        if (currentCampaignLevel > 0) {
            val liveStars = InfiniteCampaign.starsForCompletion(
                difficulty = state.puzzle.difficulty,
                elapsedSeconds = state.elapsedSeconds,
                hintsUsed = state.hintsUsed
            )
            val starStr = "★".repeat(liveStars) + "☆".repeat(3 - liveStars)
            binding.tvTimer.text = "\u2066$starStr $elapsedStr\u2069"
            binding.tvTimer.setTextColor(
                if (liveStars == 3) currentPalette.brassPin else currentPalette.mutedText
            )
        } else {
            binding.tvTimer.text = elapsedStr
            binding.tvTimer.setTextColor(currentPalette.mutedText)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        audioEngine = TactileAudioEngine()
        adsManager = ConsentAndAdsManager(applicationContext, progressRepo)
        adsManager.initializeWithConsent(this) { /* preload rewarded & interstitial safely */ }

        binding.hashiBoardView.listener = this

        restoreLaunchParams(savedInstanceState)
        setupControls()
        applyActivePalette()
        loadPuzzle()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.hintCard.isVisible) {
                    dismissHintCard()
                } else {
                    persistCurrentBoard()
                    finish()
                }
            }
        })

        if (!progressRepo.isTutorialSeen()) {
            progressRepo.setTutorialSeen(true)
            binding.root.post {
                if (!isFinishing && !isDestroyed) {
                    startActivity(TutorialActivity.createIntent(this, launchZenAfter = false))
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyActivePalette()
        updateSoundIcon()
        updateHintButtonLabel()
        startTimerIfEligible()
    }

    override fun onPause() {
        stopTimer()
        persistCurrentBoard()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(EXTRA_CAMPAIGN_LEVEL, currentCampaignLevel)
        outState.putString(EXTRA_DAILY_DATE_KEY, currentDailyDateKey)
        outState.putString(EXTRA_DIFFICULTY_ID, currentDifficulty.id)
        outState.putLong(EXTRA_SEED, currentSeed)
    }

    override fun onDestroy() {
        stopTimer()
        loadJob?.cancel()
        activityScope.cancel()
        audioEngine.release()
        super.onDestroy()
    }

    private fun restoreLaunchParams(savedInstanceState: Bundle?) {
        val campaignLevel = savedInstanceState?.getInt(EXTRA_CAMPAIGN_LEVEL, 0)
            ?: intent.getIntExtra(EXTRA_CAMPAIGN_LEVEL, 0)
        if (campaignLevel > 0) {
            currentCampaignLevel = campaignLevel
            currentDailyDateKey = null
            val cfg = InfiniteCampaign.levelConfig(campaignLevel)
            currentDifficulty = cfg.difficulty
            currentSeed = cfg.seed
            return
        }

        val dailyKey = savedInstanceState?.getString(EXTRA_DAILY_DATE_KEY)
            ?: intent.getStringExtra(EXTRA_DAILY_DATE_KEY)
        if (!dailyKey.isNullOrBlank()) {
            currentCampaignLevel = 0
            currentDailyDateKey = dailyKey
            currentSeed = DailySeed.seedForDateKey(dailyKey)
            return
        }

        currentCampaignLevel = 0
        val diffId = savedInstanceState?.getString(EXTRA_DIFFICULTY_ID)
            ?: intent.getStringExtra(EXTRA_DIFFICULTY_ID)
        currentDifficulty = Difficulty.entries.firstOrNull { it.id == diffId } ?: Difficulty.CRAFT

        val savedSeed = savedInstanceState?.getLong(EXTRA_SEED, 0L) ?: 0L
        val intentSeed = intent.getLongExtra(EXTRA_SEED, 0L)
        currentSeed = when {
            savedSeed != 0L -> savedSeed
            intentSeed != 0L -> intentSeed
            else -> progressRepo.nextPuzzleSeed(currentDifficulty)
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener {
            persistCurrentBoard()
            finish()
        }

        binding.btnSoundToggle.setOnClickListener {
            val next = !progressRepo.isSoundEnabled()
            progressRepo.setSoundEnabled(next)
            updateSoundIcon()
            if (next) audioEngine.playBridgeSingle()
        }

        binding.btnUndo.setOnClickListener {
            val state = boardState ?: return@setOnClickListener
            if (isSolvedSession || state.moveHistory.isEmpty()) return@setOnClickListener
            mistakesAndErases++
            val prev = state.undo()
            boardState = prev
            dismissHintCard()
            binding.hashiBoardView.setBoardState(prev)
            playAudio { audioEngine.playBridgeErase() }
            performSubtleHaptic(HapticKind.LIGHT)
            updateToolbarStates()
            progressRepo.saveBoard(prev)
        }

        binding.btnFit.setOnClickListener {
            binding.hashiBoardView.resetViewport(animate = true)
            performSubtleHaptic(HapticKind.LIGHT)
        }

        binding.btnReset.setOnClickListener {
            val state = boardState ?: return@setOnClickListener
            if (isSolvedSession || state.bridges.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.kake_reset_dialog_title)
                .setMessage(R.string.kake_reset_dialog_body)
                .setPositiveButton(R.string.kake_reset_confirm) { _, _ ->
                    mistakesAndErases += 3
                    val cleared = state.reset()
                    boardState = cleared
                    dismissHintCard()
                    binding.hashiBoardView.setBoardState(cleared)
                    playAudio { audioEngine.playBridgeErase() }
                    performSubtleHaptic(HapticKind.LIGHT)
                    updateToolbarStates()
                    progressRepo.saveBoard(cleared)
                }
                .setNegativeButton(R.string.kake_cancel, null)
                .show()
        }

        binding.btnHint.setOnClickListener {
            onHintButtonClicked()
        }

        binding.btnHintClose.setOnClickListener { dismissHintCard() }
        binding.btnHintDismiss.setOnClickListener { dismissHintCard() }
        binding.btnHintApply.setOnClickListener { applyActiveHint() }
    }

    private fun loadPuzzle() {
        stopTimer()
        isSolvedSession = false
        dismissHintCard()
        binding.victoryStampOverlay.hideStamp()

        val campaignLevel = currentCampaignLevel
        val dailyKey = currentDailyDateKey
        val difficulty = currentDifficulty
        val seed = currentSeed

        val campaignCfg = if (campaignLevel > 0) InfiniteCampaign.levelConfig(campaignLevel) else null
        applyActivePalette()
        binding.hashiBoardView.setChapterSeason(campaignCfg?.season)
        binding.boardLoadingIndicator.visibility = View.VISIBLE

        loadJob?.cancel()
        loadJob = activityScope.launch {
            val puzzle = withContext(Dispatchers.Default) {
                when {
                    campaignCfg != null -> InfiniteCampaign.generateLevelPuzzle(campaignCfg.levelNumber)
                    dailyKey != null -> PuzzleGenerator.generateDailyForDateKey(dailyKey)
                    else -> PuzzleGenerator.generate(difficulty, seed)
                }
            }

            binding.boardLoadingIndicator.visibility = View.GONE
            currentDifficulty = puzzle.difficulty
            currentSeed = puzzle.seed

            if (campaignCfg != null) {
                AnalyticsTracker.logLevelStart(
                    levelNumber = campaignCfg.levelNumber,
                    chapterNumber = campaignCfg.chapterNumber,
                    seasonId = campaignCfg.season.id
                )
            }

            val saved = progressRepo.loadSavedBoard(puzzle.id)
            val initialState = if (saved != null) {
                BoardState(
                    puzzle = puzzle,
                    bridges = saved.bridges,
                    moveHistory = emptyList(),
                    elapsedSeconds = saved.elapsedSeconds,
                    hintsUsed = saved.hintsUsed
                )
            } else {
                BoardState(puzzle = puzzle)
            }

            boardState = initialState
            binding.tvPuzzleTitle.text = buildPuzzleLabel(puzzle)
            updateTimerDisplay(initialState)
            binding.hashiBoardView.setBoardState(initialState, resetView = true)
            updateToolbarStates()
            updateHintButtonLabel()
            startTimerIfEligible()
        }
    }

    private fun buildPuzzleLabel(puzzle: Puzzle): String {
        if (currentCampaignLevel > 0) {
            val cfg = InfiniteCampaign.levelConfig(currentCampaignLevel)
            return getString(
                R.string.kake_game_campaign_label,
                cfg.levelNumber,
                ThemePalette.seasonTitle(this, cfg.season)
            )
        }
        val dailyKey = puzzle.dailyDateKey
        return if (!dailyKey.isNullOrBlank()) {
            getString(R.string.kake_game_daily_label, dailyKey)
        } else {
            getString(
                R.string.kake_game_practice_label,
                ThemePalette.difficultyLabel(this, puzzle.difficulty),
                puzzle.cols,
                puzzle.rows
            )
        }
    }

    private fun applyActivePalette() {
        val season: ChapterSeason? = if (currentCampaignLevel > 0) {
            InfiniteCampaign.levelConfig(currentCampaignLevel).season
        } else {
            null
        }
        val palette = if (season != null && progressRepo.isAutoChapterThemeEnabled()) {
            ThemePalette.forSeason(season)
        } else {
            ThemePalette.forTheme(progressRepo.getSelectedTheme())
        }
        applyThemePalette(palette)
        binding.hashiBoardView.setChapterSeason(season)
    }

    private fun applyThemePalette(palette: ThemePalette) {
        currentPalette = palette
        palette.applySystemBars(this)

        binding.gameRootContainer.setBackgroundColor(palette.canvas)
        binding.gameTopDivider.setBackgroundColor(palette.gridLine)
        binding.gameBottomDivider.setBackgroundColor(palette.gridLine)
        binding.instrumentDock.setBackgroundColor(palette.surfaceTile)

        binding.btnBack.setColorFilter(palette.numeral)
        binding.tvPuzzleTitle.setTextColor(palette.numeral)
        binding.tvTimer.setTextColor(palette.mutedText)
        binding.btnSoundToggle.setColorFilter(palette.numeral)

        binding.hashiBoardView.applyPalette(palette)
        binding.victoryStampOverlay.applyPalette(palette)

        // Explain-Why hint card
        binding.hintCard.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.brassPin,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1.25f
        )
        binding.tvHintTitle.setTextColor(palette.brassPin)
        binding.btnHintClose.setColorFilter(palette.mutedText)
        binding.tvHintBody.setTextColor(palette.numeral)

        binding.btnHintDismiss.setTextColor(palette.mutedText)
        binding.btnHintDismiss.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.btnHintApply.setTextColor(palette.onPrimaryButton)
        binding.btnHintApply.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 6f,
            strokeWidthDp = 0f
        )

        // Bottom sculpted tactile dock items
        val dockBtnBg = {
            palette.interactiveSurface(
                context = this,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
        }
        binding.btnUndo.background = dockBtnBg()
        binding.btnFit.background = dockBtnBg()
        binding.btnReset.background = dockBtnBg()
        binding.btnHint.background = palette.interactiveSurface(
            context = this,
            fillColor = ThemePalette.withAlpha(palette.brassPin, if (palette.isDark) 36 else 26),
            strokeColor = palette.brassPin,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1.25f
        )

        binding.islandProgressBar.progressTintList = ColorStateList.valueOf(palette.satisfiedRim)
        binding.islandProgressBar.progressBackgroundTintList = ColorStateList.valueOf(palette.gridLine)
        binding.boardLoadingIndicator.indeterminateTintList = ColorStateList.valueOf(palette.brassPin)
        binding.tvIslandProgress.setTextColor(palette.mutedText)

        binding.ivUndo.setColorFilter(palette.numeral)
        binding.tvUndo.setTextColor(palette.numeral)
        binding.ivFit.setColorFilter(palette.numeral)
        binding.tvFit.setTextColor(palette.numeral)
        binding.ivReset.setColorFilter(palette.numeral)
        binding.tvReset.setTextColor(palette.numeral)
        binding.ivHint.setColorFilter(palette.brassPin)
        binding.ivHintAdCue.setColorFilter(palette.brassPin)
        binding.tvHintLabel.setTextColor(palette.numeral)

        updateSoundIcon()
        updateToolbarStates()
    }

    private fun updateSoundIcon() {
        val enabled = progressRepo.isSoundEnabled()
        binding.btnSoundToggle.setImageResource(
            if (enabled) R.drawable.ic_kake_sound_on else R.drawable.ic_kake_sound_off
        )
        binding.btnSoundToggle.contentDescription = getString(
            if (enabled) R.string.kake_cd_sound_on else R.string.kake_cd_sound_off
        )
        binding.btnSoundToggle.setColorFilter(
            if (enabled) currentPalette.numeral else currentPalette.mutedText
        )
    }

    private fun updateToolbarStates() {
        val state = boardState
        val canUndo = state != null && !isSolvedSession && state.moveHistory.isNotEmpty()
        val canReset = state != null && !isSolvedSession && state.bridges.isNotEmpty()
        val canFit = binding.hashiBoardView.isViewportTransformed()

        binding.btnUndo.isEnabled = canUndo
        binding.btnUndo.alpha = if (canUndo) 1f else 0.36f

        binding.btnReset.isEnabled = canReset
        binding.btnReset.alpha = if (canReset) 1f else 0.36f

        binding.btnFit.alpha = if (canFit) 1f else 0.62f

        binding.btnHint.isEnabled = state != null && !isSolvedSession
        binding.btnHint.alpha = if (state != null && !isSolvedSession) 1f else 0.36f

        if (state != null) {
            val total = state.puzzle.islands.size.coerceAtLeast(1)
            val satisfied = state.puzzle.islands.count { state.isIslandSatisfied(it.id) }
            binding.islandProgressBar.max = total
            binding.islandProgressBar.progress = satisfied
            binding.tvIslandProgress.text = getString(R.string.kake_game_island_progress, satisfied, total)
        }
    }

    private fun updateHintButtonLabel() {
        val todayKey = DailySeed.todayDateKey()
        val freeCount = progressRepo.getFreeDailyHintsRemaining(todayKey)
        val adsDisabled = !adsManager.areAdsGloballyEnabled()

        when {
            freeCount > 0 -> {
                binding.tvHintLabel.text = getString(R.string.kake_action_hint_free, freeCount)
                binding.ivHintAdCue.visibility = View.GONE
            }
            adsDisabled -> {
                binding.tvHintLabel.text = getString(R.string.kake_action_hint_ad)
                binding.ivHintAdCue.visibility = View.GONE
            }
            else -> {
                binding.tvHintLabel.text = getString(R.string.kake_action_hint_ad)
                binding.ivHintAdCue.visibility = View.VISIBLE
            }
        }
    }

    // --- HashiBoardView.BoardInteractionListener ---

    override fun onEdgeToggleRequested(edge: EdgeKey) {
        val current = boardState ?: return
        if (isSolvedSession) return

        val next = current.toggleBridge(edge)
        if (next == null) {
            mistakesAndErases++
            onCrossingBlocked(edge)
            return
        }

        val wasASat = current.isIslandSatisfied(edge.a)
        val wasBSat = current.isIslandSatisfied(edge.b)
        val nowASat = next.isIslandSatisfied(edge.a)
        val nowBSat = next.isIslandSatisfied(edge.b)
        val nowOver = next.isIslandOverConnected(edge.a) || next.isIslandOverConnected(edge.b)
        val newCount = next.countOn(edge)

        when {
            nowOver -> {
                mistakesAndErases++
                playAudio { audioEngine.playErrorTap() }
                performSubtleHaptic(HapticKind.ERROR)
            }
            (!wasASat && nowASat) || (!wasBSat && nowBSat) -> {
                playAudio { audioEngine.playIslandSatisfied() }
                performSubtleHaptic(HapticKind.CONFIRM)
            }
            newCount == 1 -> {
                playAudio { audioEngine.playBridgeSingle() }
                performSubtleHaptic(HapticKind.LIGHT)
            }
            newCount == 2 -> {
                playAudio { audioEngine.playBridgeDouble() }
                performSubtleHaptic(HapticKind.LIGHT)
            }
            else -> {
                mistakesAndErases++
                playAudio { audioEngine.playBridgeErase() }
                performSubtleHaptic(HapticKind.LIGHT)
            }
        }

        boardState = next
        if (activeHint != null) {
            dismissHintCard()
        }
        binding.hashiBoardView.setBoardState(next)
        updateToolbarStates()

        if (next.isSolved()) {
            handlePuzzleSolved(next)
        } else {
            progressRepo.saveBoard(next)
        }
    }

    override fun onCrossingBlocked(edge: EdgeKey) {
        playAudio { audioEngine.playErrorTap() }
        performSubtleHaptic(HapticKind.ERROR)
        Toast.makeText(this, R.string.kake_crossing_blocked, Toast.LENGTH_SHORT).show()
    }

    override fun onClusterHighlightChanged(islandId: Int?, clusterSize: Int) {
        if (islandId != null) {
            performSubtleHaptic(HapticKind.LONG_PRESS)
        }
    }

    override fun onViewportTransformChanged(isZoomedOrPanned: Boolean) {
        updateToolbarStates()
    }

    // --- Explain-Why Hint Logic ---

    private fun onHintButtonClicked() {
        val state = boardState ?: return
        if (isSolvedSession) return

        val todayKey = DailySeed.todayDateKey()
        val freeRemaining = progressRepo.getFreeDailyHintsRemaining(todayKey)

        when {
            freeRemaining > 0 -> {
                if (progressRepo.consumeFreeDailyHint(todayKey)) {
                    updateHintButtonLabel()
                    revealNextLogicHint(state)
                }
            }
            !adsManager.areAdsGloballyEnabled() -> {
                revealNextLogicHint(state)
            }
            else -> {
                adsManager.showRewardedAd(
                    activity = this,
                    onRewardEarned = {
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                val latest = boardState ?: state
                                revealNextLogicHint(latest)
                            }
                        }
                    },
                    onUnavailable = {
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                Toast.makeText(
                                    this,
                                    R.string.kake_hint_ad_unavailable,
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                )
            }
        }
    }

    private fun revealNextLogicHint(state: BoardState) {
        val hint = LogicalSolver.findNextHumanHint(state)
        if (hint == null) {
            Toast.makeText(this, R.string.kake_hint_no_steps, Toast.LENGTH_SHORT).show()
            return
        }

        val updated = state.copy(hintsUsed = state.hintsUsed + 1)
        boardState = updated
        progressRepo.saveBoard(updated)
        AnalyticsTracker.logHintUsed(hint.rule.name)

        activeHint = hint
        binding.hashiBoardView.setActiveHint(hint)
        playAudio { audioEngine.playHintChime() }
        performSubtleHaptic(HapticKind.LIGHT)

        binding.tvHintBody.text = formatHintExplanation(hint)
        binding.btnHintApply.visibility = if (hint.targetEdge != null) View.VISIBLE else View.GONE

        if (binding.hintCard.visibility != View.VISIBLE) {
            binding.hintCard.alpha = 0f
            binding.hintCard.translationY = -16f * resources.displayMetrics.density
            binding.hintCard.visibility = View.VISIBLE
            binding.hintCard.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start()
        }
    }

    private fun formatHintExplanation(hint: HintStep): String = when (hint.rule) {
        DeductionRule.MISTAKE_OVER_LIMIT ->
            getString(R.string.kake_rule_mistake_over_limit, hint.islandDegree)
        DeductionRule.MISTAKE_WRONG_BRIDGE ->
            getString(R.string.kake_rule_mistake_wrong_bridge, hint.recommendedCount)
        DeductionRule.MISTAKE_ISOLATED_CLUSTER ->
            getString(R.string.kake_rule_mistake_isolated_cluster)
        DeductionRule.SINGLE_NEIGHBOR_FORCED ->
            getString(R.string.kake_rule_single_neighbor_forced, hint.islandDegree)
        DeductionRule.EXACT_SATURATION ->
            getString(
                R.string.kake_rule_exact_saturation,
                hint.islandDegree,
                hint.openNeighbors,
                hint.recommendedCount
            )
        DeductionRule.MANDATORY_BRIDGE ->
            getString(R.string.kake_rule_mandatory_bridge, hint.islandDegree, hint.recommendedCount)
        DeductionRule.ISOLATION_AVOIDANCE ->
            getString(R.string.kake_rule_isolation_avoidance, hint.islandDegree)
        DeductionRule.CONNECTIVITY_EXIT ->
            getString(R.string.kake_rule_connectivity_exit)
        DeductionRule.DIRECT_NEXT_STEP ->
            getString(R.string.kake_rule_direct_next_step, hint.islandDegree, hint.recommendedCount)
    }

    private fun applyActiveHint() {
        val hint = activeHint ?: return
        val current = boardState ?: return
        val edge = hint.targetEdge
        dismissHintCard()
        if (edge == null || isSolvedSession) return

        val next = current.setBridge(edge, hint.recommendedCount)
        if (next == null) {
            onCrossingBlocked(edge)
            return
        }

        boardState = next
        binding.hashiBoardView.setBoardState(next)
        playAudio {
            when (hint.recommendedCount) {
                0 -> audioEngine.playBridgeErase()
                1 -> audioEngine.playBridgeSingle()
                else -> audioEngine.playBridgeDouble()
            }
        }
        performSubtleHaptic(HapticKind.CONFIRM)
        updateToolbarStates()

        if (next.isSolved()) {
            handlePuzzleSolved(next)
        } else {
            progressRepo.saveBoard(next)
        }
    }

    private fun dismissHintCard() {
        activeHint = null
        binding.hashiBoardView.setActiveHint(null)
        if (binding.hintCard.isVisible) {
            binding.hintCard.animate()
                .alpha(0f)
                .translationY(-12f * resources.displayMetrics.density)
                .setDuration(150L)
                .withEndAction { binding.hintCard.visibility = View.GONE }
                .start()
        }
    }

    // --- Victory Flow (Hanko Stamp -> Summary Sheet -> Post-action capped Interstitial) ---

    private fun handlePuzzleSolved(solvedState: BoardState) {
        if (isSolvedSession) return
        isSolvedSession = true
        stopTimer()
        dismissHintCard()
        updateToolbarStates()

        val puzzle = solvedState.puzzle
        val isCampaign = currentCampaignLevel > 0
        val isDaily = !isCampaign && !puzzle.dailyDateKey.isNullOrBlank()
        val timeTargets = InfiniteCampaign.starTimeTargets(puzzle.difficulty)
        val threeStarStr = ThemePalette.formatElapsed(timeTargets.threeStarMaxSec)
        val twoStarStr = ThemePalette.formatElapsed(timeTargets.twoStarMaxSec)
        val elapsedStr = ThemePalette.formatElapsed(solvedState.elapsedSeconds)

        var stars = InfiniteCampaign.starsForCompletion(
            difficulty = puzzle.difficulty,
            elapsedSeconds = solvedState.elapsedSeconds,
            hintsUsed = solvedState.hintsUsed,
            mistakesAndErases = mistakesAndErases
        )
        var newChapterUnlocked = false
        var blockedByChapterPoints = false
        var unlockedChapterNumber = 1
        var pointsBadgeText = getString(
            R.string.kake_points_earned_plus,
            InfiniteCampaign.pointsForStars(stars)
        )
        var chapterGateMessage = ""

        if (isCampaign) {
            val cfg = InfiniteCampaign.levelConfig(currentCampaignLevel)
            val outcome = progressRepo.recordLevelSolved(
                levelNumber = cfg.levelNumber,
                elapsedSeconds = solvedState.elapsedSeconds,
                hintsUsed = solvedState.hintsUsed,
                mistakesAndErases = mistakesAndErases
            )
            stars = outcome.earnedStars
            newChapterUnlocked = outcome.unlockedNewChapter
            blockedByChapterPoints = outcome.blockedByChapterPoints
            unlockedChapterNumber = outcome.nextChapterNumber

            pointsBadgeText = when {
                outcome.pointsGained > 0 ->
                    getString(R.string.kake_points_earned_plus, outcome.pointsGained)
                outcome.earnedStars == 3 ->
                    getString(R.string.kake_points_mastered_run, outcome.runPoints)
                else ->
                    getString(R.string.kake_points_run_replay_nudge, outcome.runPoints)
            }

            if (blockedByChapterPoints) {
                val missing = (outcome.chapterPointsRequired - outcome.chapterPoints).coerceAtLeast(0)
                chapterGateMessage = getString(
                    R.string.kake_chapter_gate_blocked_msg,
                    outcome.chapterNumber,
                    outcome.nextChapterNumber,
                    outcome.chapterPoints,
                    outcome.chapterPointsRequired,
                    missing
                )
            }

            progressRepo.clearSavedBoard(puzzle.id)
            AnalyticsTracker.logLevelComplete(
                levelNumber = cfg.levelNumber,
                chapterNumber = cfg.chapterNumber,
                elapsedSeconds = solvedState.elapsedSeconds,
                hintsUsed = solvedState.hintsUsed,
                stars = stars
            )
            if (newChapterUnlocked) {
                val nextSeason = InfiniteCampaign.seasonForChapter(unlockedChapterNumber)
                AnalyticsTracker.logChapterUnlocked(unlockedChapterNumber, nextSeason.id)
                Toast.makeText(
                    this,
                    getString(
                        R.string.kake_chapter_unlocked_toast,
                        unlockedChapterNumber,
                        ThemePalette.seasonTitle(this, nextSeason)
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            progressRepo.recordSolved(puzzle, solvedState.elapsedSeconds)
            progressRepo.clearSavedBoard(puzzle.id)
            val dailyKey = puzzle.dailyDateKey
            if (!dailyKey.isNullOrBlank()) {
                AnalyticsTracker.logDailyComplete(dailyKey, solvedState.elapsedSeconds)
            }
        }

        playAudio { audioEngine.playVictoryStamp() }
        performSubtleHaptic(HapticKind.CONFIRM)

        val celebrationHeadline = when {
            isCampaign && newChapterUnlocked ->
                getString(R.string.kake_chapter_unlocked_headline, unlockedChapterNumber)
            isCampaign ->
                getString(R.string.kake_level_complete_headline, currentCampaignLevel)
            else ->
                getString(R.string.kake_stamp_solved)
        }

        val timeNoteText = getString(
            R.string.kake_celebration_time_note,
            elapsedStr,
            threeStarStr
        )
        val speedGoalText = getString(
            R.string.kake_victory_speed_targets,
            threeStarStr,
            twoStarStr
        )

        val bestSec = if (isCampaign) {
            progressRepo.getLevelBestSeconds(currentCampaignLevel)
        } else {
            progressRepo.getStats(puzzle.difficulty).bestSeconds
        }

        val primaryCta = when {
            isCampaign && blockedByChapterPoints ->
                getString(R.string.kake_victory_open_chapter_map, InfiniteCampaign.chapterForLevel(currentCampaignLevel))
            isCampaign ->
                getString(R.string.kake_victory_next_level, currentCampaignLevel + 1)
            else -> null
        }

        val summaryData = VictorySummarySheet.SummaryData(
            puzzleLabel = buildPuzzleLabel(puzzle),
            elapsedSeconds = solvedState.elapsedSeconds,
            hintsUsed = solvedState.hintsUsed,
            isDaily = isDaily,
            streakDays = progressRepo.getCurrentDailyStreak(DailySeed.todayDateKey()),
            bestSeconds = bestSec,
            stars = stars,
            pointsPillText = pointsBadgeText,
            speedGoalText = speedGoalText,
            chapterGateMessage = chapterGateMessage,
            showReplayButton = isCampaign && stars < 3,
            primaryCtaOverride = primaryCta
        )

        binding.hashiBoardView.playCompletionWave {
            if (isFinishing || isDestroyed) return@playCompletionWave
            binding.victoryStampOverlay.playCelebration(
                headline = celebrationHeadline,
                stars = stars,
                pointsBadgeText = pointsBadgeText,
                timeNoteText = timeNoteText
            ) {
                if (isFinishing || isDestroyed) return@playCelebration
                binding.victoryStampOverlay.fadeOutAndHide()
                val dialog = VictorySummarySheet.show(
                    context = this,
                    palette = currentPalette,
                    data = summaryData,
                    onNextOrDone = {
                        binding.victoryStampOverlay.hideStamp()
                        if (isCampaign && blockedByChapterPoints) {
                            val ch = InfiniteCampaign.chapterForLevel(currentCampaignLevel)
                            startActivity(LevelsActivity.createIntent(this, ch))
                            finish()
                            return@show
                        }
                        // Policy-safe: ONLY show capped interstitial AFTER player exits celebration
                        adsManager.maybeShowPostVictoryInterstitial(this) {
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                when {
                                    isCampaign -> {
                                        currentCampaignLevel += 1
                                        val nextCfg = InfiniteCampaign.levelConfig(currentCampaignLevel)
                                        currentDifficulty = nextCfg.difficulty
                                        currentSeed = nextCfg.seed
                                        loadPuzzle()
                                    }
                                    isDaily -> {
                                        finish()
                                    }
                                    else -> {
                                        currentDailyDateKey = null
                                        currentSeed = progressRepo.nextPuzzleSeed(currentDifficulty)
                                        loadPuzzle()
                                    }
                                }
                            }
                        }
                    },
                    onReplay = {
                        binding.victoryStampOverlay.hideStamp()
                        progressRepo.clearSavedBoard(puzzle.id)
                        loadPuzzle()
                    },
                    onOpenArchive = {
                        binding.victoryStampOverlay.hideStamp()
                        DailyArchiveSheet.show(
                            context = this,
                            palette = currentPalette,
                            progressRepo = progressRepo,
                            onDateSelected = { pickedDate ->
                                currentCampaignLevel = 0
                                currentDailyDateKey = pickedDate
                                currentSeed = DailySeed.seedForDateKey(pickedDate)
                                loadPuzzle()
                            }
                        )
                    }
                )
                dialog.setOnDismissListener {
                    binding.victoryStampOverlay.hideStamp()
                }
            }
        }
    }

    // --- Helpers ---

    private fun persistCurrentBoard() {
        val state = boardState ?: return
        if (!isSolvedSession && !state.isSolved()) {
            progressRepo.saveBoard(state)
        }
    }

    private fun startTimerIfEligible() {
        if (boardState != null && !isSolvedSession && !isTimerRunning) {
            isTimerRunning = true
            timerHandler.removeCallbacks(timerTick)
            timerHandler.postDelayed(timerTick, 1000L)
        }
    }

    private fun stopTimer() {
        isTimerRunning = false
        timerHandler.removeCallbacks(timerTick)
    }

    private inline fun playAudio(action: () -> Unit) {
        if (progressRepo.isSoundEnabled()) {
            action()
        }
    }

    private enum class HapticKind { LIGHT, CONFIRM, ERROR, LONG_PRESS }

    private fun performSubtleHaptic(kind: HapticKind) {
        if (!progressRepo.isHapticsEnabled()) return
        val constant = when (kind) {
            HapticKind.LIGHT -> HapticFeedbackConstants.CLOCK_TICK
            HapticKind.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
            HapticKind.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            HapticKind.ERROR -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
        binding.hashiBoardView.performHapticFeedback(constant)
    }

    companion object {
        private const val EXTRA_CAMPAIGN_LEVEL = "extra_campaign_level"
        private const val EXTRA_DAILY_DATE_KEY = "extra_daily_date_key"
        private const val EXTRA_DIFFICULTY_ID = "extra_difficulty_id"
        private const val EXTRA_SEED = "extra_seed"

        fun createCampaignIntent(context: Context, levelNumber: Int): Intent {
            return Intent(context, GameActivity::class.java).apply {
                putExtra(EXTRA_CAMPAIGN_LEVEL, levelNumber.coerceAtLeast(1))
            }
        }

        fun createDailyIntent(context: Context, dateKey: String): Intent {
            return Intent(context, GameActivity::class.java).apply {
                putExtra(EXTRA_DAILY_DATE_KEY, dateKey)
            }
        }

        fun createPracticeIntent(
            context: Context,
            difficulty: Difficulty,
            seed: Long? = null
        ): Intent {
            return Intent(context, GameActivity::class.java).apply {
                putExtra(EXTRA_DIFFICULTY_ID, difficulty.id)
                if (seed != null) putExtra(EXTRA_SEED, seed)
            }
        }
    }
}
