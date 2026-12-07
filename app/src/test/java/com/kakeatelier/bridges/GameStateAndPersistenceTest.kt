package com.kakeatelier.bridges

import com.kakeatelier.bridges.audio.TactileAudioEngine
import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.Island
import com.kakeatelier.bridges.engine.Puzzle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStateAndPersistenceTest {

    private fun sampleCrossingPuzzle(): Puzzle {
        // Horizontal (0,1) crosses vertical (4,5)
        val islands = listOf(
            Island(0, 0, 1, 2),
            Island(1, 2, 1, 1),
            Island(2, 0, 3, 2),
            Island(3, 2, 3, 1),
            Island(4, 1, 0, 1),
            Island(5, 1, 2, 1)
        )
        val validEdges = listOf(
            EdgeKey.of(0, 1),
            EdgeKey.of(0, 2),
            EdgeKey.of(1, 3),
            EdgeKey.of(2, 3),
            EdgeKey.of(4, 5)
        )
        return Puzzle(
            id = "crossing-test",
            seed = 7L,
            difficulty = Difficulty.ZEN,
            cols = 3,
            rows = 4,
            islands = islands,
            validEdges = validEdges,
            solution = emptyMap()
        )
    }

    private fun simpleSquarePuzzle(): Puzzle {
        // 0(0,0,deg=2) -- 1(2,0,deg=2)
        //     |               |
        // 2(0,2,deg=2) -- 3(2,2,deg=2)
        val islands = listOf(
            Island(0, 0, 0, 2),
            Island(1, 2, 0, 2),
            Island(2, 0, 2, 2),
            Island(3, 2, 2, 2)
        )
        val validEdges = listOf(
            EdgeKey.of(0, 1),
            EdgeKey.of(0, 2),
            EdgeKey.of(1, 3),
            EdgeKey.of(2, 3)
        )
        val solution = mapOf(
            EdgeKey.of(0, 1) to 1,
            EdgeKey.of(0, 2) to 1,
            EdgeKey.of(1, 3) to 1,
            EdgeKey.of(2, 3) to 1
        )
        return Puzzle(
            id = "square-test",
            seed = 9L,
            difficulty = Difficulty.ZEN,
            cols = 3,
            rows = 3,
            islands = islands,
            validEdges = validEdges,
            solution = solution
        )
    }

    @Test
    fun toggleBridge_cyclesZeroOneTwoZeroAndTracksDegrees() {
        val puzzle = simpleSquarePuzzle()
        val edge = EdgeKey.of(0, 1)
        var state = BoardState(puzzle)

        assertEquals(0, state.countOn(edge))
        assertEquals(0, state.currentDegree(0))
        assertFalse(state.isIslandSatisfied(0))
        assertFalse(state.isIslandOverConnected(0))

        // 0 -> 1
        state = state.toggleBridge(edge)!!
        assertEquals(1, state.countOn(edge))
        assertEquals(1, state.currentDegree(0))
        assertEquals(1, state.currentDegree(1))
        assertFalse(state.isIslandSatisfied(0))

        // 1 -> 2
        state = state.toggleBridge(edge)!!
        assertEquals(2, state.countOn(edge))
        assertEquals(2, state.currentDegree(0))
        assertTrue(state.isIslandSatisfied(0))
        assertFalse(state.isIslandOverConnected(0))

        // Add another bridge on (0,2) to check over-connected detection
        val overState = state.toggleBridge(EdgeKey.of(0, 2))!!
        assertEquals(3, overState.currentDegree(0))
        assertTrue(overState.isIslandOverConnected(0))
        assertFalse(overState.isIslandSatisfied(0))

        // 2 -> 0
        state = state.toggleBridge(edge)!!
        assertEquals(0, state.countOn(edge))
        assertEquals(0, state.currentDegree(0))
        assertFalse(state.bridges.containsKey(edge))
    }

    @Test
    fun crossingBlock_toggleAndSetBridgeReturnNullWhenBlocked() {
        val puzzle = sampleCrossingPuzzle()
        val horiz = EdgeKey.of(0, 1)
        val vert = EdgeKey.of(4, 5)

        val empty = BoardState(puzzle)
        assertFalse(empty.wouldCrossExisting(horiz))
        assertFalse(empty.wouldCrossExisting(vert))

        val withHoriz = empty.toggleBridge(horiz)!!
        assertTrue("Vertical edge must detect crossing with horizontal bridge", withHoriz.wouldCrossExisting(vert))
        assertNull("toggleBridge must return null when blocked by crossing", withHoriz.toggleBridge(vert))
        assertNull("setBridge(1) must return null when blocked by crossing", withHoriz.setBridge(vert, 1))
        assertNull("setBridge(2) must return null when blocked by crossing", withHoriz.setBridge(vert, 2))

        // Clearing the horizontal edge unblocks the vertical edge
        val cleared = withHoriz.setBridge(horiz, 0)!!
        assertFalse(cleared.wouldCrossExisting(vert))
        assertNotNull("Vertical edge should succeed after crossing bridge removed", cleared.toggleBridge(vert))
    }

    @Test
    fun undoAndReset_preserveHistoryAndAllowReversibleReset() {
        val puzzle = simpleSquarePuzzle()
        val e01 = EdgeKey.of(0, 1)
        val e02 = EdgeKey.of(0, 2)

        val s0 = BoardState(puzzle)
        assertEquals(s0, s0.undo())

        val s1 = s0.toggleBridge(e01)!!
        val s2 = s1.toggleBridge(e01)!!
        val s3 = s2.toggleBridge(e02)!!

        assertEquals(2, s3.countOn(e01))
        assertEquals(1, s3.countOn(e02))
        assertEquals(3, s3.moveHistory.size)

        val u1 = s3.undo()
        assertEquals(2, u1.countOn(e01))
        assertEquals(0, u1.countOn(e02))

        val u2 = u1.undo()
        assertEquals(1, u2.countOn(e01))

        val u3 = u2.undo()
        assertEquals(0, u3.countOn(e01))
        assertTrue(u3.bridges.isEmpty())

        // Reset clears all bridges and can even be undone
        val afterReset = s3.reset()
        assertTrue("reset() must remove all bridges", afterReset.bridges.isEmpty())
        val undoneReset = afterReset.undo()
        assertEquals(2, undoneReset.countOn(e01))
        assertEquals(1, undoneReset.countOn(e02))
    }

    @Test
    fun connectedComponentAndIsSolved_requiresBothDegreesAndSingleComponent() {
        val puzzle = simpleSquarePuzzle()
        val e01 = EdgeKey.of(0, 1)
        val e02 = EdgeKey.of(0, 2)
        val e13 = EdgeKey.of(1, 3)
        val e23 = EdgeKey.of(2, 3)

        val empty = BoardState(puzzle)
        assertEquals(setOf(0), empty.connectedComponentOf(0))
        assertFalse(empty.isAllConnected())
        assertFalse(empty.isSolved())

        // Disconnected but EVERY island satisfied (0==1 and 2==3 -> two components of size 2)
        val disconnectedSatisfied = BoardState(
            puzzle = puzzle,
            bridges = mapOf(e01 to 2, e23 to 2)
        )
        assertEquals(setOf(0, 1), disconnectedSatisfied.connectedComponentOf(0))
        assertEquals(setOf(2, 3), disconnectedSatisfied.connectedComponentOf(2))
        assertTrue(puzzle.islands.all { disconnectedSatisfied.isIslandSatisfied(it.id) })
        assertFalse("Two disconnected components must NOT be all connected", disconnectedSatisfied.isAllConnected())
        assertFalse("Two disconnected components must NOT be solved", disconnectedSatisfied.isSolved())

        // Connected spanning tree but unsatisfied degrees
        val connectedUnsatisfied = BoardState(
            puzzle = puzzle,
            bridges = mapOf(e01 to 1, e02 to 1, e13 to 1)
        )
        assertEquals(setOf(0, 1, 2, 3), connectedUnsatisfied.connectedComponentOf(0))
        assertTrue(connectedUnsatisfied.isAllConnected())
        assertFalse("Connected board with unsatisfied islands must NOT be solved", connectedUnsatisfied.isSolved())

        // Both all satisfied AND all connected -> SOLVED
        val solved = BoardState(
            puzzle = puzzle,
            bridges = mapOf(e01 to 1, e02 to 1, e13 to 1, e23 to 1)
        )
        assertTrue(solved.isAllConnected())
        assertTrue(solved.isSolved())
    }

    @Test
    fun dailySeed_calendarMathLeapYearsDifficultyRotationAndSeeds() {
        // Formatting
        assertEquals("2028-02-29", DailySeed.dateKey(2028, 2, 29))
        assertEquals("2026-01-05", DailySeed.dateKey(2026, 1, 5))
        assertEquals("2026-12-31", DailySeed.dateKey(2026, 12, 31))

        val today = DailySeed.todayDateKey()
        assertTrue(
            "todayDateKey must match YYYY-MM-DD, got '$today'",
            Regex("""^\d{4}-\d{2}-\d{2}$""").matches(today)
        )

        // daysInMonth leap year & century rules
        assertEquals(29, DailySeed.daysInMonth(2028, 2))
        assertEquals(29, DailySeed.daysInMonth(2000, 2))
        assertEquals(28, DailySeed.daysInMonth(2026, 2))
        assertEquals(28, DailySeed.daysInMonth(1900, 2))
        assertEquals(28, DailySeed.daysInMonth(2100, 2))
        assertEquals(31, DailySeed.daysInMonth(2026, 1))
        assertEquals(30, DailySeed.daysInMonth(2026, 4))
        assertEquals(31, DailySeed.daysInMonth(2026, 12))

        // previousDateKey rollovers (leap day, non-leap Feb, year rollover)
        assertEquals("2028-02-29", DailySeed.previousDateKey("2028-03-01"))
        assertEquals("2026-02-28", DailySeed.previousDateKey("2026-03-01"))
        assertEquals("2027-12-31", DailySeed.previousDateKey("2028-01-01"))
        assertEquals("2026-04-30", DailySeed.previousDateKey("2026-05-01"))

        // Seed determinism & uniqueness
        val sLeap = DailySeed.seedForDate(2028, 2, 29)
        assertEquals(sLeap, DailySeed.seedForDateKey("2028-02-29"))
        assertEquals(sLeap, DailySeed.seedForDate(2028, 2, 29))
        assertNotEquals(sLeap, DailySeed.seedForDate(2028, 2, 28))
        assertNotEquals(sLeap, DailySeed.seedForDate(2028, 3, 1))

        // Exact weekday difficulty schedule: 2026-06-01 is Monday .. 2026-06-07 is Sunday
        assertEquals(Difficulty.ZEN, DailySeed.difficultyForDate(2026, 6, 1))    // Mon
        assertEquals(Difficulty.CALM, DailySeed.difficultyForDate(2026, 6, 2))   // Tue
        assertEquals(Difficulty.CRAFT, DailySeed.difficultyForDate(2026, 6, 3))  // Wed
        assertEquals(Difficulty.CRAFT, DailySeed.difficultyForDate(2026, 6, 4))  // Thu
        assertEquals(Difficulty.DEEP, DailySeed.difficultyForDate(2026, 6, 5))   // Fri
        assertEquals(Difficulty.DEEP, DailySeed.difficultyForDate(2026, 6, 6))   // Sat
        assertEquals(Difficulty.MASTER, DailySeed.difficultyForDate(2026, 6, 7)) // Sun
    }

    @Test
    fun dailyStreak_handlesTodayYesterdayGraceLeapYearYearRolloverAndGaps() {
        // Empty set
        assertEquals(0, DailySeed.computeDailyStreak(emptySet(), "2028-03-01"))

        // Only today
        assertEquals(1, DailySeed.computeDailyStreak(setOf("2028-03-01"), "2028-03-01"))

        // Yesterday completed, today not yet played -> grace streak continues!
        assertEquals(
            3,
            DailySeed.computeDailyStreak(
                setOf("2028-02-27", "2028-02-28", "2028-02-29"),
                todayKey = "2028-03-01"
            )
        )

        // Across leap day Feb 29, 2028 including today
        assertEquals(
            4,
            DailySeed.computeDailyStreak(
                setOf("2028-02-27", "2028-02-28", "2028-02-29", "2028-03-01"),
                todayKey = "2028-03-01"
            )
        )

        // Across year boundary 2027 -> 2028
        assertEquals(
            3,
            DailySeed.computeDailyStreak(
                setOf("2027-12-30", "2027-12-31", "2028-01-01"),
                todayKey = "2028-01-01"
            )
        )

        // Broken streak: gap on 2028-02-28 stops counting older dates
        assertEquals(
            2,
            DailySeed.computeDailyStreak(
                setOf("2028-02-25", "2028-02-26", "2028-02-27", "2028-02-29", "2028-03-01"),
                todayKey = "2028-03-01"
            )
        )

        // Two-day gap before today -> streak is 0
        assertEquals(
            0,
            DailySeed.computeDailyStreak(
                setOf("2028-02-27", "2028-02-28"),
                todayKey = "2028-03-02"
            )
        )

        // Malformed todayKey fails gracefully with 0
        assertEquals(0, DailySeed.computeDailyStreak(setOf("2028-03-01"), "invalid-date"))
    }

    @Test
    fun tactileAudioEngine_headlessJvmSafetyNeverThrows() {
        val audio = TactileAudioEngine()
        audio.playBridgeSingle()
        audio.playBridgeDouble()
        audio.playBridgeErase()
        audio.playIslandSatisfied()
        audio.playErrorTap()
        audio.playHintChime()
        audio.playVictoryStamp()
        audio.release()
        // Calling after release is also safe
        audio.playBridgeSingle()
        audio.release()
    }
}
