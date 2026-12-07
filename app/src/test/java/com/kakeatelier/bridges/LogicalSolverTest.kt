package com.kakeatelier.bridges

import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.DeductionRule
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.Island
import com.kakeatelier.bridges.engine.LogicalSolver
import com.kakeatelier.bridges.engine.Puzzle
import com.kakeatelier.bridges.engine.PuzzleGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicalSolverTest {

    private fun buildPuzzle(
        id: String,
        cols: Int,
        rows: Int,
        islands: List<Island>,
        solution: Map<EdgeKey, Int>
    ): Puzzle {
        val validEdges = mutableListOf<EdgeKey>()
        for (i in islands.indices) {
            for (j in i + 1 until islands.size) {
                val a = islands[i]
                val b = islands[j]
                if (a.row == b.row) {
                    val minC = minOf(a.col, b.col)
                    val maxC = maxOf(a.col, b.col)
                    val blocked = islands.any { it.row == a.row && it.col in (minC + 1) until maxC }
                    if (!blocked) validEdges.add(EdgeKey.of(a.id, b.id))
                } else if (a.col == b.col) {
                    val minR = minOf(a.row, b.row)
                    val maxR = maxOf(a.row, b.row)
                    val blocked = islands.any { it.col == a.col && it.row in (minR + 1) until maxR }
                    if (!blocked) validEdges.add(EdgeKey.of(a.id, b.id))
                }
            }
        }
        return Puzzle(
            id = id,
            seed = 1L,
            difficulty = Difficulty.ZEN,
            cols = cols,
            rows = rows,
            islands = islands,
            validEdges = validEdges,
            solution = solution
        )
    }

    @Test
    fun edgesCross_detectsPerpendicularIntersectionAndIgnoresNonCrossings() {
        val islands = listOf(
            Island(0, 0, 1, 1),
            Island(1, 2, 1, 1),
            Island(2, 1, 0, 1),
            Island(3, 1, 2, 1),
            Island(4, 3, 0, 1),
            Island(5, 3, 2, 1),
            Island(6, 0, 2, 1)
        )
        val puzzle = buildPuzzle("cross-geo", 4, 3, islands, emptyMap())

        val hMid = EdgeKey.of(0, 1)      // (0,1)-(2,1)
        val vMid = EdgeKey.of(2, 3)      // (1,0)-(1,2)
        val vRight = EdgeKey.of(4, 5)    // (3,0)-(3,2)
        val vShared = EdgeKey.of(0, 6)   // (0,1)-(0,2) shares endpoint 0 with hMid

        assertTrue("Perpendicular intersecting edges must cross", LogicalSolver.edgesCross(puzzle, hMid, vMid))
        assertTrue("Crossing must be symmetric", LogicalSolver.edgesCross(puzzle, vMid, hMid))
        assertFalse("Disjoint perpendicular edges must not cross", LogicalSolver.edgesCross(puzzle, hMid, vRight))
        assertFalse("Edges sharing an endpoint must not cross", LogicalSolver.edgesCross(puzzle, hMid, vShared))
        assertFalse("Parallel vertical edges must not cross", LogicalSolver.edgesCross(puzzle, vMid, vRight))
        assertFalse("An edge must not cross itself", LogicalSolver.edgesCross(puzzle, hMid, hMid))
    }

    @Test
    fun singleNeighborForced_solvesChainWithDegreeOneEndpoints() {
        // 0(0,0,deg=1) -- 1(2,0,deg=2) -- 2(2,2,deg=1)
        // Island 0 and Island 2 each have only 1 neighbor and need 1 (< capacity 2),
        // so single-neighbor forced uniquely applies before exact saturation.
        val islands = listOf(
            Island(0, 0, 0, 1),
            Island(1, 2, 0, 2),
            Island(2, 2, 2, 1)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 1,
            EdgeKey.of(1, 2) to 1
        )
        val puzzle = buildPuzzle("single-neighbor", 3, 3, islands, solution)

        val result = LogicalSolver.solvePureLogic(puzzle)
        assertTrue("Single-neighbor chain must solve by pure logic", result.solved)
        assertEquals(1, result.solution[EdgeKey.of(0, 1)])
        assertEquals(1, result.solution[EdgeKey.of(1, 2)])
        assertTrue(
            "Expected SINGLE_NEIGHBOR_FORCED in rulesUsed, got ${result.rulesUsed}",
            DeductionRule.SINGLE_NEIGHBOR_FORCED in result.rulesUsed
        )

        val hint = LogicalSolver.findNextHumanHint(BoardState(puzzle))
        assertNotNull("Expected a hint on empty board", hint)
        assertEquals(DeductionRule.SINGLE_NEIGHBOR_FORCED, hint!!.rule)
        assertEquals(1, hint.recommendedCount)
    }

    @Test
    fun exactSaturation_solvesFourCornerInSquareWithNoSingleNeighborIslands() {
        // 2x2 square where every island has 2 neighbors:
        // 0(0,0,deg=4) == 1(2,0,deg=3)
        //     ||              |
        // 2(0,2,deg=3) -- 3(2,2,deg=2)
        // Initially no island has 1 neighbor; Island 0 needs 4 across 2 neighbors (cap 4).
        val islands = listOf(
            Island(0, 0, 0, 4),
            Island(1, 2, 0, 3),
            Island(2, 0, 2, 3),
            Island(3, 2, 2, 2)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 2,
            EdgeKey.of(0, 2) to 2,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 1
        )
        val puzzle = buildPuzzle("exact-sat", 3, 3, islands, solution)

        val result = LogicalSolver.solvePureLogic(puzzle)
        assertTrue("Exact saturation square must solve", result.solved)
        assertEquals(2, result.solution[EdgeKey.of(0, 1)])
        assertEquals(2, result.solution[EdgeKey.of(0, 2)])
        assertEquals(1, result.solution[EdgeKey.of(1, 3)])
        assertEquals(1, result.solution[EdgeKey.of(2, 3)])
        assertTrue(
            "Expected EXACT_SATURATION in rulesUsed, got ${result.rulesUsed}",
            DeductionRule.EXACT_SATURATION in result.rulesUsed
        )

        val hint = LogicalSolver.findNextHumanHint(BoardState(puzzle))
        assertNotNull(hint)
        assertEquals(DeductionRule.EXACT_SATURATION, hint!!.rule)
        assertEquals(0, hint.primaryIslandId)
        assertEquals(2, hint.recommendedCount)
    }

    @Test
    fun mandatoryBridgeAndCrossingExclusion_solvesPigeonholeCrossingPuzzle() {
        // 7-island puzzle where NO island starts with 1 neighbor or exact saturation:
        // 2(0,0,deg=3) == 4(1,0,deg=4) == 3(2,0,deg=3)
        //     |              (blocked)        |
        // 0(0,1,deg=3) == 1(2,1,deg=4) -------+
        //                     |
        // 6(1,3,deg=2) == 5(2,3,deg=3)
        // Initially edge (4,6) crosses (0,1). Mandatory pigeonhole on island 0 forces (0,1)>=1,
        // which excludes crossing edge (4,6), saturating island 4 and forcing the entire board!
        val islands = listOf(
            Island(0, 0, 1, 3),
            Island(1, 2, 1, 4),
            Island(2, 0, 0, 3),
            Island(3, 2, 0, 3),
            Island(4, 1, 0, 4),
            Island(5, 2, 3, 3),
            Island(6, 1, 3, 2)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 2,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(2, 4) to 2,
            EdgeKey.of(3, 4) to 2,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(1, 5) to 1,
            EdgeKey.of(5, 6) to 2,
            EdgeKey.of(4, 6) to 0
        )
        val puzzle = buildPuzzle("mandatory-crossing", 3, 4, islands, solution)

        assertTrue("Edge (0,1) and (4,6) must cross", LogicalSolver.edgesCross(puzzle, EdgeKey.of(0, 1), EdgeKey.of(4, 6)))

        val result = LogicalSolver.solvePureLogic(puzzle)
        assertTrue("Pigeonhole + crossing puzzle must solve purely", result.solved)
        assertEquals(0, result.solution[EdgeKey.of(4, 6)] ?: 0)
        assertEquals(2, result.solution[EdgeKey.of(0, 1)])
        assertEquals(2, result.solution[EdgeKey.of(2, 4)])
        assertEquals(2, result.solution[EdgeKey.of(3, 4)])
        assertEquals(2, result.solution[EdgeKey.of(5, 6)])
        assertEquals(1, result.solution[EdgeKey.of(1, 5)])
        assertTrue(
            "Expected MANDATORY_BRIDGE in rulesUsed, got ${result.rulesUsed}",
            DeductionRule.MANDATORY_BRIDGE in result.rulesUsed
        )

        val hint = LogicalSolver.findNextHumanHint(BoardState(puzzle))
        assertNotNull(hint)
        assertEquals(DeductionRule.MANDATORY_BRIDGE, hint!!.rule)
        assertTrue("Recommended count must be >= 1", hint.recommendedCount >= 1)
    }

    @Test
    fun isolationAvoidance_forbidsClosingOneOneSubgraph() {
        // 0(0,0,deg=1)    1(2,0,deg=1)
        //     |               |
        // 2(0,2,deg=2) -- 3(2,2,deg=2)
        // Every island has 2 neighbors; only ISOLATION_AVOIDANCE prevents (0,1)=1 (which
        // would isolate {0,1}) and prevents (2,3)=2 (which would isolate {2,3}).
        val islands = listOf(
            Island(0, 0, 0, 1),
            Island(1, 2, 0, 1),
            Island(2, 0, 2, 2),
            Island(3, 2, 2, 2)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 0,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 1
        )
        val puzzle = buildPuzzle("isolation-1-1", 3, 3, islands, solution)

        val result = LogicalSolver.solvePureLogic(puzzle)
        assertTrue("1-1 isolation puzzle must solve purely", result.solved)
        assertEquals(0, result.solution[EdgeKey.of(0, 1)] ?: 0)
        assertEquals(1, result.solution[EdgeKey.of(0, 2)])
        assertEquals(1, result.solution[EdgeKey.of(1, 3)])
        assertEquals(1, result.solution[EdgeKey.of(2, 3)])
        assertTrue(
            "Expected ISOLATION_AVOIDANCE in rulesUsed, got ${result.rulesUsed}",
            DeductionRule.ISOLATION_AVOIDANCE in result.rulesUsed
        )
    }

    @Test
    fun connectivityExit_forcesSoleExitBridgeFromPartiallyBuiltCluster() {
        // Two 2x2 subgraphs linked by a single bridge (3,4):
        // Left:  0(0,0,3), 1(2,0,3), 2(0,2,3), 3(2,2,4)
        // Right: 4(4,2,4), 5(6,2,3), 6(4,4,3), 7(6,4,3)
        // When each 2x2 already has single bridges around its perimeter, every island
        // still has >=2 open edges (no single-neighbor, saturation, mandatory, or isolation),
        // so CONNECTIVITY_EXIT is the sole deduction forcing (3,4) >= 1.
        val islands = listOf(
            Island(0, 0, 0, 3),
            Island(1, 2, 0, 3),
            Island(2, 0, 2, 3),
            Island(3, 2, 2, 4),
            Island(4, 4, 2, 4),
            Island(5, 6, 2, 3),
            Island(6, 4, 4, 3),
            Island(7, 6, 4, 3)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 2,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 2,
            EdgeKey.of(3, 4) to 1,
            EdgeKey.of(4, 5) to 2,
            EdgeKey.of(4, 6) to 1,
            EdgeKey.of(5, 7) to 1,
            EdgeKey.of(6, 7) to 2
        )
        val puzzle = buildPuzzle("connectivity-exit", 7, 5, islands, solution)

        val partialBridges = mapOf(
            EdgeKey.of(0, 1) to 1,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 1,
            EdgeKey.of(4, 5) to 1,
            EdgeKey.of(4, 6) to 1,
            EdgeKey.of(5, 7) to 1,
            EdgeKey.of(6, 7) to 1
        )
        val state = BoardState(puzzle = puzzle, bridges = partialBridges)
        val hint = LogicalSolver.findNextHumanHint(state)

        assertNotNull("Expected a connectivity-exit hint", hint)
        assertEquals(DeductionRule.CONNECTIVITY_EXIT, hint!!.rule)
        assertEquals(EdgeKey.of(3, 4), hint.targetEdge)
        assertEquals(1, hint.recommendedCount)
    }

    @Test
    fun mistakeDetection_detectsOverLimitWrongBridgeAndIsolatedCluster() {
        // 0(0,0,deg=1)    1(2,0,deg=1)
        //     |               |
        // 2(0,2,deg=2) -- 3(2,2,deg=2)
        val islands = listOf(
            Island(0, 0, 0, 1),
            Island(1, 2, 0, 1),
            Island(2, 0, 2, 2),
            Island(3, 2, 2, 2)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 0,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 1
        )
        val puzzle = buildPuzzle("mistakes", 3, 3, islands, solution)

        // 1. MISTAKE_OVER_LIMIT: island 0 (deg=1) given 2 bridges on (0,2)
        val overLimitState = BoardState(puzzle, mapOf(EdgeKey.of(0, 2) to 2))
        val overHint = LogicalSolver.findNextHumanHint(overLimitState)
        assertNotNull(overHint)
        assertEquals(DeductionRule.MISTAKE_OVER_LIMIT, overHint!!.rule)
        assertEquals(0, overHint.primaryIslandId)

        // 2. MISTAKE_WRONG_BRIDGE: bridge exceeds solution count without over-connecting or isolating
        // Build a 4-island square with higher degrees so placing a wrong single bridge doesn't isolate.
        val wrongIslands = listOf(
            Island(0, 0, 0, 2),
            Island(1, 2, 0, 2),
            Island(2, 0, 2, 2),
            Island(3, 2, 2, 2)
        )
        val wrongSolution = mapOf(
            EdgeKey.of(0, 1) to 0,
            EdgeKey.of(0, 2) to 2,
            EdgeKey.of(1, 3) to 2,
            EdgeKey.of(2, 3) to 0
        )
        // Actually make it connected! 0(2)--2(3)--3(3)--1(2), edge (0,1)=0 in solution
        val wrongIslandsConnected = listOf(
            Island(0, 0, 0, 2),
            Island(1, 2, 0, 2),
            Island(2, 0, 2, 3),
            Island(3, 2, 2, 3)
        )
        val wrongSolutionConnected = mapOf(
            EdgeKey.of(0, 1) to 0,
            EdgeKey.of(0, 2) to 2,
            EdgeKey.of(1, 3) to 2,
            EdgeKey.of(2, 3) to 1
        )
        val wrongPuzzle = buildPuzzle("wrong-bridge", 3, 3, wrongIslandsConnected, wrongSolutionConnected)
        val wrongBridgeState = BoardState(wrongPuzzle, mapOf(EdgeKey.of(0, 1) to 1))
        val wrongHint = LogicalSolver.findNextHumanHint(wrongBridgeState)
        assertNotNull(wrongHint)
        assertEquals(DeductionRule.MISTAKE_WRONG_BRIDGE, wrongHint!!.rule)
        assertEquals(EdgeKey.of(0, 1), wrongHint.targetEdge)
        assertEquals(0, wrongHint.recommendedCount)

        // 3. MISTAKE_ISOLATED_CLUSTER: player closes {0,1} (both deg=1 satisfied, size 2 < 4)
        val isolatedState = BoardState(puzzle, mapOf(EdgeKey.of(0, 1) to 1))
        val isoHint = LogicalSolver.findNextHumanHint(isolatedState)
        assertNotNull(isoHint)
        assertTrue(
            "Expected MISTAKE_ISOLATED_CLUSTER (or wrong-bridge if checked earlier, must flag mistake), got ${isoHint!!.rule}",
            isoHint.rule == DeductionRule.MISTAKE_ISOLATED_CLUSTER
        )
    }

    @Test
    fun findNextHumanHint_producesValidActionableStepsOnPartiallySolvedBoards() {
        val puzzle = PuzzleGenerator.generate(Difficulty.CALM, 4242L)
        var state = BoardState(puzzle)
        var steps = 0
        val maxSteps = puzzle.validEdges.size * 3 + 20

        while (!state.isSolved() && steps < maxSteps) {
            val hint = LogicalSolver.findNextHumanHint(state)
            assertNotNull("Unsolved board must produce a valid hint at step $steps", hint)
            val edge = hint!!.targetEdge
            assertNotNull("Hint must identify a target edge", edge)
            assertTrue("Hint edge must be a valid puzzle edge", edge in puzzle.validEdges)
            assertTrue("Recommended count must be in 0..2", hint.recommendedCount in 0..2)
            assertTrue(
                "Hint must not report a mistake when following hints cleanly: got ${hint.rule}",
                hint.rule != DeductionRule.MISTAKE_OVER_LIMIT &&
                    hint.rule != DeductionRule.MISTAKE_WRONG_BRIDGE &&
                    hint.rule != DeductionRule.MISTAKE_ISOLATED_CLUSTER
            )
            assertTrue(
                "Hint must advance state (recommended=${hint.recommendedCount}, current=${state.countOn(edge!!)})",
                hint.recommendedCount != state.countOn(edge)
            )
            val next = state.setBridge(edge, hint.recommendedCount)
            assertNotNull("Applying hint must not be blocked by crossings", next)
            state = next!!
            steps++
        }

        assertTrue("Following human hints sequentially must solve the puzzle", state.isSolved())
        assertNull("Solved board must return null hint", LogicalSolver.findNextHumanHint(state))
    }
}
