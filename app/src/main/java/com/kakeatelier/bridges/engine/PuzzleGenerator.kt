package com.kakeatelier.bridges.engine

object PuzzleGenerator {

    private const val CELL_EMPTY = 0
    private const val CELL_ISLAND = 1
    private const val CELL_BRIDGE = 2

    private const val MAX_ATTEMPTS = 80
    private const val MAX_REPAIR_ROUNDS = 20
    private const val GEN_SALT = 0x50555A5A4C454701L

    fun generate(
        difficulty: Difficulty,
        seed: Long,
        id: String? = null,
        dailyDateKey: String? = null
    ): Puzzle {
        val puzzleId = id ?: if (dailyDateKey != null) {
            "daily-$dailyDateKey"
        } else {
            "${difficulty.id}-${java.lang.Long.toHexString(seed)}"
        }

        val minIslands = minIslandCount(difficulty)
        var bestAcceptable: Puzzle? = null

        for (attempt in 0 until MAX_ATTEMPTS) {
            val attemptSeed = SplitMix64.mix64(
                seed xor (attempt.toLong() * -0x61c8864680b583ebL) xor (difficulty.ordinal.toLong() shl 48) xor GEN_SALT
            )
            val rng = SplitMix64(attemptSeed)

            val candidate = buildCandidate(
                difficulty = difficulty,
                seed = seed,
                puzzleId = puzzleId,
                dailyDateKey = dailyDateKey,
                minIslands = if (attempt < 40) minIslands else (minIslands - 2).coerceAtLeast(6),
                rng = rng
            ) ?: continue

            val repaired = verifyOrRepair(candidate, rng) ?: continue
            if (!isStrictlyValid(repaired)) continue

            val solveResult = LogicalSolver.solvePureLogic(repaired)
            if (!solveResult.solved || solveResult.solution != repaired.solution) continue

            if (meetsQualityBar(repaired, solveResult, difficulty, attempt)) {
                return repaired
            }
            if (bestAcceptable == null) {
                bestAcceptable = repaired
            }
        }

        if (bestAcceptable != null) {
            return bestAcceptable
        }

        return buildDeterministicFallback(difficulty, seed, puzzleId, dailyDateKey)
    }

    fun generateDaily(year: Int, month: Int, day: Int): Puzzle {
        val key = DailySeed.dateKey(year, month, day)
        val difficulty = DailySeed.difficultyForDate(year, month, day)
        val seed = DailySeed.seedForDate(year, month, day)
        return generate(
            difficulty = difficulty,
            seed = seed,
            id = "daily-$key",
            dailyDateKey = key
        )
    }

    fun generateDailyForDateKey(dateKey: String): Puzzle {
        val (year, month, day) = DailySeed.parseDateKey(dateKey)
        return generateDaily(year, month, day)
    }

    private fun minIslandCount(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.ZEN -> 8
        Difficulty.CALM -> 13
        Difficulty.CRAFT -> 20
        Difficulty.DEEP -> 27
        Difficulty.MASTER -> 35
    }

    private fun extraCycleRatio(difficulty: Difficulty): Double = when (difficulty) {
        Difficulty.ZEN -> 0.22
        Difficulty.CALM -> 0.26
        Difficulty.CRAFT -> 0.30
        Difficulty.DEEP -> 0.32
        Difficulty.MASTER -> 0.34
    }

    private data class TempNode(
        val col: Int,
        val row: Int,
        var treeDegree: Int = 0
    )

