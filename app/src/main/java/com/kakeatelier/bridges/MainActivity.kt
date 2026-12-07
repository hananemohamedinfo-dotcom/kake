package com.kakeatelier.bridges

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityMainBinding
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.PaperTheme
import com.kakeatelier.bridges.engine.PuzzleGenerator
import com.kakeatelier.bridges.monetization.BillingManager
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager
import com.kakeatelier.bridges.ui.DailyArchiveSheet
import com.kakeatelier.bridges.ui.HowToPlaySheet
import com.kakeatelier.bridges.ui.SettingsSheet
import com.kakeatelier.bridges.ui.ThemePalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var progressRepo: ProgressRepository
    private lateinit var adsManager: ConsentAndAdsManager
    private lateinit var billingManager: BillingManager

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var previewJob: Job? = null
    private var currentPalette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var adsInitialized: Boolean = false
    private var bannerAttached: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adsManager = ConsentAndAdsManager(applicationContext, progressRepo)
        billingManager = BillingManager(
            context = applicationContext,
            progressRepo = progressRepo,
            onAdsRemovedChanged = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        syncBannerContainer()
                    }
                }
            }
        )
        billingManager.startConnection()

        setupInteractions()
        applyTheme(progressRepo.getSelectedTheme())

        adsManager.initializeWithConsent(this) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    adsInitialized = true
                    syncBannerContainer()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyTheme(progressRepo.getSelectedTheme())
        refreshDashboard()
        syncBannerContainer()
    }

    override fun onDestroy() {
        previewJob?.cancel()
        activityScope.cancel()
        adsManager.destroyBanner()
        billingManager.endConnection()
        super.onDestroy()
    }

    private fun setupInteractions() {
        binding.btnHowToPlay.setOnClickListener {
            progressRepo.setTutorialSeen(true)
            HowToPlaySheet.show(this, currentPalette)
        }

        binding.btnSettings.setOnClickListener {
            SettingsSheet.show(
                activity = this,
                progressRepo = progressRepo,
                adsManager = adsManager,
                billingManager = billingManager,
                onThemeChanged = { newTheme ->
                    applyTheme(newTheme)
                    refreshDashboard()
                },
                onAdsRemovedChanged = {
                    syncBannerContainer()
                }
            )
        }

        val launchToday = View.OnClickListener {
            val todayKey = DailySeed.todayDateKey()
            startActivity(GameActivity.createDailyIntent(this, todayKey))
        }
        binding.btnPlayDaily.setOnClickListener(launchToday)
        binding.dailyPreviewFrame.setOnClickListener(launchToday)

        binding.btnDailyArchive.setOnClickListener {
            DailyArchiveSheet.show(
                context = this,
                palette = currentPalette,
                progressRepo = progressRepo,
                onDateSelected = { dateKey ->
                    startActivity(GameActivity.createDailyIntent(this, dateKey))
                }
            )
        }

        binding.tierZen.setOnClickListener { openPractice(Difficulty.ZEN) }
        binding.tierCalm.setOnClickListener { openPractice(Difficulty.CALM) }
        binding.tierCraft.setOnClickListener { openPractice(Difficulty.CRAFT) }
        binding.tierDeep.setOnClickListener { openPractice(Difficulty.DEEP) }
        binding.tierMaster.setOnClickListener { openPractice(Difficulty.MASTER) }
    }

    private fun openPractice(difficulty: Difficulty) {
        val seed = progressRepo.nextPuzzleSeed(difficulty)
        startActivity(GameActivity.createPracticeIntent(this, difficulty, seed))
    }

    private fun applyTheme(theme: PaperTheme) {
        val palette = ThemePalette.forTheme(theme)
        currentPalette = palette
        palette.applySystemBars(this)

        binding.rootContainer.setBackgroundColor(palette.canvas)
        binding.brandTitle.setTextColor(palette.numeral)
        binding.btnHowToPlay.setColorFilter(palette.numeral)
        binding.btnSettings.setColorFilter(palette.numeral)
        binding.topDivider.setBackgroundColor(palette.gridLine)
        binding.bannerTopDivider.setBackgroundColor(palette.gridLine)
        binding.adBannerContainer.setBackgroundColor(palette.surfaceSubtle)

        // Hero drafting panel
        binding.dailyHeroPanel.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.tvDailyHeading.setTextColor(palette.numeral)
        binding.tvDailyDate.setTextColor(palette.mutedText)
        binding.tvDailyDifficultyBadge.setTextColor(palette.numeral)
        binding.tvDailyDifficultyBadge.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 4f,
            strokeWidthDp = 1f
        )

        binding.streakBadge.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 4f,
            strokeWidthDp = 1f
        )
        binding.ivStreakMark.setColorFilter(palette.brassPin)
        binding.tvStreakValue.setTextColor(palette.numeral)

        binding.dailyPreviewFrame.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 4f,
            strokeWidthDp = 1f
        )
        binding.dailyPreviewBoard.applyPalette(palette)

        binding.tvDailySolvedTag.setTextColor(palette.satisfiedRim)
        binding.tvDailySolvedTag.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.satisfiedFill,
            strokeColor = palette.satisfiedRim,
            cornerRadiusDp = 4f,
            strokeWidthDp = 1f
        )

        binding.btnPlayDaily.setTextColor(palette.onPrimaryButton)
        binding.btnPlayDaily.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 6f,
            strokeWidthDp = 0f
        )

        binding.btnDailyArchive.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )
        binding.ivArchiveIcon.setColorFilter(palette.numeral)
        binding.tvArchiveLabel.setTextColor(palette.numeral)

        // Practice architectural drafting bay
        binding.tvPracticeHeading.setTextColor(palette.numeral)
        binding.practiceRosterFrame.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 6f,
            strokeWidthDp = 1f
        )

        listOf(
            binding.dividerZenCalm,
            binding.dividerRow12,
            binding.dividerRow23,
            binding.dividerDeepMaster
        ).forEach { it.setBackgroundColor(palette.gridLine) }

        stylePracticeBay(
            binding.tierZen,
            binding.tvZenName,
            binding.tvZenDims,
            binding.tvZenSolved,
            binding.tvZenBest,
            palette,
            accentBg = palette.surfaceTile
        )
        stylePracticeBay(
            binding.tierCalm,
            binding.tvCalmName,
            binding.tvCalmDims,
            binding.tvCalmSolved,
            binding.tvCalmBest,
            palette,
            accentBg = palette.surfaceTile
        )
        stylePracticeBay(
            binding.tierCraft,
            binding.tvCraftName,
            binding.tvCraftDims,
            binding.tvCraftSolved,
            binding.tvCraftBest,
            palette,
            accentBg = palette.surfaceSubtle
        )
        stylePracticeBay(
            binding.tierDeep,
            binding.tvDeepName,
            binding.tvDeepDims,
            binding.tvDeepSolved,
            binding.tvDeepBest,
            palette,
            accentBg = palette.surfaceTile
        )
        stylePracticeBay(
            binding.tierMaster,
            binding.tvMasterName,
            binding.tvMasterDims,
            binding.tvMasterSolved,
            binding.tvMasterBest,
            palette,
            accentBg = palette.surfaceTile
        )
    }

    private fun stylePracticeBay(
        container: LinearLayout,
        title: TextView,
        dims: TextView,
        solved: TextView,
        best: TextView,
        palette: ThemePalette,
        accentBg: Int
    ) {
        container.background = palette.interactiveSurface(
            context = this,
            fillColor = accentBg,
            strokeColor = android.graphics.Color.TRANSPARENT,
            cornerRadiusDp = 0f,
            strokeWidthDp = 0f
        )
        title.setTextColor(palette.numeral)
        dims.setTextColor(palette.bridge)
        solved.setTextColor(palette.numeral)
        best.setTextColor(palette.mutedText)
    }

    private fun refreshDashboard() {
        val todayKey = DailySeed.todayDateKey()
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val dailyDifficulty = DailySeed.difficultyForDate(year, month, day)

        val dateFormatter = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
        binding.tvDailyDate.text = dateFormatter.format(cal.time)
        binding.tvDailyDifficultyBadge.text = getString(
            R.string.kake_game_practice_label,
            ThemePalette.difficultyLabel(this, dailyDifficulty),
            dailyDifficulty.cols,
            dailyDifficulty.rows
        )

        val streak = progressRepo.getCurrentDailyStreak(todayKey)
        binding.tvStreakValue.text = if (streak > 0) {
            getString(R.string.kake_home_streak_days, streak)
        } else {
            getString(R.string.kake_home_streak_zero)
        }

        val isDailyDone = progressRepo.isDailyCompleted(todayKey)
        binding.tvDailySolvedTag.visibility = if (isDailyDone) View.VISIBLE else View.GONE

        // Load today's real puzzle into live miniature drafting preview
        previewJob?.cancel()
        previewJob = activityScope.launch {
            val puzzle = withContext(Dispatchers.Default) {
                PuzzleGenerator.generateDailyForDateKey(todayKey)
            }
            val savedSnapshot = progressRepo.loadSavedBoard(puzzle.id)
            val previewBridges = when {
                savedSnapshot != null && savedSnapshot.bridges.isNotEmpty() -> savedSnapshot.bridges
                isDailyDone -> puzzle.solution.filterValues { it > 0 }
                else -> emptyMap()
            }
            binding.btnPlayDaily.setText(
                when {
                    isDailyDone -> R.string.kake_home_replay_today
                    savedSnapshot != null && savedSnapshot.bridges.isNotEmpty() ->
                        R.string.kake_home_continue_today
                    else -> R.string.kake_home_play_today
                }
            )
            binding.dailyPreviewBoard.setPreviewPuzzle(puzzle, previewBridges)
        }

        // Bind all 5 difficulty bays
        bindDifficultyStats(
            Difficulty.ZEN,
            binding.tvZenDims,
            binding.tvZenSolved,
            binding.tvZenBest
        )
        bindDifficultyStats(
            Difficulty.CALM,
            binding.tvCalmDims,
            binding.tvCalmSolved,
            binding.tvCalmBest
        )
        bindDifficultyStats(
            Difficulty.CRAFT,
            binding.tvCraftDims,
            binding.tvCraftSolved,
            binding.tvCraftBest
        )
        bindDifficultyStats(
            Difficulty.DEEP,
            binding.tvDeepDims,
            binding.tvDeepSolved,
            binding.tvDeepBest
        )
        bindDifficultyStats(
            Difficulty.MASTER,
            binding.tvMasterDims,
            binding.tvMasterSolved,
            binding.tvMasterBest
        )
    }

    private fun bindDifficultyStats(
        difficulty: Difficulty,
        tvDims: TextView,
        tvSolved: TextView,
        tvBest: TextView
    ) {
        val stats = progressRepo.getStats(difficulty)
        tvDims.text = getString(R.string.kake_grid_dimensions, difficulty.cols, difficulty.rows)
        tvSolved.text = getString(R.string.kake_home_solved_count, stats.solvedCount)
        tvBest.text = if (stats.bestSeconds != null) {
            getString(R.string.kake_home_best_time, ThemePalette.formatElapsed(stats.bestSeconds))
        } else {
            getString(R.string.kake_home_no_best_time)
        }
    }

    private fun syncBannerContainer() {
        if (progressRepo.isAdsRemoved()) {
            adsManager.destroyBanner()
            binding.adBannerContainer.removeAllViews()
            binding.adBannerContainer.visibility = View.GONE
            binding.bannerTopDivider.visibility = View.GONE
            bannerAttached = false
            return
        }
        binding.adBannerContainer.visibility = View.VISIBLE
        binding.bannerTopDivider.visibility = View.VISIBLE
        if (adsInitialized && !bannerAttached) {
            bannerAttached = true
            adsManager.attachAdaptiveBanner(this, binding.adBannerContainer)
        }
    }
}
