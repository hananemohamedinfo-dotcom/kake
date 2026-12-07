package com.kakeatelier.bridges

import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.LogicalSolver
import com.kakeatelier.bridges.engine.Puzzle
import com.kakeatelier.bridges.engine.PuzzleGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class PuzzleGeneratorStressTest {

    private fun verifyPuzzleInvariants(puzzle: Puzzle, label: String) {
        assertEquals("$label: cols must match difficulty", puzzle.difficulty.cols, puzzle.cols)
        assertEquals("$label: rows must match difficulty", puzzle.difficulty.rows, puzzle.rows)
        assertTrue("$label: must have at least 4 islands", puzzle.islands.size >= 4)

        // Unique coordinates within bounds and valid degrees
        val coords = HashSet<Pair<Int, Int>>()
        val islandById = HashMap<Int, Pair<Int, Int>>()
        for (island in puzzle.islands) {
            assertTrue("$label: col out of bounds ${island.col}", island.col in 0 until puzzle.cols)
            assertTrue("$label: row out of bounds ${island.row}", island.row in 0 until puzzle.rows)
            assertTrue("$label: degree out of 1..8 (${island.targetDegree})", island.targetDegree in 1..8)
            assertTrue("$label: duplicate island coords (${island.col},${island.row})", coords.add(island.col to island.row))
            islandById[island.id] = island.col to island.row
        }

        // All active solution bridges are valid edges with count in 1..2
        val activeSolution = puzzle.solution.filterValues { it > 0 }
        val validEdgeSet = puzzle.validEdges.toSet()
        for ((edge, count) in puzzle.solution) {
            assertTrue("$label: solution bridge count must be in 0..2, was $count", count in 0..2)
            if (count > 0) {
                assertTrue("$label: active solution edge $edge must be in validEdges", edge in validEdgeSet)
            }
        }

        // Solution matches every island's targetDegree
        val degreeMap = HashMap<Int, Int>()
        for ((edge, count) in activeSolution) {
            degreeMap[edge.a] = (degreeMap[edge.a] ?: 0) + count
            degreeMap[edge.b] = (degreeMap[edge.b] ?: 0) + count
        }
        for (island in puzzle.islands) {
            assertEquals(
                "$label: island ${island.id} targetDegree mismatch in puzzle.solution",
                island.targetDegree,
                degreeMap[island.id] ?: 0
            )
        }

        // Independent BFS: 100% single connected component
        val adj = HashMap<Int, MutableList<Int>>()
        for (island in puzzle.islands) adj[island.id] = mutableListOf()
        for ((edge, _) in activeSolution) {
            adj[edge.a]?.add(edge.b)
            adj[edge.b]?.add(edge.a)
        }
        val visited = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        val startId = puzzle.islands.first().id
        visited.add(startId)
        queue.add(startId)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            for (v in adj[u].orEmpty()) {
                if (visited.add(v)) queue.add(v)
            }
        }
        assertEquals("$label: solution must form 100% single connected component", puzzle.islands.size, visited.size)

        // Independent BoardState verification
        val solvedBoard = BoardState(puzzle = puzzle, bridges = activeSolution)
        assertTrue("$label: BoardState.isAllConnected() must be true", solvedBoard.isAllConnected())
        assertTrue("$label: BoardState.isSolved() must be true", solvedBoard.isSolved())

        // Zero crossing bridges (both via LogicalSolver.edgesCross and independent geometric check)
        val activeEdges = activeSolution.keys.toList()
        for (i in activeEdges.indices) {
            for (j in i + 1 until activeEdges.size) {
                val e1 = activeEdges[i]
                val e2 = activeEdges[j]
                assertFalse(
                    "$label: crossing bridges detected between $e1 and $e2",
                    LogicalSolver.edgesCross(puzzle, e1, e2)
                )
                assertFalse(
                    "$label: geometric crossing detected between $e1 and $e2",
                    segmentsCrossStrict(islandById, e1, e2)
                )
            }
        }

        // Pure-logic zero-guess solver verification gate
        val solveResult = LogicalSolver.solvePureLogic(puzzle)
        assertTrue("$label: LogicalSolver.solvePureLogic MUST solve without guessing", solveResult.solved)
        val solvedActive = solveResult.solution.filterValues { it > 0 }
        assertEquals("$label: solver solution must match puzzle.solution", activeSolution, solvedActive)
    }

    private fun segmentsCrossStrict(
        coords: Map<Int, Pair<Int, Int>>,
        e1: EdgeKey,
        e2: EdgeKey
    ): Boolean {
        if (e1.a == e2.a || e1.a == e2.b || e1.b == e2.a || e1.b == e2.b) return false
        val (x1, y1) = coords.getValue(e1.a)
        val (x2, y2) = coords.getValue(e1.b)
        val (x3, y3) = coords.getValue(e2.a)
        val (x4, y4) = coords.getValue(e2.b)
        val e1Horiz = y1 == y2
        val e2Horiz = y3 == y4
        if (e1Horiz == e2Horiz) return false
        return if (e1Horiz) {
            val minX = minOf(x1, x2)
            val maxX = maxOf(x1, x2)
            val minY = minOf(y3, y4)
            val maxY = maxOf(y3, y4)
            x3 in (minX + 1) until maxX && y1 in (minY + 1) until maxY
        } else {
            val minX = minOf(x3, x4)
            val maxX = maxOf(x3, x4)
            val minY = minOf(y1, y2)
            val maxY = maxOf(y1, y2)
            x1 in (minX + 1) until maxX && y3 in (minY + 1) until maxY
        }
    }

    @Test
    fun stressTest_100PuzzlesAcrossAllFiveDifficulties_pureLogicDeterministicAndFast() {
        val perDifficulty = 20
        val report = StringBuilder()

        for (difficulty in Difficulty.values()) {
            var totalMs = 0L
            var maxMs = 0L
            for (idx in 0 until perDifficulty) {
                val seed = 10_000L * (difficulty.ordinal + 1) + idx * 7919L + 17L
                val startNs = System.nanoTime()
                val puzzle = PuzzleGenerator.generate(difficulty, seed)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                totalMs += elapsedMs
                if (elapsedMs > maxMs) maxMs = elapsedMs

                verifyPuzzleInvariants(puzzle, "${difficulty.name}#seed=$seed")

                // Determinism check
                val repeat = PuzzleGenerator.generate(difficulty, seed)
                assertEquals("${difficulty.name}#seed=$seed must be deterministic", puzzle, repeat)
            }
            val avgMs = totalMs.toDouble() / perDifficulty
            report.appendLine("${difficulty.name}: $perDifficulty/$perDifficulty passed | avg=${"%.1f".format(avgMs)}ms | max=${maxMs}ms")
            assertTrue(
                "${difficulty.name} average generation too slow: ${avgMs}ms",
                avgMs < 1500.0
            )
            assertTrue(
                "${difficulty.name} single puzzle generation too slow: ${maxMs}ms",
                maxMs < 5000L
            )
        }
        println("PuzzleGeneratorStressTest (100 puzzles):\n$report")
    }

    @Test
    fun stressTest_60ConsecutiveDailyPuzzlesAcrossYearsMonthsAndLeapDay2028() {
        // 62 consecutive days from 2027-12-30 through 2028-02-29 (spans 2027->2028, Dec/Jan/Feb, includes Feb 29, 2028!)
        // Plus March 1, 2028 -> 63 consecutive days covering 4 months across 2 years including leap day.
        val cal = Calendar.getInstance().apply {
            clear()
            set(2027, Calendar.DECEMBER, 30)
        }
        var seenLeapDay = false
        val seenDateKeys = HashSet<String>()
        val seenSeeds = HashSet<Long>()
        var totalMs = 0L
        var maxMs = 0L

        val totalDays = 63
        for (i in 0 until totalDays) {
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            val expectedKey = DailySeed.dateKey(year, month, day)

            if (expectedKey == "2028-02-29") {
                seenLeapDay = true
            }
            assertTrue("Duplicate date key in consecutive sequence: $expectedKey", seenDateKeys.add(expectedKey))

            val startNs = System.nanoTime()
            val puzzle = PuzzleGenerator.generateDaily(year, month, day)
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            totalMs += elapsedMs
            if (elapsedMs > maxMs) maxMs = elapsedMs

            assertEquals("dailyDateKey mismatch for $expectedKey", expectedKey, puzzle.dailyDateKey)
            assertEquals("difficulty mismatch for $expectedKey", DailySeed.difficultyForDate(year, month, day), puzzle.difficulty)
            assertTrue("Daily seeds must be unique across consecutive days ($expectedKey)", seenSeeds.add(puzzle.seed))

            verifyPuzzleInvariants(puzzle, "Daily#$expectedKey")

            // Determinism between generateDaily(y,m,d) and generateDailyForDateKey(key)
            val byKey = PuzzleGenerator.generateDailyForDateKey(expectedKey)
            assertEquals("generateDaily vs generateDailyForDateKey mismatch for $expectedKey", puzzle, byKey)

            cal.add(Calendar.DAY_OF_MONTH, 1)
        }

        assertTrue("Leap day 2028-02-29 MUST be tested in the daily sequence", seenLeapDay)
        val avgMs = totalMs.toDouble() / totalDays
        println("Daily stress test ($totalDays consecutive days incl. 2028-02-29): avg=${"%.1f".format(avgMs)}ms | max=${maxMs}ms")
        assertTrue("Daily puzzle average generation too slow: ${avgMs}ms", avgMs < 1500.0)
    }
}