    private fun buildCandidate(
        difficulty: Difficulty,
        seed: Long,
        puzzleId: String,
        dailyDateKey: String?,
        minIslands: Int,
        rng: SplitMix64
    ): Puzzle? {
        val cols = difficulty.cols
        val rows = difficulty.rows
        val targetIslands = difficulty.targetIslands
        val grid = IntArray(rows * cols)
        val nodes = ArrayList<TempNode>(targetIslands)
        val rawEdges = LinkedHashMap<Pair<Int, Int>, Int>()

        fun idx(c: Int, r: Int): Int = r * cols + c

        fun canPlaceIsland(c: Int, r: Int): Boolean {
            if (c !in 0 until cols || r !in 0 until rows) return false
            if (grid[idx(c, r)] != CELL_EMPTY) return false
            if (c > 0 && grid[idx(c - 1, r)] == CELL_ISLAND) return false
            if (c + 1 < cols && grid[idx(c + 1, r)] == CELL_ISLAND) return false
            if (r > 0 && grid[idx(c, r - 1)] == CELL_ISLAND) return false
            if (r + 1 < rows && grid[idx(c, r + 1)] == CELL_ISLAND) return false
            return true
        }

        // Seed starting island near board center
        val startC = rng.nextInt(cols / 4, ((3 * cols) / 4 + 1).coerceAtMost(cols))
        val startR = rng.nextInt(rows / 4, ((3 * rows) / 4 + 1).coerceAtMost(rows))
        grid[idx(startC, startR)] = CELL_ISLAND
        nodes.add(TempNode(startC, startR))

        val dirs = mutableListOf(
            1 to 0,
            -1 to 0,
            0 to 1,
            0 to -1
        )
        val maxSpan = minOf(5, maxOf(cols, rows) - 1)
        val maxFailures = targetIslands * 10
        var failures = 0

        while (nodes.size < targetIslands && failures < maxFailures) {
            // Bias slightly toward nodes with lower tree degree for balanced branching
            val anchorIdx = if (rng.nextInt(100) < 72) {
                val lowDegIndices = ArrayList<Int>(nodes.size)
                for (i in nodes.indices) {
                    if (nodes[i].treeDegree < 3) lowDegIndices.add(i)
                }
                if (lowDegIndices.isNotEmpty()) {
                    lowDegIndices[rng.nextInt(lowDegIndices.size)]
                } else {
                    rng.nextInt(nodes.size)
                }
            } else {
                rng.nextInt(nodes.size)
            }

            val anchor = nodes[anchorIdx]
            rng.shuffle(dirs)
            var placedNew = false

            for ((dc, dr) in dirs) {
                val validDists = ArrayList<Int>(maxSpan)
                for (dist in 2..maxSpan) {
                    val prevC = anchor.col + (dist - 1) * dc
                    val prevR = anchor.row + (dist - 1) * dr
                    if (prevC !in 0 until cols || prevR !in 0 until rows) break
                    if (grid[idx(prevC, prevR)] != CELL_EMPTY) break

                    val nc = anchor.col + dist * dc
                    val nr = anchor.row + dist * dr
                    if (nc !in 0 until cols || nr !in 0 until rows) break
                    if (grid[idx(nc, nr)] != CELL_EMPTY) break

                    if (canPlaceIsland(nc, nr)) {
                        validDists.add(dist)
                    }
                }

                if (validDists.isNotEmpty()) {
                    val chosenDist = if (validDists.size > 1 && rng.nextInt(100) < 70) {
                        validDists[rng.nextInt(minOf(2, validDists.size))]
                    } else {
                        validDists[rng.nextInt(validDists.size)]
                    }

                    val nc = anchor.col + chosenDist * dc
                    val nr = anchor.row + chosenDist * dr
                    for (step in 1 until chosenDist) {
                        grid[idx(anchor.col + step * dc, anchor.row + step * dr)] = CELL_BRIDGE
                    }
                    grid[idx(nc, nr)] = CELL_ISLAND

                    val newIdx = nodes.size
                    nodes.add(TempNode(nc, nr, treeDegree = 1))
                    anchor.treeDegree++

                    val count = if (rng.nextInt(100) < 48) 2 else 1
                    val key = if (anchorIdx < newIdx) anchorIdx to newIdx else newIdx to anchorIdx
                    rawEdges[key] = count
                    placedNew = true
                    break
                }
            }

            if (placedNew) {
                failures = 0
            } else {
                failures++
            }
        }

        if (nodes.size < minIslands) return null

        // Sort nodes canonically by (row, col) and assign island IDs 0 until N
        val sortedOldIndices = nodes.indices.sortedWith(
            compareBy<Int> { nodes[it].row }.thenBy { nodes[it].col }
        )
        val oldToNew = IntArray(nodes.size)
        for (newId in sortedOldIndices.indices) {
            oldToNew[sortedOldIndices[newId]] = newId
        }

        val sortedCoords = Array(nodes.size) { newId ->
            val n = nodes[sortedOldIndices[newId]]
            n.col to n.row
        }

        val islandGrid = IntArray(rows * cols) { -1 }
        for (id in sortedCoords.indices) {
            val (c, r) = sortedCoords[id]
            islandGrid[idx(c, r)] = id
        }

        // Compute all orthogonal visible validEdges
        val validEdges = ArrayList<EdgeKey>()
        for (r in 0 until rows) {
            var prevId = -1
            for (c in 0 until cols) {
                val id = islandGrid[idx(c, r)]
                if (id != -1) {
                    if (prevId != -1) {
                        validEdges.add(EdgeKey.of(prevId, id))
                    }
                    prevId = id
                }
            }
        }
        for (c in 0 until cols) {
            var prevId = -1
            for (r in 0 until rows) {
                val id = islandGrid[idx(c, r)]
                if (id != -1) {
                    if (prevId != -1) {
                        validEdges.add(EdgeKey.of(prevId, id))
                    }
                    prevId = id
                }
            }
        }
        validEdges.sortWith(compareBy<EdgeKey> { it.a }.thenBy { it.b })

        // Remap spanning-tree solution edges to canonical IDs
        val solCounts = LinkedHashMap<EdgeKey, Int>(validEdges.size * 2)
        for (e in validEdges) solCounts[e] = 0
        val currentDegrees = IntArray(nodes.size)

        for ((rawPair, count) in rawEdges) {
            val edge = EdgeKey.of(oldToNew[rawPair.first], oldToNew[rawPair.second])
            if (edge in solCounts) {
                solCounts[edge] = count
                currentDegrees[edge.a] += count
                currentDegrees[edge.b] += count
            }
        }

        // Add controlled non-crossing cycle edges to enrich puzzle structure & avoid all-2 chains
        val extraCandidates = validEdges.filter { edge ->
            (solCounts[edge] ?: 0) == 0 && isClearSpan(edge, sortedCoords, grid, cols)
        }.toMutableList()
        rng.shuffle(extraCandidates)
        // Prioritize connecting low-degree endpoints first
        extraCandidates.sortBy { edge ->
            currentDegrees[edge.a] + currentDegrees[edge.b]
        }

        val targetExtra = (nodes.size * extraCycleRatio(difficulty)).toInt()
        var addedExtra = 0
        for (edge in extraCandidates) {
            if (addedExtra >= targetExtra) break
            if (!isClearSpan(edge, sortedCoords, grid, cols)) continue
            val count = if (rng.nextInt(100) < 45) 2 else 1
            markSpan(edge, sortedCoords, grid, cols)
            solCounts[edge] = count
            currentDegrees[edge.a] += count
            currentDegrees[edge.b] += count
            addedExtra++
        }

        val islands = List(nodes.size) { id ->
            val (c, r) = sortedCoords[id]
            Island(id = id, col = c, row = r, targetDegree = currentDegrees[id])
        }

        return Puzzle(
            id = puzzleId,
            seed = seed,
            difficulty = difficulty,
            cols = cols,
            rows = rows,
            islands = islands,
            validEdges = validEdges,
            solution = solCounts,
            dailyDateKey = dailyDateKey
        )
    }

