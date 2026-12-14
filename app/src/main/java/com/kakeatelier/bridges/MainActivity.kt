package com.kakeatelier.bridges

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.kakeatelier.bridges.analytics.AnalyticsTracker
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityMainBinding
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.InfiniteCampaign
import com.kakeatelier.bridges.monetization.BillingManager
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager
import com.kakeatelier.bridges.ui.DailyArchiveSheet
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
    private var lastBackPressedMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        // First-launch Privacy Policy gate
        if (!progressRepo.isPrivacyAccepted()) {
            startActivity(OnboardingPrivacyActivity.createIntent(this))
            finish()
            return
        }

        AnalyticsTracker.init(applicationContext)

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

        setupBackGuard()
        setupInteractions()
        applyActiveTheme()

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
        if (!::binding.isInitialized) return
        applyActiveTheme()
        refreshDashboard()
        syncBannerContainer()
    }

    override fun onDestroy() {
        previewJob?.cancel()
        activityScope.cancel()
        if (::adsManager.isInitialized) adsManager.destroyBanner()
        if (::billingManager.isInitialized) billingManager.endConnection()
        super.onDestroy()
    }

    private fun setupBackGuard() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val now = System.currentTimeMillis()
                if (now - lastBackPressedMs < 2000L) {
                    isEnabled = false
                    finish()
                } else {
                    lastBackPressedMs = now
                    Toast.makeText(
                        this@MainActivity,
                        R.string.kake_press_back_again_exit,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    private fun setupInteractions() {
        binding.btnHowToPlay.setOnClickListener {
            startActivity(TutorialActivity.createIntent(this, launchZenAfter = false))
        }

        binding.tutorialBannerCard.setOnClickListener {
            startActivity(TutorialActivity.createIntent(this, launchZenAfter = false))
        }

        binding.btnSettings.setOnClickListener {
            startActivity(SettingsActivity.createIntent(this))
        }

        val launchCampaignFrontier = View.OnClickListener {
            val frontierLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
            startActivity(GameActivity.createCampaignIntent(this, frontierLevel))
        }
        binding.btnContinueLevel.setOnClickListener(launchCampaignFrontier)
        binding.campaignPreviewFrame.setOnClickListener(launchCampaignFrontier)

        binding.btnAllChapters.setOnClickListener {
            val frontierLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
            val currentChapter = InfiniteCampaign.chapterForLevel(frontierLevel)
            startActivity(LevelsActivity.createIntent(this, currentChapter))
        }

        binding.btnPlayDaily.setOnClickListener {
            val todayKey = DailySeed.todayDateKey()
            startActivity(GameActivity.createDailyIntent(this, todayKey))
        }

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
    }

    private fun resolveActivePalette(): ThemePalette {
        val frontierLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
        val cfg = InfiniteCampaign.levelConfig(frontierLevel)
        return if (progressRepo.isAutoChapterThemeEnabled()) {
            ThemePalette.forSeason(cfg.season)
        } else {
            ThemePalette.forTheme(progressRepo.getSelectedTheme())
        }
    }

    private fun applyActiveTheme() {
        val palette = resolveActivePalette()
        currentPalette = palette
        palette.applySystemBars(this)

        binding.rootContainer.setBackgroundColor(palette.canvas)
        binding.brandTitle.setTextColor(palette.numeral)
        binding.tvBrandSubtitle.setTextColor(palette.mutedText)

        // Sculpted header icon buttons
        binding.btnHowToPlay.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.btnHowToPlay.setColorFilter(palette.numeral)
        binding.btnSettings.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.btnSettings.setColorFilter(palette.numeral)

        binding.topDivider.setBackgroundColor(palette.gridLine)
        binding.bannerTopDivider.setBackgroundColor(palette.gridLine)
        binding.adBannerContainer.setBackgroundColor(palette.surfaceSubtle)

        // Primary Campaign Hero Card
        binding.campaignHeroCard.background = palette.sculptedCard(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 18f,
            strokeWidthDp = 1f
        )
        binding.tvCampaignChapterTitle.setTextColor(palette.numeral)
        binding.tvCampaignChapterSubtitle.setTextColor(palette.mutedText)
        binding.tvCampaignLevelBadge.setTextColor(palette.brassPin)
        binding.tvCampaignLevelBadge.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceSubtle,
            strokeColor = palette.brassPin,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )

        binding.campaignPreviewFrame.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.campaignPreviewBoard.applyPalette(palette)

        binding.tvCampaignDifficultyTag.setTextColor(palette.bridge)
        binding.tvCampaignDifficultyTag.background = palette.hairlineSurface(
            context = this,
            fillColor = ThemePalette.withAlpha(palette.surfaceTile, 232),
            strokeColor = palette.gridLine,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )

        binding.homeChapterProgressBar.progressTintList = ColorStateList.valueOf(palette.satisfiedRim)
        binding.homeChapterProgressBar.progressBackgroundTintList = ColorStateList.valueOf(palette.gridLine)
        binding.tvHomeChapterProgress.setTextColor(palette.mutedText)

        binding.btnContinueLevel.setTextColor(palette.onPrimaryButton)
        binding.btnContinueLevel.background = palette.interactiveGradientSurface(
            context = this,
            startColor = palette.primaryButton,
            endColor = palette.primaryButtonEnd,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 14f,
            strokeWidthDp = 0f
        )

        binding.btnAllChapters.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.tvAllChaptersLabel.setTextColor(palette.numeral)
        binding.ivAllChaptersChevron.setColorFilter(palette.numeral)

        // Compact Daily Challenge Card
        binding.dailyHeroPanel.background = palette.sculptedCard(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 16f,
            strokeWidthDp = 1f
        )
        binding.tvDailyHeading.setTextColor(palette.numeral)
        binding.tvDailyDate.setTextColor(palette.mutedText)
        binding.tvDailyDifficultyBadge.setTextColor(palette.bridge)
        binding.tvDailyDifficultyBadge.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceSubtle,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )
        binding.tvDailySolvedTag.setTextColor(palette.satisfiedNumeral)
        binding.tvDailySolvedTag.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.satisfiedFill,
            strokeColor = palette.satisfiedRim,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )

        binding.streakBadge.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )
        binding.ivStreakMark.setColorFilter(palette.brassPin)
        binding.tvStreakValue.setTextColor(palette.numeral)

        binding.btnPlayDaily.setTextColor(palette.numeral)
        binding.btnPlayDaily.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceSubtle,
            strokeColor = palette.bridge,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1.2f
        )

        binding.btnDailyArchive.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.ivArchiveIcon.setColorFilter(palette.numeral)
        binding.tvArchiveLabel.setTextColor(palette.numeral)

        // Compact Tutorial Card
        binding.tutorialBannerCard.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 14f,
            strokeWidthDp = 1f
        )
        binding.ivTutorialIcon.setColorFilter(palette.brassPin)
        binding.tvTutorialCardTitle.setTextColor(palette.numeral)
        binding.tvTutorialCardDesc.setTextColor(palette.mutedText)
        binding.tvTutorialPill.setTextColor(palette.onPrimaryButton)
        binding.tvTutorialPill.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.brassPin,
            strokeColor = palette.brassPin,
            cornerRadiusDp = 999f,
            strokeWidthDp = 0f
        )
    }

    private fun refreshDashboard() {
        val totalPoints = progressRepo.getTotalPoints()
        val totalStars = progressRepo.getTotalStarsEarned()
        val totalSolved = progressRepo.getTotalSolved()
        binding.tvBrandSubtitle.text =
            getString(R.string.kake_home_points_stars_solved, totalPoints, totalStars, totalSolved)

        // Frontier Campaign Hero
        val frontierLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
        val cfg = InfiniteCampaign.levelConfig(frontierLevel)
        val seasonPalette = ThemePalette.forSeason(cfg.season)
        val chapterPoints = progressRepo.getChapterPoints(cfg.chapterNumber)
        val reqPts = InfiniteCampaign.POINTS_REQUIRED_PER_CHAPTER

        binding.campaignChapterBadge.configure(seasonPalette, cfg.season)
        binding.tvCampaignChapterTitle.text = getString(
            R.string.kake_chapter_header_format,
            cfg.chapterNumber,
            ThemePalette.seasonTitle(this, cfg.season)
        )
        binding.tvCampaignChapterSubtitle.text = ThemePalette.seasonSubtitle(this, cfg.season)
        binding.tvCampaignLevelBadge.text = getString(R.string.kake_level_short_badge, frontierLevel)
        binding.tvCampaignDifficultyTag.text = getString(
            R.string.kake_game_practice_label,
            ThemePalette.difficultyLabel(this, cfg.difficulty),
            cfg.difficulty.cols,
            cfg.difficulty.rows
        )

        binding.homeChapterProgressBar.max = reqPts
        binding.homeChapterProgressBar.progress = chapterPoints.coerceAtMost(reqPts)
        binding.tvHomeChapterProgress.text = getString(
            R.string.kake_chapter_points_fraction,
            chapterPoints,
            reqPts
        )
        binding.btnContinueLevel.text = getString(R.string.kake_home_continue_level, frontierLevel)

        // Daily Challenge compact card
        val todayKey = DailySeed.todayDateKey()
        val cal = Calendar.getInstance()
        val dailyDifficulty = DailySeed.difficultyForDate(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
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
        binding.btnPlayDaily.setText(
            if (isDailyDone) R.string.kake_home_replay_today else R.string.kake_home_play_today
        )

        // Load live miniature preview of frontier Campaign Level N
        previewJob?.cancel()
        previewJob = activityScope.launch {
            val puzzle = withContext(Dispatchers.Default) {
                InfiniteCampaign.generateLevelPuzzle(frontierLevel)
            }
            val savedSnapshot = progressRepo.loadSavedBoard(puzzle.id)
            val previewBridges = savedSnapshot?.bridges ?: emptyMap()
            binding.campaignPreviewBoard.setChapterSeason(cfg.season)
            binding.campaignPreviewBoard.setPreviewPuzzle(puzzle, previewBridges)
        }
    }

    private fun syncBannerContainer() {
        if (!adsManager.isBannerCurrentlyAllowed()) {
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
