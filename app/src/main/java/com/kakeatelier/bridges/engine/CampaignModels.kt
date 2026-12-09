package com.kakeatelier.bridges.engine

enum class ChapterSeason(val index: Int, val id: String, val theme: PaperTheme) {
    KYOTO_HARBOR(0, "kyoto_harbor", PaperTheme.PORCELAIN_INDIGO),
    BAMBOO_MIST(1, "bamboo_mist", PaperTheme.BAMBOO_MIST),
    AMBER_LANTERN(2, "amber_lantern", PaperTheme.SUNLIT_CEDAR),
    ALPINE_BLUEPRINT(3, "alpine_blueprint", PaperTheme.ALPINE_BLUEPRINT),
    SAKURA_DAWN(4, "sakura_dawn", PaperTheme.SAKURA_DAWN),
    MIDNIGHT_OBSERVATORY(5, "midnight_observatory", PaperTheme.DEEP_HARBOR)
}

data class CampaignLevel(
    val levelNumber: Int,       // 1..∞
    val chapterNumber: Int,     // 1..∞ (1 = Lv 1..10, 2 = Lv 11..20, ...)
    val levelInChapter: Int,    // 1..10
    val season: ChapterSeason,
    val difficulty: Difficulty,
    val seed: Long,
    val puzzleId: String        // "campaign_lv_<N>"
)

object InfiniteCampaign {
    const val LEVELS_PER_CHAPTER = 10

    private const val CAMPAIGN_SEED_SALT = 0x4B414B455F563300L // "KAKE_V3\0"
    private const val GOLDEN_GAMMA = -0x61c8864680b583ebL      // 0x9E3779B97F4A7C15UL

    fun chapterForLevel(levelNumber: Int): Int {
        val safeLevel = levelNumber.coerceAtLeast(1)
        return ((safeLevel - 1) / LEVELS_PER_CHAPTER) + 1
    }

    fun levelInChapter(levelNumber: Int): Int {
        val safeLevel = levelNumber.coerceAtLeast(1)
        return ((safeLevel - 1) % LEVELS_PER_CHAPTER) + 1
    }

    fun seasonForChapter(chapterNumber: Int): ChapterSeason {
        val safeChapter = chapterNumber.coerceAtLeast(1)
        val seasons = ChapterSeason.entries
        return seasons[(safeChapter - 1) % seasons.size]
    }

    fun levelRangeForChapter(chapterNumber: Int): IntRange {
        val safeChapter = chapterNumber.coerceAtLeast(1)
        val start = (safeChapter - 1) * LEVELS_PER_CHAPTER + 1
        return start..(start + LEVELS_PER_CHAPTER - 1)
    }

    fun levelConfig(levelNumber: Int): CampaignLevel {
        val safeLevel = levelNumber.coerceAtLeast(1)
        val chapter = chapterForLevel(safeLevel)
        val inChapter = levelInChapter(safeLevel)
        val season = seasonForChapter(chapter)
        val difficulty = difficultyForLevel(safeLevel, inChapter)
        val seed = SplitMix64.mix64(
            CAMPAIGN_SEED_SALT xor (safeLevel.toLong() * GOLDEN_GAMMA)
        )
        return CampaignLevel(
            levelNumber = safeLevel,
            chapterNumber = chapter,
            levelInChapter = inChapter,
            season = season,
            difficulty = difficulty,
            seed = seed,
            puzzleId = "campaign_lv_$safeLevel"
        )
    }

    fun generateLevelPuzzle(levelNumber: Int): Puzzle {
        val cfg = levelConfig(levelNumber)
        return PuzzleGenerator.generate(
            difficulty = cfg.difficulty,
            seed = cfg.seed,
            id = cfg.puzzleId
        )
    }

    fun starsForCompletion(hintsUsed: Int): Int = when {
        hintsUsed <= 0 -> 3
        hintsUsed == 1 -> 2
        else -> 1
    }

    private fun difficultyForLevel(levelNumber: Int, levelInChapter: Int): Difficulty = when {
        levelNumber <= 3 -> Difficulty.ZEN
        levelNumber <= 10 -> if (levelNumber <= 6) Difficulty.ZEN else Difficulty.CALM
        levelNumber <= 20 -> if (levelInChapter <= 4) Difficulty.CALM else Difficulty.CRAFT
        levelNumber <= 35 -> when {
            levelInChapter == 1 -> Difficulty.CRAFT
            levelNumber <= 26 -> Difficulty.CRAFT
            else -> Difficulty.DEEP
        }
        else -> when {
            levelInChapter == 1 -> Difficulty.CRAFT
            levelInChapter <= 5 -> Difficulty.DEEP
            else -> Difficulty.MASTER
        }
    }
}