    private fun isClearSpan(
        edge: EdgeKey,
        coords: Array<Pair<Int, Int>>,
        grid: IntArray,
        cols: Int
    ): Boolean {
        val (c1, r1) = coords[edge.a]
        val (c2, r2) = coords[edge.b]
        return if (r1 == r2) {
            val minC = minOf(c1, c2)
            val maxC = maxOf(c1, c2)
            for (c in (minC + 1) until maxC) {
                if (grid[r1 * cols + c] != CELL_EMPTY) return false
            }
            true
        } else if (c1 == c2) {
            val minR = minOf(r1, r2)
            val maxR = maxOf(r1, r2)
            for (r in (minR + 1) until maxR) {
                if (grid[r * cols + c1] != CELL_EMPTY) return false
            }
            true
        } else {
            false
        }
    }

    private fun markSpan(
        edge: EdgeKey,
        coords: Array<Pair<Int, Int>>,
        grid: IntArray,
        cols: Int
    ) {
        val (c1, r1) = coords[edge.a]
        val (c2, r2) = coords[edge.b]
        if (r1 == r2) {
            val minC = minOf(c1, c2)
            val maxC = maxOf(c1, c2)
            for (c in (minC + 1) until maxC) {
                grid[r1 * cols + c] = CELL_BRIDGE
            }
        } else if (c1 == c2) {
            val minR = minOf(r1, r2)
            val maxR = maxOf(r1, r2)
            for (r in (minR + 1) until maxR) {
                grid[r * cols + c1] = CELL_BRIDGE
            }
        }
    }

