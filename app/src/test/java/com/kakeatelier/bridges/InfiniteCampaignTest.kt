package com.kakeatelier.bridges

import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.InfiniteCampaign
import com.kakeatelier.bridges.engine.LogicalSolver
import com.kakeatelier.bridges.engine.PaperTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InfiniteCampaignTest {

    @Test
    fun paperThemeAndChapterSeason_sixWorldContractParity() {
        assertEquals(6, PaperTheme.values().size)
        assertEquals(6, ChapterSeason.values().size)

        assertEquals(PaperTheme.PORCELAIN_INDIGO, ChapterSeason.KYOTO_HARBOR.theme)
        assertEquals("kyoto_harbor", ChapterSeason.KYOTO_HARBOR.id)

        assertEquals(PaperTheme.BAMBOO_MIST, ChapterSeason.BAMBOO_MIST.theme)
        assertEquals("bamboo_mist", ChapterSeason.BAMBOO_MIST.id)

        assertEquals(PaperTheme.SUNLIT_CEDAR, ChapterSeason.AMBER_LANTERN.theme)
        assertEquals("amber_lantern", ChapterSeason.AMBER_LANTERN.id)

        assertEquals(PaperTheme.ALPINE_BLUEPRINT, ChapterSeason.ALPINE_BLUEPRINT.theme)
        assertEquals("alpine_blueprint", ChapterSeason.ALPINE_BLUEPRINT.id)

        assertEquals(PaperTheme.SAKURA_DAWN, ChapterSeason.SAKURA_DAWN.theme)
        assertEquals("sakura_dawn", ChapterSeason.SAKURA_DAWN.id)

        assertEquals(PaperTheme.DEEP_HARBOR, ChapterSeason.MIDNIGHT_OBSERVATORY.theme)
        assertEquals("midnight_observatory", ChapterSeason.MIDNIGHT_OBSERVATORY.id)
    }

    @Test
    fun chapterProgressionMath_levels1To60AndBeyond_tenPerChapterAndSixSeasonRotation() {
        assertEquals(10, InfiniteCampaign.LEVELS_PER_CHAPTER)

        val expectedSeasons = listOf(
            ChapterSeason.KYOTO_HARBOR,
            ChapterSeason.BAMBOO_MIST,
            ChapterSeason.AMBER_LANTERN,
            ChapterSeason.ALPINE_BLUEPRINT,
            ChapterSeason.SAKURA_DAWN,
            ChapterSeason.MIDNIGHT_OBSERVATORY
        )

        for (chapter in 1..12) {
            val expectedRange = ((chapter - 1) * 10 + 1)..(chapter * 10)
            assertEquals(expectedRange, InfiniteCampaign.levelRangeForChapter(chapter))
            assertEquals(10, InfiniteCampaign.levelRangeForChapter(chapter).count())
            assertEquals(
                expectedSeasons[(chapter - 1) % 6],
                InfiniteCampaign.seasonForChapter(chapter)
            )
        }

        for (level in 1..60) {
            val expectedChapter = ((level - 1) / 10) + 1
            val expectedInChapter = ((level - 1) % 10) + 1
            assertEquals("chapterForLevel($level)", expectedChapter, InfiniteCampaign.chapterForLevel(level))
            assertEquals("levelInChapter($level)", expectedInChapter, InfiniteCampaign.levelInChapter(level))
        }

        // Verify infinite scaling beyond 60
        assertEquals(7, InfiniteCampaign.chapterForLevel(61))
        assertEquals(1, InfiniteCampaign.levelInChapter(61))
        assertEquals(ChapterSeason.KYOTO_HARBOR, InfiniteCampaign.seasonForChapter(7))

        assertEquals(100, InfiniteCampaign.chapterForLevel(1000))
        assertEquals(10, InfiniteCampaign.levelInChapter(1000))
    }

    @Test
    fun levelConfig_levels1To60_deterministicUniqueSeedsAndSeasonDistribution() {
        val seenSeeds = HashSet<Long>()
        val seenIds = HashSet<String>()
        val seasonCounts = HashMap<ChapterSeason, Int>()

        for (level in 1..60) {
            val config = InfiniteCampaign.levelConfig(level)
            val repeat = InfiniteCampaign.levelConfig(level)
            assertEquals("levelConfig($level) must be deterministic", config, repeat)

            assertEquals(level, config.levelNumber)
            assertEquals(InfiniteCampaign.chapterForLevel(level), config.chapterNumber)
            assertEquals(InfiniteCampaign.levelInChapter(level), config.levelInChapter)
            assertEquals(InfiniteCampaign.seasonForChapter(config.chapterNumber), config.season)
            assertEquals("campaign_lv_$level", config.puzzleId)

            assertTrue("Duplicate campaign seed at level $level", seenSeeds.add(config.seed))
            assertTrue("Duplicate puzzleId at level $level", seenIds.add(config.puzzleId))
            seasonCounts[config.season] = (seasonCounts[config.season] ?: 0) + 1
        }

        assertEquals(60, seenSeeds.size)
        assertEquals(6, seasonCounts.size)
        for (season in ChapterSeason.values()) {
            assertEquals("Season $season should cover exactly 10 levels in Lv 1..60", 10, seasonCounts[season])
        }
    }

    @Test
    fun starsForCompletion_matchesContractThresholds() {
        assertEquals(3, InfiniteCampaign.starsForCompletion(0))
        assertEquals(2, InfiniteCampaign.starsForCompletion(1))
        assertEquals(1, InfiniteCampaign.starsForCompletion(2))
        assertEquals(1, InfiniteCampaign.starsForCompletion(3))
        assertEquals(1, InfiniteCampaign.starsForCompletion(10))
    }

    @Test
    fun timeBasedStars_pointsAndChapterPointsGate_enforceMasteryProgression() {
        // ZEN (6x6): <=18s => 3*, <=40s => 2*, >40s => 1*
        assertEquals(3, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 12, hintsUsed = 0))
        assertEquals(3, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 18, hintsUsed = 0))
        assertEquals(2, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 19, hintsUsed = 0))
        assertEquals(2, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 40, hintsUsed = 0))
        assertEquals(1, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 41, hintsUsed = 0))

        // Hint and mistake/erase caps combine cleanly with speed rating
        assertEquals(2, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 10, hintsUsed = 1))
        assertEquals(1, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 10, hintsUsed = 2))
        assertEquals(1, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 50, hintsUsed = 1))
        assertEquals(2, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 10, hintsUsed = 0, mistakesAndErases = 1))
        assertEquals(1, InfiniteCampaign.starsForCompletion(Difficulty.ZEN, elapsedSeconds = 10, hintsUsed = 0, mistakesAndErases = 3))

        // Larger boards have proportionally wider time targets
        assertTrue(
            InfiniteCampaign.starTimeTargets(Difficulty.MASTER).threeStarMaxSec >
                InfiniteCampaign.starTimeTargets(Difficulty.DEEP).threeStarMaxSec
        )
        assertTrue(
            InfiniteCampaign.starTimeTargets(Difficulty.DEEP).threeStarMaxSec >
                InfiniteCampaign.starTimeTargets(Difficulty.CRAFT).threeStarMaxSec
        )

        // Points math: 10 points per star, max 300/chapter, 200 required to unlock next chapter
        assertEquals(10, InfiniteCampaign.pointsForStars(1))
        assertEquals(20, InfiniteCampaign.pointsForStars(2))
        assertEquals(30, InfiniteCampaign.pointsForStars(3))
        assertEquals(300, InfiniteCampaign.MAX_POINTS_PER_CHAPTER)
        assertEquals(200, InfiniteCampaign.POINTS_REQUIRED_PER_CHAPTER)

        // Chapter gate: requires BOTH all 10 levels AND >= 200 points
        assertFalse(InfiniteCampaign.canUnlockNextChapter(completedLevelsInChapter = 9, chapterPoints = 270))
        assertFalse(InfiniteCampaign.canUnlockNextChapter(completedLevelsInChapter = 10, chapterPoints = 190))
        assertTrue(InfiniteCampaign.canUnlockNextChapter(completedLevelsInChapter = 10, chapterPoints = 200))
        assertTrue(InfiniteCampaign.canUnlockNextChapter(completedLevelsInChapter = 10, chapterPoints = 300))
    }

    @Test
    fun sampleCampaignLevelsAcrossChapters1To6_pureLogicSolvableAndDeterministic() {
        // First, middle, and final level of each chapter 1..6 + wrap-around level 61 (Chapter 7)
        val sampleLevels = listOf(
            1, 5, 10,
            11, 15, 20,
            21, 25, 30,
            31, 35, 40,
            41, 45, 50,
            51, 55, 60,
            61
        )

        for (level in sampleLevels) {
            val config = InfiniteCampaign.levelConfig(level)
            val puzzle = InfiniteCampaign.generateLevelPuzzle(level)
            val repeat = InfiniteCampaign.generateLevelPuzzle(level)

            assertEquals("Campaign Lv $level must be deterministic", puzzle, repeat)
            assertEquals("Campaign Lv $level puzzleId mismatch", config.puzzleId, puzzle.id)
            assertEquals("Campaign Lv $level seed mismatch", config.seed, puzzle.seed)
            assertEquals("Campaign Lv $level difficulty mismatch", config.difficulty, puzzle.difficulty)
            assertTrue("Campaign Lv $level must have >= 4 islands", puzzle.islands.size >= 4)

            val activeSolution = puzzle.solution.filterValues { it > 0 }
            val solvedBoard = BoardState(puzzle = puzzle, bridges = activeSolution)
            assertTrue("Campaign Lv $level must form 100% single connected component", solvedBoard.isAllConnected())
            assertTrue("Campaign Lv $level solution must satisfy all island degrees", solvedBoard.isSolved())

            // Zero crossing bridges
            val activeEdges = activeSolution.keys.toList()
            for (i in activeEdges.indices) {
                for (j in i + 1 until activeEdges.size) {
                    assertFalse(
                        "Campaign Lv $level has crossing bridges ${activeEdges[i]} and ${activeEdges[j]}",
                        LogicalSolver.edgesCross(puzzle, activeEdges[i], activeEdges[j])
                    )
                }
            }

            // Pure-logic zero-guess solver verification
            val solveResult = LogicalSolver.solvePureLogic(puzzle)
            assertTrue("Campaign Lv $level MUST be pure-logic solvable without guessing", solveResult.solved)
            assertEquals(
                "Campaign Lv $level solver solution must match puzzle.solution",
                activeSolution,
                solveResult.solution.filterValues { it > 0 }
            )
        }
    }
}
