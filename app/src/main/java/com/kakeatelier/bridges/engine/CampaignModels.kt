package com.kakeatelier.bridges.engine

enum class ChapterSeason(val index: Int, val id: String, val theme: PaperTheme) {
    KYOTO_HARBOR(0, "kyoto_harbor", PaperTheme.PORCELAIN_INDIGO),
    BAMBOO_MIST(1, "bamboo_mist", PaperTheme.BAMBOO_MIST),
    AMBER_LANTERN(2, "amber_lantern", PaperTheme.SUNLIT_CEDAR),
    ALPINE_BLUEPRINT(3, "alpine_blueprint", PaperTheme.ALPINE_BLUEPRINT),
    SAKURA_DAWN(4, "sakura_dawn", PaperTheme.SAKURA_DAWN),
    MIDNIGHT_OBSERVATORY(5, "midnight_observatory", PaperTheme.DEEP_HARBOR)
}

data class StarTimeTargets(
    val threeStarMaxSec: Int,
    val twoStarMaxSec: Int
)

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
    const val POINTS_PER_STAR = 10
    const val MAX_POINTS_PER_CHAPTER = LEVELS_PER_CHAPTER * 3 * POINTS_PER_STAR // 300 pts
    const val POINTS_REQUIRED_PER_CHAPTER = 200 // >= 200/300 pts (20/30 stars) to unlock next chapter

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

    /** Time thresholds (seconds) for earning 3 stars and 2 stars per board size/difficulty. */
    fun starTimeTargets(difficulty: Difficulty): StarTimeTargets = when (difficulty) {
        Difficulty.ZEN -> StarTimeTargets(threeStarMaxSec = 35, twoStarMaxSec = 75)
        Difficulty.CALM -> StarTimeTargets(threeStarMaxSec = 65, twoStarMaxSec = 135)
        Difficulty.CRAFT -> StarTimeTargets(threeStarMaxSec = 150, twoStarMaxSec = 290)
        Difficulty.DEEP -> StarTimeTargets(threeStarMaxSec = 240, twoStarMaxSec = 450)
        Difficulty.MASTER -> StarTimeTargets(threeStarMaxSec = 360, twoStarMaxSec = 660)
    }

    /**
     * Time-based 1..3 star rating with a gentle hint cap so both speed and pure logic matter.
     * - Faster than threeStarMaxSec -> 3★ (30 pts)
     * - Faster than twoStarMaxSec   -> 2★ (20 pts)
     * - Slower                      -> 1★ (10 pts)
     * Using 1 hint caps rating at 2★; 2+ hints caps at 1★.
     */
    fun starsForCompletion(difficulty: Difficulty, elapsedSeconds: Int, hintsUsed: Int): Int {
        val safeSeconds = elapsedSeconds.coerceAtLeast(0)
        val targets = starTimeTargets(difficulty)
        val timeStars = when {
            safeSeconds <= targets.threeStarMaxSec -> 3
            safeSeconds <= targets.twoStarMaxSec -> 2
            else -> 1
        }
        return when {
            hintsUsed <= 0 -> timeStars
            hintsUsed == 1 -> minOf(timeStars, 2)
            else -> 1
        }
    }

    /** Backward-compatible hint-only star rating helper. */
    fun starsForCompletion(hintsUsed: Int): Int = when {
        hintsUsed <= 0 -> 3
        hintsUsed == 1 -> 2
        else -> 1
    }

    fun pointsForStars(stars: Int): Int = stars.coerceIn(0, 3) * POINTS_PER_STAR

    fun canUnlockNextChapter(completedLevelsInChapter: Int, chapterPoints: Int): Boolean {
        return completedLevelsInChapter >= LEVELS_PER_CHAPTER &&
            chapterPoints >= POINTS_REQUIRED_PER_CHAPTER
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