    /**
     * Verifies pure-logic solvability; if stuck on an ambiguous sub-pattern (e.g. alternating cycle),
     * performs targeted non-crossing, connectivity-preserving edge mutations to break symmetry cleanly.
     */
    private fun verifyOrRepair(initial: Puzzle, rng: SplitMix64): Puzzle? {
        var current = initial
        var diag = LogicalSolver.solveWithDiagnostics(current)
        if (diag.result.solved && diag.result.solution == current.solution) {
            return current
        }
        if (diag.contradiction) return null

        for (round in 0 until MAX_REPAIR_ROUNDS) {
            val unresolved = diag.unresolvedEdges.toMutableList()
            if (unresolved.isEmpty()) break
            rng.shuffle(unresolved)

            val currentUnresolvedCount = unresolved.size
            var bestNextPuzzle: Puzzle? = null
            var bestNextDiag: SolveDiagnostics? = null
            var bestUnresolvedCount = currentUnresolvedCount

            val probeLimit = minOf(8, unresolved.size)
            for (pIdx in 0 until probeLimit) {
                val edge = unresolved[pIdx]
                val oldVal = current.solution[edge] ?: 0
                val candidates = candidateNewValues(current, edge, oldVal)

                for (newVal in candidates) {
                    val mutated = mutateSolutionEdge(current, edge, newVal) ?: continue
                    val nextDiag = LogicalSolver.solveWithDiagnostics(mutated)
                    if (nextDiag.result.solved && nextDiag.result.solution == mutated.solution) {
                        return mutated
                    }
                    if (!nextDiag.contradiction && nextDiag.unresolvedEdges.size < bestUnresolvedCount) {
                        bestUnresolvedCount = nextDiag.unresolvedEdges.size
                        bestNextPuzzle = mutated
                        bestNextDiag = nextDiag
                    }
                }
            }

            if (bestNextPuzzle != null && bestNextDiag != null) {
                current = bestNextPuzzle
                diag = bestNextDiag
            } else {
                // One randomized non-crossing bump on an unresolved edge to escape plateaus
                val escapeEdge = unresolved[0]
                val oldVal = current.solution[escapeEdge] ?: 0
                val alt = candidateNewValues(current, escapeEdge, oldVal).firstOrNull() ?: break
                val escaped = mutateSolutionEdge(current, escapeEdge, alt) ?: break
                val escapedDiag = LogicalSolver.solveWithDiagnostics(escaped)
                if (escapedDiag.result.solved && escapedDiag.result.solution == escaped.solution) {
                    return escaped
                }
                if (escapedDiag.contradiction) break
                current = escaped
                diag = escapedDiag
            }
        }

        return if (diag.result.solved && diag.result.solution == current.solution) current else null
    }

    private fun candidateNewValues(puzzle: Puzzle, edge: EdgeKey, oldVal: Int): List<Int> {
        return when (oldVal) {
            1 -> listOf(2, 0)
            0 -> {
                val crossesActive = puzzle.solution.any { (other, cnt) ->
                    cnt > 0 && other != edge && LogicalSolver.edgesCross(puzzle, edge, other)
                }
                if (crossesActive) emptyList() else listOf(2, 1)
            }
            2 -> listOf(1)
            else -> emptyList()
        }
    }

    private fun mutateSolutionEdge(puzzle: Puzzle, edge: EdgeKey, newVal: Int): Puzzle? {
        val oldVal = puzzle.solution[edge] ?: 0
        if (newVal == oldVal || newVal !in 0..2) return null

        val delta = newVal - oldVal
        val islandA = puzzle.islandById[edge.a] ?: return null
        val islandB = puzzle.islandById[edge.b] ?: return null
        val newDegA = islandA.targetDegree + delta
        val newDegB = islandB.targetDegree + delta
        if (newDegA !in 1..8 || newDegB !in 1..8) return null

        val nextSol = LinkedHashMap(puzzle.solution)
        nextSol[edge] = newVal

        // If removing an edge (1 -> 0), verify graph remains 100% single connected component
        if (newVal == 0 && !isSolutionConnected(puzzle.islands, nextSol)) {
            return null
        }

        val nextIslands = puzzle.islands.map { island ->
            when (island.id) {
                edge.a -> island.copy(targetDegree = newDegA)
                edge.b -> island.copy(targetDegree = newDegB)
                else -> island
            }
        }

        return puzzle.copy(
            islands = nextIslands,
            solution = nextSol
        )
    }

