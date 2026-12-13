package com.kakeatelier.bridges

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityLevelsBinding
import com.kakeatelier.bridges.databinding.ItemChapterTabBinding
import com.kakeatelier.bridges.databinding.ItemLevelTileBinding
import com.kakeatelier.bridges.engine.CampaignLevel
import com.kakeatelier.bridges.engine.InfiniteCampaign
import com.kakeatelier.bridges.ui.ThemePalette

/**
 * Dedicated full-screen Infinite Chapters & Levels Map.
 * Players browse chapters (10 levels per chapter, cycling across 6 seasonal worlds)
 * up to one preview chapter beyond their current frontier.
 */
class LevelsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLevelsBinding
    private lateinit var progressRepo: ProgressRepository
    private var appPalette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
    private var selectedChapter: Int = 1
    private var highestUnlockedLevel: Int = 1

    private lateinit var chapterAdapter: ChapterTabAdapter
    private lateinit var levelAdapter: LevelTileAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityLevelsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        highestUnlockedLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
        selectedChapter = savedInstanceState?.getInt(STATE_SELECTED_CHAPTER)
            ?: intent.getIntExtra(
                EXTRA_INITIAL_CHAPTER,
                InfiniteCampaign.chapterForLevel(highestUnlockedLevel)
            ).coerceAtLeast(1)

        setupRecyclerViews()
        binding.btnLevelsBack.setOnClickListener { finish() }

        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_CHAPTER, selectedChapter)
    }

    private fun setupRecyclerViews() {
        chapterAdapter = ChapterTabAdapter { chapterNum ->
            if (selectedChapter != chapterNum) {
                selectedChapter = chapterNum
                renderSelectedChapter()
            }
        }
        binding.rvChapterTabs.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvChapterTabs.adapter = chapterAdapter

        levelAdapter = LevelTileAdapter { level ->
            if (progressRepo.isLevelUnlocked(level.levelNumber)) {
                startActivity(GameActivity.createCampaignIntent(this, level.levelNumber))
            } else {
                Toast.makeText(
                    this,
                    getString(R.string.kake_levels_locked_toast, highestUnlockedLevel),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        binding.rvLevelGrid.layoutManager = GridLayoutManager(this, 2)
        binding.rvLevelGrid.adapter = levelAdapter
    }

    private fun refreshAll() {
        highestUnlockedLevel = progressRepo.getHighestUnlockedLevel().coerceAtLeast(1)
        val maxVisibleChapter = InfiniteCampaign.chapterForLevel(highestUnlockedLevel) + 1
        if (selectedChapter > maxVisibleChapter) {
            selectedChapter = maxVisibleChapter
        }

        val effectiveTheme = if (progressRepo.isAutoChapterThemeEnabled()) {
            InfiniteCampaign.seasonForChapter(selectedChapter).theme
        } else {
            progressRepo.getSelectedTheme()
        }
        appPalette = ThemePalette.forTheme(effectiveTheme)
        applyChromeTheme(appPalette)

        val totalStars = progressRepo.getTotalStarsEarned()
        binding.tvTotalStarsPill.text = getString(R.string.kake_stars_count_pill, totalStars)

        val chapters = (1..maxVisibleChapter).toList()
        chapterAdapter.submit(chapters, selectedChapter, highestUnlockedLevel, appPalette)
        binding.rvChapterTabs.scrollToPosition((selectedChapter - 1).coerceAtLeast(0))

        renderSelectedChapter()
    }

    private fun applyChromeTheme(palette: ThemePalette) {
        palette.applySystemBars(this)
        binding.levelsRoot.setBackgroundColor(palette.canvas)
        binding.btnLevelsBack.setColorFilter(palette.numeral)
        binding.tvLevelsTitle.setTextColor(palette.numeral)
        binding.levelsTopDivider.setBackgroundColor(palette.gridLine)

        binding.tvTotalStarsPill.setTextColor(palette.brassPin)
        binding.tvTotalStarsPill.background = palette.hairlineSurface(
            context = this,
            fillColor = palette.surfaceTile,
            strokeColor = palette.brassPin,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )
    }

    private fun renderSelectedChapter() {
        val season = InfiniteCampaign.seasonForChapter(selectedChapter)
        val chapterPalette = ThemePalette.forSeason(season)

        // Always immerse the Chapters & Levels screen in the selected chapter's vivid studio world
        appPalette = chapterPalette
        applyChromeTheme(appPalette)

        val range = InfiniteCampaign.levelRangeForChapter(selectedChapter)
        val completed = progressRepo.getCompletedCountInChapter(selectedChapter)

        binding.chapterBannerCard.background = chapterPalette.gradientSurface(
            context = this,
            startColor = chapterPalette.surfaceTile,
            endColor = chapterPalette.surfaceSubtle,
            strokeColor = chapterPalette.brassPin,
            cornerRadiusDp = 18f,
            strokeWidthDp = 1.5f
        )
        binding.chapterBannerBadge.configure(chapterPalette, season)
        binding.chapterBannerCard.alpha = 0.86f
        binding.chapterBannerCard.animate().alpha(1f).setDuration(220L).start()

        binding.tvChapterBannerKicker.text = getString(
            R.string.kake_chapter_range_kicker,
            selectedChapter,
            range.first,
            range.last
        )
        binding.tvChapterBannerKicker.setTextColor(chapterPalette.brassPin)

        binding.tvChapterBannerTitle.text = ThemePalette.seasonTitle(this, season)
        binding.tvChapterBannerTitle.setTextColor(chapterPalette.numeral)

        binding.tvChapterBannerSubtitle.text = ThemePalette.seasonSubtitle(this, season)
        binding.tvChapterBannerSubtitle.setTextColor(chapterPalette.mutedText)

        binding.chapterProgressBar.max = InfiniteCampaign.LEVELS_PER_CHAPTER
        binding.chapterProgressBar.progress = completed
        binding.chapterProgressBar.progressTintList = ColorStateList.valueOf(chapterPalette.satisfiedRim)
        binding.chapterProgressBar.progressBackgroundTintList = ColorStateList.valueOf(chapterPalette.gridLine)

        binding.tvChapterProgressLabel.text = getString(
            R.string.kake_chapter_progress_fraction,
            completed,
            InfiniteCampaign.LEVELS_PER_CHAPTER
        )
        binding.tvChapterProgressLabel.setTextColor(chapterPalette.numeral)

        val maxVisibleChapter = InfiniteCampaign.chapterForLevel(highestUnlockedLevel) + 1
        chapterAdapter.submit((1..maxVisibleChapter).toList(), selectedChapter, highestUnlockedLevel, appPalette)

        val levels = range.map { InfiniteCampaign.levelConfig(it) }
        levelAdapter.submit(levels, highestUnlockedLevel, chapterPalette, progressRepo)
    }

    private class ChapterTabAdapter(
        private val onChapterClicked: (Int) -> Unit
    ) : RecyclerView.Adapter<ChapterTabAdapter.VH>() {

        private var chapters: List<Int> = emptyList()
        private var selectedChapter: Int = 1
        private var highestUnlockedLevel: Int = 1
        private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO

        fun submit(
            items: List<Int>,
            selected: Int,
            highestLevel: Int,
            themePalette: ThemePalette
        ) {
            chapters = items
            selectedChapter = selected
            highestUnlockedLevel = highestLevel
            palette = themePalette
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemChapterTabBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(binding)
        }

        override fun getItemCount(): Int = chapters.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val chapterNum = chapters[position]
            val season = InfiniteCampaign.seasonForChapter(chapterNum)
            val seasonPalette = ThemePalette.forSeason(season)
            val isSelected = chapterNum == selectedChapter
            val firstLevel = InfiniteCampaign.levelRangeForChapter(chapterNum).first
            val isLocked = firstLevel > highestUnlockedLevel

            val ctx = holder.itemView.context
            holder.binding.tvChapterTabLabel.text =
                ctx.getString(R.string.kake_chapter_tab_label, chapterNum)

            holder.binding.chapterTabDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(seasonPalette.primaryButton)
            }

            if (isSelected) {
                holder.binding.chapterTabRoot.background = palette.interactiveGradientSurface(
                    context = ctx,
                    startColor = seasonPalette.primaryButton,
                    endColor = seasonPalette.primaryButtonEnd,
                    strokeColor = seasonPalette.brassPin,
                    cornerRadiusDp = 999f,
                    strokeWidthDp = 1.2f
                )
                holder.binding.tvChapterTabLabel.setTextColor(seasonPalette.onPrimaryButton)
                holder.binding.ivChapterTabLock.setColorFilter(seasonPalette.onPrimaryButton)
            } else {
                holder.binding.chapterTabRoot.background = palette.interactiveSurface(
                    context = ctx,
                    fillColor = palette.surfaceTile,
                    strokeColor = palette.gridLine,
                    cornerRadiusDp = 999f,
                    strokeWidthDp = 1f
                )
                holder.binding.tvChapterTabLabel.setTextColor(
                    if (isLocked) palette.mutedText else palette.numeral
                )
                holder.binding.ivChapterTabLock.setColorFilter(palette.mutedText)
            }

            holder.binding.ivChapterTabLock.visibility = if (isLocked) View.VISIBLE else View.GONE
            holder.binding.chapterTabRoot.alpha = if (isLocked && !isSelected) 0.72f else 1f
            holder.binding.chapterTabRoot.setOnClickListener { onChapterClicked(chapterNum) }
        }

        class VH(val binding: ItemChapterTabBinding) : RecyclerView.ViewHolder(binding.root)
    }

    private class LevelTileAdapter(
        private val onLevelClicked: (CampaignLevel) -> Unit
    ) : RecyclerView.Adapter<LevelTileAdapter.VH>() {

        private var levels: List<CampaignLevel> = emptyList()
        private var highestUnlockedLevel: Int = 1
        private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO
        private var repo: ProgressRepository? = null

        fun submit(
            items: List<CampaignLevel>,
            highestLevel: Int,
            themePalette: ThemePalette,
            progressRepository: ProgressRepository
        ) {
            levels = items
            highestUnlockedLevel = highestLevel
            palette = themePalette
            repo = progressRepository
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemLevelTileBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(binding)
        }

        override fun getItemCount(): Int = levels.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.stopPulse()
            val level = levels[position]
            val ctx = holder.itemView.context
            val repository = repo
            val unlocked = repository?.isLevelUnlocked(level.levelNumber) ?: (level.levelNumber <= highestUnlockedLevel)
            val stars = repository?.getLevelStars(level.levelNumber) ?: 0
            val bestSec = repository?.getLevelBestSeconds(level.levelNumber)
            val isFrontier = unlocked && level.levelNumber == highestUnlockedLevel

            holder.binding.tvLevelNumber.text =
                ctx.getString(R.string.kake_level_number_label, level.levelNumber)
            holder.binding.tvLevelDifficulty.text = ctx.getString(
                R.string.kake_game_practice_label,
                ThemePalette.difficultyLabel(ctx, level.difficulty),
                level.difficulty.cols,
                level.difficulty.rows
            )

            holder.binding.tvLevelDifficulty.background = palette.hairlineSurface(
                context = ctx,
                fillColor = palette.surfaceSubtle,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 999f,
                strokeWidthDp = 0f
            )

            if (!unlocked) {
                holder.binding.levelTileRoot.background = palette.hairlineSurface(
                    context = ctx,
                    fillColor = palette.surfaceSubtle,
                    strokeColor = palette.gridLine,
                    cornerRadiusDp = 14f,
                    strokeWidthDp = 1f
                )
                holder.binding.levelTileRoot.alpha = 0.62f
                holder.binding.tvLevelNumber.setTextColor(palette.mutedText)
                holder.binding.tvLevelDifficulty.setTextColor(palette.mutedText)
                holder.binding.ivLevelLock.visibility = View.VISIBLE
                holder.binding.ivLevelLock.setColorFilter(palette.mutedText)
                holder.binding.tvLevelCurrentPill.visibility = View.GONE
                holder.binding.tvLevelStars.text = "☆☆☆"
                holder.binding.tvLevelStars.setTextColor(palette.gridLine)
                holder.binding.tvLevelBestTime.text = ctx.getString(R.string.kake_levels_locked_short)
                holder.binding.tvLevelBestTime.setTextColor(palette.mutedText)
            } else {
                val strokeColor = when {
                    isFrontier -> palette.brassPin
                    stars > 0 -> palette.satisfiedRim
                    else -> palette.gridLine
                }
                val strokeWidth = if (isFrontier) 2.2f else 1.2f
                holder.binding.levelTileRoot.background = palette.interactiveSurface(
                    context = ctx,
                    fillColor = palette.surfaceTile,
                    strokeColor = strokeColor,
                    cornerRadiusDp = 14f,
                    strokeWidthDp = strokeWidth
                )
                holder.binding.levelTileRoot.alpha = 1f
                holder.binding.tvLevelNumber.setTextColor(palette.numeral)
                holder.binding.tvLevelDifficulty.setTextColor(palette.bridge)
                holder.binding.ivLevelLock.visibility = View.GONE

                if (isFrontier) {
                    holder.binding.tvLevelCurrentPill.visibility = View.VISIBLE
                    holder.binding.tvLevelCurrentPill.setTextColor(palette.onPrimaryButton)
                    holder.binding.tvLevelCurrentPill.background = palette.hairlineSurface(
                        context = ctx,
                        fillColor = palette.brassPin,
                        strokeColor = palette.brassPin,
                        cornerRadiusDp = 999f,
                        strokeWidthDp = 0f
                    )
                    holder.startFrontierPulse(palette.brassPin)
                } else {
                    holder.binding.tvLevelCurrentPill.visibility = View.GONE
                }

                val filled = "★".repeat(stars.coerceIn(0, 3))
                val empty = "☆".repeat((3 - stars).coerceIn(0, 3))
                holder.binding.tvLevelStars.text = filled + empty
                holder.binding.tvLevelStars.setTextColor(
                    if (stars > 0) palette.brassPin else palette.mutedText
                )

                holder.binding.tvLevelBestTime.text = bestSec?.let {
                    ThemePalette.formatElapsed(it)
                } ?: ctx.getString(R.string.kake_levels_play_short)
                holder.binding.tvLevelBestTime.setTextColor(
                    if (bestSec != null) palette.satisfiedRim else palette.mutedText
                )
            }

            holder.binding.levelTileRoot.setOnClickListener { onLevelClicked(level) }
        }

        override fun onViewRecycled(holder: VH) {
            holder.stopPulse()
            super.onViewRecycled(holder)
        }

        class VH(val binding: ItemLevelTileBinding) : RecyclerView.ViewHolder(binding.root) {
            private var pulseAnimator: ValueAnimator? = null

            fun startFrontierPulse(accentColor: Int) {
                stopPulse()
                pulseAnimator = ValueAnimator.ofFloat(0.75f, 1.0f).apply {
                    duration = 950L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    addUpdateListener { anim ->
                        val v = anim.animatedValue as Float
                        binding.tvLevelCurrentPill.alpha = v
                        binding.tvLevelCurrentPill.scaleX = 0.96f + 0.04f * v
                        binding.tvLevelCurrentPill.scaleY = 0.96f + 0.04f * v
                    }
                    start()
                }
            }

            fun stopPulse() {
                pulseAnimator?.cancel()
                pulseAnimator = null
                binding.tvLevelCurrentPill.alpha = 1f
                binding.tvLevelCurrentPill.scaleX = 1f
                binding.tvLevelCurrentPill.scaleY = 1f
            }
        }
    }

    companion object {
        private const val EXTRA_INITIAL_CHAPTER = "extra_initial_chapter"
        private const val STATE_SELECTED_CHAPTER = "state_selected_chapter"

        fun createIntent(context: Context, initialChapter: Int? = null): Intent {
            return Intent(context, LevelsActivity::class.java).apply {
                if (initialChapter != null) putExtra(EXTRA_INITIAL_CHAPTER, initialChapter)
            }
        }
    }
}