    private fun isSolutionConnected(islands: List<Island>, solution: Map<EdgeKey, Int>): Boolean {
        if (islands.size <= 1) return true
        val adj = HashMap<Int, MutableList<Int>>(islands.size * 2)
        for ((edge, count) in solution) {
            if (count > 0) {
                adj.getOrPut(edge.a) { mutableListOf() }.add(edge.b)
                adj.getOrPut(edge.b) { mutableListOf() }.add(edge.a)
            }
        }
        val visited = HashSet<Int>(islands.size * 2)
        val queue = ArrayDeque<Int>()
        val start = islands[0].id
        visited.add(start)
        queue.addLast(start)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            for (v in adj[u].orEmpty()) {
                if (visited.add(v)) queue.addLast(v)
            }
        }
        return visited.size == islands.size
    }

    private fun meetsQualityBar(
        puzzle: Puzzle,
        solveResult: SolveResult,
        difficulty: Difficulty,
        attempt: Int
    ): Boolean {
        val distinctDegrees = puzzle.islands.map { it.targetDegree }.toSet()
        if (distinctDegrees.size < 3 && attempt < 40) return false

        // Avoid puzzles where >70% of islands are plain degree 2
        val deg2Count = puzzle.islands.count { it.targetDegree == 2 }
        if (deg2Count * 10 > puzzle.islands.size * 7 && attempt < 40) return false

        // For medium/hard difficulties, prefer puzzles using multiple deduction rules
        if (attempt < 24 && difficulty.ordinal >= Difficulty.CRAFT.ordinal) {
            if (solveResult.rulesUsed.size < 2) return false
        }
        return true
    }

    private fun isStrictlyValid(puzzle: Puzzle): Boolean {
        if (puzzle.islands.size < 2) return false
        for (island in puzzle.islands) {
            if (island.col !in 0 until puzzle.cols || island.row !in 0 until puzzle.rows) return false
            if (island.targetDegree !in 1..8) return false
        }
        val activeBridges = puzzle.solution.filterValues { it > 0 }
        val board = BoardState(puzzle = puzzle, bridges = activeBridges)
        return board.isSolved()
    }

    /**
     * Infallible deterministic tree-comb layout guaranteed to have zero crossings, 100% single
     * connectivity, distinct leaf columns (so validEdges itself is acyclic), and pure-logic solvability.
     */
    private fun buildDeterministicFallback(
        difficulty: Difficulty,
        seed: Long,
        puzzleId: String,
        dailyDateKey: String?
    ): Puzzle {
        val rng = SplitMix64(SplitMix64.mix64(seed xor 0x46414C4C4241434BL))
        val cols = difficulty.cols
        val rows = difficulty.rows

        val evenRows = (0 until rows step 2).toList()
        val leafCols = (2 until cols).toMutableList()
        rng.shuffle(leafCols)

        val coords = ArrayList<Pair<Int, Int>>()
        val spineIds = IntArray(evenRows.size)
        val leafIds = IntArray(evenRows.size) { -1 }

        // Place spine in col 0 and one unique-column leaf per even row
        for (i in evenRows.indices) {
            val r = evenRows[i]
            spineIds[i] = coords.size
            coords.add(0 to r)
            if (i < leafCols.size) {
                leafIds[i] = coords.size
                coords.add(leafCols[i] to r)
            }
        }

        // Canonical sort by (row, col)
        val sortedOrder = coords.indices.sortedWith(
            compareBy<Int> { coords[it].second }.thenBy { coords[it].first }
        )
        val oldToNew = IntArray(coords.size)
        for (newId in sortedOrder.indices) {
            oldToNew[sortedOrder[newId]] = newId
        }
        val sortedCoords = List(coords.size) { coords[sortedOrder[it]] }

        val validEdges = ArrayList<EdgeKey>()
        val solCounts = LinkedHashMap<EdgeKey, Int>()
        val degrees = IntArray(sortedCoords.size)

        // Vertical spine edges
        for (i in 0 until evenRows.size - 1) {
            val e = EdgeKey.of(oldToNew[spineIds[i]], oldToNew[spineIds[i + 1]])
            val count = if (rng.nextInt(100) < 50) 2 else 1
            validEdges.add(e)
            solCounts[e] = count
            degrees[e.a] += count
            degrees[e.b] += count
        }

        // Horizontal leaf edges (each leaf has unique column -> zero extra vertical validEdges)
        for (i in evenRows.indices) {
            if (leafIds[i] != -1) {
                val e = EdgeKey.of(oldToNew[spineIds[i]], oldToNew[leafIds[i]])
                val count = if (rng.nextInt(100) < 55) 2 else 1
                validEdges.add(e)
                solCounts[e] = count
                degrees[e.a] += count
                degrees[e.b] += count
            }
        }

        validEdges.sortWith(compareBy<EdgeKey> { it.a }.thenBy { it.b })
        val islands = List(sortedCoords.size) { id ->
            val (c, r) = sortedCoords[id]
            Island(id = id, col = c, row = r, targetDegree = degrees[id])
        }

        return Puzzle(
            id = puzzleId,
            seed = seed,
            difficulty = difficulty,
            cols = cols,
            rows = rows,
            islands = islands,
            validEdges = validEdges,
            solution = solCounts,
            dailyDateKey = dailyDateKey
        )
    }
}
