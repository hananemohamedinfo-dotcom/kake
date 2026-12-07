package com.kakeatelier.bridges.engine

data class SolveResult(
    val solved: Boolean,
    val solution: Map<EdgeKey, Int>,
    val stepsUsed: Int,
    val rulesUsed: Set<DeductionRule>
)

internal data class SolveDiagnostics(
    val result: SolveResult,
    val unresolvedEdges: List<EdgeKey>,
    val contradiction: Boolean
)

object LogicalSolver {

    fun edgesCross(puzzle: Puzzle, e1: EdgeKey, e2: EdgeKey): Boolean {
        if (e1 == e2) return false
        if (e1.a == e2.a || e1.a == e2.b || e1.b == e2.a || e1.b == e2.b) return false

        val a1 = puzzle.islandById[e1.a] ?: return false
        val b1 = puzzle.islandById[e1.b] ?: return false
        val a2 = puzzle.islandById[e2.a] ?: return false
        val b2 = puzzle.islandById[e2.b] ?: return false

        val e1Horizontal = a1.row == b1.row && a1.col != b1.col
        val e1Vertical = a1.col == b1.col && a1.row != b1.row
        val e2Horizontal = a2.row == b2.row && a2.col != b2.col
        val e2Vertical = a2.col == b2.col && a2.row != b2.row

        return when {
            e1Horizontal && e2Vertical -> {
                val minC = minOf(a1.col, b1.col)
                val maxC = maxOf(a1.col, b1.col)
                val minR = minOf(a2.row, b2.row)
                val maxR = maxOf(a2.row, b2.row)
                a2.col in (minC + 1) until maxC && a1.row in (minR + 1) until maxR
            }
            e1Vertical && e2Horizontal -> {
                val minC = minOf(a2.col, b2.col)
                val maxC = maxOf(a2.col, b2.col)
                val minR = minOf(a1.row, b1.row)
                val maxR = maxOf(a1.row, b1.row)
                a1.col in (minC + 1) until maxC && a2.row in (minR + 1) until maxR
            }
            else -> false
        }
    }

    fun solvePureLogic(puzzle: Puzzle): SolveResult {
        return solveWithDiagnostics(puzzle).result
    }

    internal fun solveWithDiagnostics(puzzle: Puzzle): SolveDiagnostics {
        if (puzzle.islands.isEmpty()) {
            return SolveDiagnostics(
                result = SolveResult(false, emptyMap(), 0, emptySet()),
                unresolvedEdges = emptyList(),
                contradiction = true
            )
        }
        if (puzzle.islands.size == 1) {
            val ok = puzzle.islands[0].targetDegree == 0
            return SolveDiagnostics(
                result = SolveResult(ok, emptyMap(), 0, emptySet()),
                unresolvedEdges = emptyList(),
                contradiction = !ok
            )
        }

        val state = SolverState(puzzle)
        val rulesUsed = LinkedHashSet<DeductionRule>()
        var stepsUsed = 0

        if (!state.tightenCapacities()) {
            return SolveDiagnostics(
                result = SolveResult(false, state.toSolutionMap(), stepsUsed, rulesUsed),
                unresolvedEdges = state.unresolvedEdges(),
                contradiction = true
            )
        }

        while (true) {
            var progressed = false

            // Rule 2: Single-neighbor forced
            for (u in 0 until state.numIslands) {
                val need = state.needed(u)
                if (need <= 0) continue
                val open = state.openIncidentEdges(u)
                if (open.isEmpty()) {
                    return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                }
                if (open.size == 1) {
                    val e = open[0]
                    if (need > state.remCap(e)) {
                        return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                    }
                    if (!state.setPlaced(e, state.placed[e] + need) || !state.tightenCapacities()) {
                        return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                    }
                    stepsUsed++
                    rulesUsed.add(DeductionRule.SINGLE_NEIGHBOR_FORCED)
                    progressed = true
                }
            }
            if (progressed) continue

            // Rule 3: Exact saturation
            for (u in 0 until state.numIslands) {
                val need = state.needed(u)
                if (need <= 0) continue
                val open = state.openIncidentEdges(u)
                var totalRem = 0
                for (e in open) totalRem += state.remCap(e)
                if (totalRem < need) {
                    return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                }
                if (totalRem == need && open.size >= 2) {
                    for (e in open) {
                        if (!state.setPlaced(e, state.maxCap[e])) {
                            return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                        }
                    }
                    if (!state.tightenCapacities()) {
                        return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                    }
                    stepsUsed++
                    rulesUsed.add(DeductionRule.EXACT_SATURATION)
                    progressed = true
                }
            }
            if (progressed) continue

            // Rule 4: Mandatory bridge (Pigeonhole principle)
            for (u in 0 until state.numIslands) {
                val need = state.needed(u)
                if (need <= 0) continue
                val open = state.openIncidentEdges(u)
                var totalRem = 0
                for (e in open) totalRem += state.remCap(e)
                if (totalRem < need) {
                    return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                }
                var updatedIsland = false
                for (e in open) {
                    val otherCap = totalRem - state.remCap(e)
                    val forcedAdd = need - otherCap
                    if (forcedAdd > 0) {
                        if (!state.setPlaced(e, state.placed[e] + forcedAdd) || !state.tightenCapacities()) {
                            return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                        }
                        stepsUsed++
                        rulesUsed.add(DeductionRule.MANDATORY_BRIDGE)
                        progressed = true
                        updatedIsland = true
                        break
                    }
                }
                if (updatedIsland) break
            }
            if (progressed) continue

            // Rule 5: Isolation avoidance (closed sub-components & crossing disconnection)
            val isolationResult = state.applyIsolationAvoidance()
            if (isolationResult.contradiction) {
                return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
            }
            if (isolationResult.changed) {
                if (!state.tightenCapacities()) {
                    return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                }
                stepsUsed++
                rulesUsed.add(DeductionRule.ISOLATION_AVOIDANCE)
                progressed = true
            }
            if (progressed) continue

            // Rule 6: Connectivity exit (leaf component exit & potential-graph cut-edges)
            val exitResult = state.findConnectivityExitEdge()
            if (exitResult.contradiction) {
                return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
            }
            val exitEdge = exitResult.edgeIdx
            if (exitEdge >= 0) {
                if (!state.setPlaced(exitEdge, state.placed[exitEdge] + 1) || !state.tightenCapacities()) {
                    return state.failDiagnostics(stepsUsed, rulesUsed, contradiction = true)
                }
                stepsUsed++
                rulesUsed.add(DeductionRule.CONNECTIVITY_EXIT)
                progressed = true
            }

            if (!progressed) break
        }

        val solved = state.isCompletelySolved()
        return SolveDiagnostics(
            result = SolveResult(
                solved = solved,
                solution = state.toSolutionMap(),
                stepsUsed = stepsUsed,
                rulesUsed = rulesUsed
            ),
            unresolvedEdges = state.unresolvedEdges(),
            contradiction = false
        )
    }

    fun findNextHumanHint(state: BoardState): HintStep? {
        val puzzle = state.puzzle
        if (puzzle.islands.isEmpty() || state.isSolved()) return null

        // 1a. Detect over-connected island
        for (island in puzzle.islands) {
            if (state.isIslandOverConnected(island.id)) {
                val incident = puzzle.incidentEdgesByIsland[island.id].orEmpty()
                val activeIncident = incident.filter { state.countOn(it) > 0 }
                val wrongEdge = if (puzzle.solution.isNotEmpty()) {
                    activeIncident.firstOrNull { state.countOn(it) > (puzzle.solution[it] ?: 0) }
                } else {
                    null
                }
                val target = wrongEdge ?: activeIncident.firstOrNull()
                val recommended = if (target != null) {
                    if (puzzle.solution.isNotEmpty()) {
                        (puzzle.solution[target] ?: 0).coerceIn(0, 2)
                    } else {
                        (state.countOn(target) - 1).coerceAtLeast(0)
                    }
                } else {
                    0
                }
                return HintStep(
                    rule = DeductionRule.MISTAKE_OVER_LIMIT,
                    primaryIslandId = island.id,
                    targetEdge = target,
                    recommendedCount = recommended,
                    islandDegree = island.targetDegree,
                    openNeighbors = countAvailableNeighbors(state, island.id)
                )
            }
        }

        // 1b. Detect isolated closed cluster smaller than the full board
        if (puzzle.islands.size > 1) {
            val visited = HashSet<Int>(puzzle.islands.size * 2)
            for (island in puzzle.islands) {
                if (!visited.add(island.id)) continue
                val component = state.connectedComponentOf(island.id)
                visited.addAll(component)
                if (component.size < puzzle.islands.size && component.size >= 2) {
                    val allSatisfied = component.all { state.isIslandSatisfied(it) }
                    if (allSatisfied) {
                        val clusterEdges = puzzle.validEdges.filter { edge ->
                            edge.a in component && edge.b in component && state.countOn(edge) > 0
                        }
                        val preferred = if (puzzle.solution.isNotEmpty()) {
                            clusterEdges.firstOrNull { state.countOn(it) > (puzzle.solution[it] ?: 0) }
                        } else {
                            null
                        }
                        val target = preferred ?: clusterEdges.firstOrNull()
                        val primaryId = target?.a ?: island.id
                        val primaryIsland = puzzle.islandById[primaryId] ?: island
                        val recommended = if (target != null) {
                            if (puzzle.solution.isNotEmpty()) {
                                (puzzle.solution[target] ?: 0).coerceIn(0, 2)
                            } else {
                                (state.countOn(target) - 1).coerceAtLeast(0)
                            }
                        } else {
                            0
                        }
                        return HintStep(
                            rule = DeductionRule.MISTAKE_ISOLATED_CLUSTER,
                            primaryIslandId = primaryIsland.id,
                            targetEdge = target,
                            recommendedCount = recommended,
                            islandDegree = primaryIsland.targetDegree,
                            openNeighbors = countAvailableNeighbors(state, primaryIsland.id)
                        )
                    }
                }
            }
        }

        // 1c. Detect any placed bridge exceeding the verified puzzle solution
        if (puzzle.solution.isNotEmpty()) {
            for (edge in puzzle.validEdges) {
                val current = state.countOn(edge)
                if (current <= 0) continue
                val expected = (puzzle.solution[edge] ?: 0).coerceIn(0, 2)
                if (current > expected) {
                    val primaryIsland = puzzle.islandById[edge.a] ?: puzzle.islands[0]
                    return HintStep(
                        rule = DeductionRule.MISTAKE_WRONG_BRIDGE,
                        primaryIslandId = primaryIsland.id,
                        targetEdge = edge,
                        recommendedCount = expected,
                        islandDegree = primaryIsland.targetDegree,
                        openNeighbors = countAvailableNeighbors(state, primaryIsland.id)
                    )
                }
            }
        }

        // 2. Run one human-explainable deduction step from the current player state
        val solver = SolverState(puzzle, initialBridges = state.bridges)
        if (solver.tightenCapacities()) {
            // Direct local deductions (Single Neighbor, Exact Saturation, Mandatory Bridge)
            findDirectLocalHint(solver)?.let { return it }

            // Isolation Avoidance -> check if it immediately forces a bridge
            val iso = solver.applyIsolationAvoidance()
            if (!iso.contradiction && iso.changed && solver.tightenCapacities()) {
                findForcedMoveAfterIsolation(solver, iso.affectedIslands)?.let { return it }
            }

            // Connectivity Exit (leaf exit or cut-edge)
            val exit = solver.findConnectivityExitEdge()
            if (!exit.contradiction && exit.edgeIdx >= 0) {
                val eIdx = exit.edgeIdx
                val primaryIdx = if (exit.primaryIslandIdx >= 0) exit.primaryIslandIdx else solver.edgeU[eIdx]
                val primaryIsland = puzzle.islands[primaryIdx]
                return HintStep(
                    rule = DeductionRule.CONNECTIVITY_EXIT,
                    primaryIslandId = primaryIsland.id,
                    targetEdge = puzzle.validEdges[eIdx],
                    recommendedCount = (solver.placed[eIdx] + 1).coerceAtMost(2),
                    islandDegree = primaryIsland.targetDegree,
                    openNeighbors = solver.openIncidentEdges(primaryIdx).size
                )
            }

            // Second isolation pass in case caps enabled a crossing-disconnect cap
            val iso2 = solver.applyIsolationAvoidance()
            if (!iso2.contradiction && iso2.changed && solver.tightenCapacities()) {
                findForcedMoveAfterIsolation(solver, iso2.affectedIslands)?.let { return it }
            }
        }

        // 3. Fallback to DIRECT_NEXT_STEP from puzzle.solution
        if (puzzle.solution.isNotEmpty()) {
            var bestEdge: EdgeKey? = null
            var bestScore = Int.MAX_VALUE
            var bestPrimary: Island = puzzle.islands[0]

            for (edge in puzzle.validEdges) {
                val expected = (puzzle.solution[edge] ?: 0).coerceIn(0, 2)
                val current = state.countOn(edge)
                if (current < expected && !state.wouldCrossExisting(edge)) {
                    val islandA = puzzle.islandById[edge.a]
                    val islandB = puzzle.islandById[edge.b]
                    val remA = if (islandA != null) (islandA.targetDegree - state.currentDegree(islandA.id)).coerceAtLeast(1) else 9
                    val remB = if (islandB != null) (islandB.targetDegree - state.currentDegree(islandB.id)).coerceAtLeast(1) else 9
                    val chosen = if (remA <= remB && islandA != null) islandA else (islandB ?: puzzle.islands[0])
                    val openCount = countAvailableNeighbors(state, chosen.id)
                    val score = openCount * 10 + minOf(remA, remB)
                    if (score < bestScore) {
                        bestScore = score
                        bestEdge = edge
                        bestPrimary = chosen
                    }
                }
            }

            if (bestEdge != null) {
                val expected = (puzzle.solution[bestEdge] ?: 1).coerceIn(1, 2)
                return HintStep(
                    rule = DeductionRule.DIRECT_NEXT_STEP,
                    primaryIslandId = bestPrimary.id,
                    targetEdge = bestEdge,
                    recommendedCount = expected,
                    islandDegree = bestPrimary.targetDegree,
                    openNeighbors = countAvailableNeighbors(state, bestPrimary.id)
                )
            }
        }

        return null
    }

    private fun findDirectLocalHint(solver: SolverState): HintStep? {
        val puzzle = solver.puzzle

        // Rule 2: SINGLE_NEIGHBOR_FORCED
        for (u in 0 until solver.numIslands) {
            val need = solver.needed(u)
            if (need <= 0) continue
            val open = solver.openIncidentEdges(u)
            if (open.size == 1) {
                val e = open[0]
                val add = minOf(need, solver.remCap(e))
                if (add > 0) {
                    val island = puzzle.islands[u]
                    return HintStep(
                        rule = DeductionRule.SINGLE_NEIGHBOR_FORCED,
                        primaryIslandId = island.id,
                        targetEdge = puzzle.validEdges[e],
                        recommendedCount = solver.placed[e] + add,
                        islandDegree = island.targetDegree,
                        openNeighbors = 1
                    )
                }
            }
        }

        // Rule 3: EXACT_SATURATION
        for (u in 0 until solver.numIslands) {
            val need = solver.needed(u)
            if (need <= 0) continue
            val open = solver.openIncidentEdges(u)
            if (open.size < 2) continue
            var totalRem = 0
            for (e in open) totalRem += solver.remCap(e)
            if (totalRem == need) {
                var target = open[0]
                for (e in open) {
                    if (solver.remCap(e) > solver.remCap(target)) {
                        target = e
                    }
                }
                val island = puzzle.islands[u]
                return HintStep(
                    rule = DeductionRule.EXACT_SATURATION,
                    primaryIslandId = island.id,
                    targetEdge = puzzle.validEdges[target],
                    recommendedCount = solver.maxCap[target],
                    islandDegree = island.targetDegree,
                    openNeighbors = open.size
                )
            }
        }

        // Rule 4: MANDATORY_BRIDGE
        for (u in 0 until solver.numIslands) {
            val need = solver.needed(u)
            if (need <= 0) continue
            val open = solver.openIncidentEdges(u)
            var totalRem = 0
            for (e in open) totalRem += solver.remCap(e)
            for (e in open) {
                val forcedAdd = need - (totalRem - solver.remCap(e))
                if (forcedAdd > 0) {
                    val island = puzzle.islands[u]
                    return HintStep(
                        rule = DeductionRule.MANDATORY_BRIDGE,
                        primaryIslandId = island.id,
                        targetEdge = puzzle.validEdges[e],
                        recommendedCount = solver.placed[e] + forcedAdd,
                        islandDegree = island.targetDegree,
                        openNeighbors = open.size
                    )
                }
            }
        }

        return null
    }

    private fun findForcedMoveAfterIsolation(
        solver: SolverState,
        affectedIslands: Set<Int>
    ): HintStep? {
        val puzzle = solver.puzzle
        val orderedIslands = buildList {
            for (u in affectedIslands) add(u)
            for (u in 0 until solver.numIslands) {
                if (u !in affectedIslands) add(u)
            }
        }

        for (u in orderedIslands) {
            val need = solver.needed(u)
            if (need <= 0) continue
            val open = solver.openIncidentEdges(u)
            if (open.isEmpty()) continue
            var totalRem = 0
            for (e in open) totalRem += solver.remCap(e)
            if (totalRem < need) continue

            if (open.size == 1) {
                val e = open[0]
                val island = puzzle.islands[u]
                return HintStep(
                    rule = DeductionRule.ISOLATION_AVOIDANCE,
                    primaryIslandId = island.id,
                    targetEdge = puzzle.validEdges[e],
                    recommendedCount = solver.placed[e] + minOf(need, solver.remCap(e)),
                    islandDegree = island.targetDegree,
                    openNeighbors = 1
                )
            }
            if (totalRem == need) {
                val e = open[0]
                val island = puzzle.islands[u]
                return HintStep(
                    rule = DeductionRule.ISOLATION_AVOIDANCE,
                    primaryIslandId = island.id,
                    targetEdge = puzzle.validEdges[e],
                    recommendedCount = solver.maxCap[e],
                    islandDegree = island.targetDegree,
                    openNeighbors = open.size
                )
            }
            for (e in open) {
                val forcedAdd = need - (totalRem - solver.remCap(e))
                if (forcedAdd > 0) {
                    val island = puzzle.islands[u]
                    return HintStep(
                        rule = DeductionRule.ISOLATION_AVOIDANCE,
                        primaryIslandId = island.id,
                        targetEdge = puzzle.validEdges[e],
                        recommendedCount = solver.placed[e] + forcedAdd,
                        islandDegree = island.targetDegree,
                        openNeighbors = open.size
                    )
                }
            }
        }
        return null
    }

    private fun countAvailableNeighbors(state: BoardState, islandId: Int): Int {
        val incident = state.puzzle.incidentEdgesByIsland[islandId].orEmpty()
        var count = 0
        for (edge in incident) {
            val current = state.countOn(edge)
            if (current < 2 && (current > 0 || !state.wouldCrossExisting(edge))) {
                val otherId = edge.other(islandId)
                if (!state.isIslandSatisfied(otherId) && !state.isIslandOverConnected(otherId)) {
                    count++
                }
            }
        }
        return count
    }

    private data class ComponentsInfo(
        val compOf: IntArray,
        val compSize: IntArray,
        val compNeeded: IntArray,
        val numComps: Int
    )

    private data class IsolationResult(
        val changed: Boolean,
        val contradiction: Boolean,
        val affectedIslands: Set<Int>
    )

    private data class ExitEdgeResult(
        val edgeIdx: Int,
        val primaryIslandIdx: Int,
        val contradiction: Boolean
    )

    private class SolverState(
        val puzzle: Puzzle,
        initialBridges: Map<EdgeKey, Int> = emptyMap()
    ) {
        val numIslands: Int = puzzle.islands.size
        val numEdges: Int = puzzle.validEdges.size

        val idToIdx: Map<Int, Int> = buildMap(numIslands) {
            for (i in puzzle.islands.indices) {
                put(puzzle.islands[i].id, i)
            }
        }

        val targetDeg = IntArray(numIslands) { puzzle.islands[it].targetDegree }
        val currentDeg = IntArray(numIslands)
        val edgeU = IntArray(numEdges)
        val edgeV = IntArray(numEdges)
        val placed = IntArray(numEdges)
        val maxCap = IntArray(numEdges) { 2 }
        val incident: Array<IntArray>
        val crossings: Array<IntArray>

        init {
            val incLists = Array(numIslands) { mutableListOf<Int>() }
            for (eIdx in 0 until numEdges) {
                val edge = puzzle.validEdges[eIdx]
                val u = idToIdx[edge.a] ?: 0
                val v = idToIdx[edge.b] ?: 0
                edgeU[eIdx] = u
                edgeV[eIdx] = v
                incLists[u].add(eIdx)
                incLists[v].add(eIdx)
            }
            incident = Array(numIslands) { incLists[it].toIntArray() }

            val crossLists = Array(numEdges) { mutableListOf<Int>() }
            for (i in 0 until numEdges) {
                val e1 = puzzle.validEdges[i]
                for (j in i + 1 until numEdges) {
                    if (edgesCross(puzzle, e1, puzzle.validEdges[j])) {
                        crossLists[i].add(j)
                        crossLists[j].add(i)
                    }
                }
            }
            crossings = Array(numEdges) { crossLists[it].toIntArray() }

            // Initialize pre-placed bridges (used by findNextHumanHint)
            if (initialBridges.isNotEmpty()) {
                for (eIdx in 0 until numEdges) {
                    val count = (initialBridges[puzzle.validEdges[eIdx]] ?: 0).coerceIn(0, 2)
                    if (count > 0) {
                        placed[eIdx] = count
                        currentDeg[edgeU[eIdx]] += count
                        currentDeg[edgeV[eIdx]] += count
                    }
                }
                for (eIdx in 0 until numEdges) {
                    if (placed[eIdx] > 0) {
                        for (cIdx in crossings[eIdx]) {
                            maxCap[cIdx] = 0
                        }
                    }
                }
            }
        }

        fun needed(u: Int): Int = targetDeg[u] - currentDeg[u]

        fun remCap(e: Int): Int = maxCap[e] - placed[e]

        fun openIncidentEdges(u: Int): IntArray {
            val inc = incident[u]
            var count = 0
            for (e in inc) {
                if (maxCap[e] > placed[e]) count++
            }
            val result = IntArray(count)
            var idx = 0
            for (e in inc) {
                if (maxCap[e] > placed[e]) {
                    result[idx++] = e
                }
            }
            return result
        }

        fun setPlaced(e: Int, newCount: Int): Boolean {
            if (newCount < placed[e] || newCount > maxCap[e]) return false
            val delta = newCount - placed[e]
            if (delta == 0) return true

            val u = edgeU[e]
            val v = edgeV[e]
            if (currentDeg[u] + delta > targetDeg[u] || currentDeg[v] + delta > targetDeg[v]) {
                return false
            }

            placed[e] = newCount
            currentDeg[u] += delta
            currentDeg[v] += delta

            // Rule 1: Crossing exclusion
            for (c in crossings[e]) {
                if (placed[c] > 0) return false
                maxCap[c] = 0
            }
            return true
        }

        fun tightenCapacities(): Boolean {
            for (u in 0 until numIslands) {
                if (currentDeg[u] > targetDeg[u]) return false
            }
            for (e in 0 until numEdges) {
                if (placed[e] > 0) {
                    for (c in crossings[e]) {
                        if (placed[c] > 0) return false
                        maxCap[c] = 0
                    }
                }
                val u = edgeU[e]
                val v = edgeV[e]
                val cap = minOf(maxCap[e], placed[e] + needed(u), placed[e] + needed(v))
                if (cap < placed[e]) return false
                maxCap[e] = cap
            }
            return true
        }

        fun computeComponents(): ComponentsInfo {
            val compOf = IntArray(numIslands) { -1 }
            val sizes = IntArray(numIslands)
            val needs = IntArray(numIslands)
            val queue = IntArray(numIslands)
            var numComps = 0

            for (start in 0 until numIslands) {
                if (compOf[start] != -1) continue
                val cId = numComps++
                var head = 0
                var tail = 0
                compOf[start] = cId
                queue[tail++] = start

                var sz = 0
                var needSum = 0
                while (head < tail) {
                    val u = queue[head++]
                    sz++
                    needSum += needed(u)
                    for (e in incident[u]) {
                        if (placed[e] <= 0) continue
                        val next = if (edgeU[e] == u) edgeV[e] else edgeU[e]
                        if (compOf[next] == -1) {
                            compOf[next] = cId
                            queue[tail++] = next
                        }
                    }
                }
                sizes[cId] = sz
                needs[cId] = needSum
            }

            return ComponentsInfo(
                compOf = compOf,
                compSize = sizes.copyOf(numComps),
                compNeeded = needs.copyOf(numComps),
                numComps = numComps
            )
        }

        fun applyIsolationAvoidance(): IsolationResult {
            val comp = computeComponents()
            if (comp.numComps <= 1) {
                return IsolationResult(changed = false, contradiction = false, affectedIslands = emptySet())
            }

            var changed = false
            val affected = LinkedHashSet<Int>()

            // 5a. Closed sub-component avoidance
            for (e in 0 until numEdges) {
                val rem = maxCap[e] - placed[e]
                if (rem <= 0) continue
                val u = edgeU[e]
                val v = edgeV[e]
                val cu = comp.compOf[u]
                val cv = comp.compOf[v]
                val mergedSize = if (cu == cv) comp.compSize[cu] else comp.compSize[cu] + comp.compSize[cv]
                if (mergedSize >= numIslands) continue

                val mergedNeeded = if (cu == cv) comp.compNeeded[cu] else comp.compNeeded[cu] + comp.compNeeded[cv]
                if (mergedNeeded == 2) {
                    // Adding 1 bridge seals a closed component of size < numIslands
                    if (maxCap[e] > placed[e]) {
                        maxCap[e] = placed[e]
                        changed = true
                        affected.add(u)
                        affected.add(v)
                    }
                } else if (rem == 2 && mergedNeeded == 4) {
                    // Adding 2 bridges seals a closed component of size < numIslands
                    if (maxCap[e] > placed[e] + 1) {
                        maxCap[e] = placed[e] + 1
                        changed = true
                        affected.add(u)
                        affected.add(v)
                    }
                }
            }

            // 5b. Crossing-induced disconnection avoidance
            if (!isPotentialGraphConnected(comp, forbiddenEdgeSet = null)) {
                return IsolationResult(changed = changed, contradiction = true, affectedIslands = affected)
            }

            for (e in 0 until numEdges) {
                if (placed[e] == 0 && maxCap[e] > 0 && crossings[e].isNotEmpty()) {
                    var crossesOpenBridge = false
                    for (c in crossings[e]) {
                        if (maxCap[c] > 0 && placed[c] == 0 && comp.compOf[edgeU[c]] != comp.compOf[edgeV[c]]) {
                            crossesOpenBridge = true
                            break
                        }
                    }
                    if (!crossesOpenBridge) continue

                    val forbidden = BooleanArray(numEdges)
                    for (c in crossings[e]) forbidden[c] = true
                    if (!isPotentialGraphConnected(comp, forbiddenEdgeSet = forbidden)) {
                        maxCap[e] = 0
                        changed = true
                        affected.add(edgeU[e])
                        affected.add(edgeV[e])
                    }
                }
            }

            return IsolationResult(changed = changed, contradiction = false, affectedIslands = affected)
        }

        private fun isPotentialGraphConnected(
            comp: ComponentsInfo,
            forbiddenEdgeSet: BooleanArray?
        ): Boolean {
            if (comp.numComps <= 1) return true
            val adj = Array(comp.numComps) { mutableListOf<Int>() }
            for (e in 0 until numEdges) {
                if (placed[e] == 0 && maxCap[e] > 0 && (forbiddenEdgeSet == null || !forbiddenEdgeSet[e])) {
                    val cu = comp.compOf[edgeU[e]]
                    val cv = comp.compOf[edgeV[e]]
                    if (cu != cv) {
                        adj[cu].add(cv)
                        adj[cv].add(cu)
                    }
                }
            }

            val visited = BooleanArray(comp.numComps)
            val queue = IntArray(comp.numComps)
            var head = 0
            var tail = 0
            visited[0] = true
            queue[tail++] = 0
            while (head < tail) {
                val u = queue[head++]
                for (v in adj[u]) {
                    if (!visited[v]) {
                        visited[v] = true
                        queue[tail++] = v
                    }
                }
            }
            return tail == comp.numComps
        }

        fun findConnectivityExitEdge(): ExitEdgeResult {
            val comp = computeComponents()
            if (comp.numComps <= 1) {
                return ExitEdgeResult(edgeIdx = -1, primaryIslandIdx = -1, contradiction = false)
            }

            val potAdj = Array(comp.numComps) { mutableListOf<Pair<Int, Int>>() }
            for (e in 0 until numEdges) {
                if (placed[e] == 0 && maxCap[e] > 0) {
                    val cu = comp.compOf[edgeU[e]]
                    val cv = comp.compOf[edgeV[e]]
                    if (cu != cv) {
                        potAdj[cu].add(cv to e)
                        potAdj[cv].add(cu to e)
                    }
                }
            }

            // Check reachability of G_pot
            val visited = BooleanArray(comp.numComps)
            val queue = IntArray(comp.numComps)
            var head = 0
            var tail = 0
            visited[0] = true
            queue[tail++] = 0
            while (head < tail) {
                val u = queue[head++]
                for ((v, _) in potAdj[u]) {
                    if (!visited[v]) {
                        visited[v] = true
                        queue[tail++] = v
                    }
                }
            }
            if (tail != comp.numComps) {
                return ExitEdgeResult(edgeIdx = -1, primaryIslandIdx = -1, contradiction = true)
            }

            // Priority 1: Single-component leaf exit (easiest for humans to understand)
            for (c in 0 until comp.numComps) {
                if (potAdj[c].size == 1) {
                    val exitEdge = potAdj[c][0].second
                    val primaryIdx = if (comp.compOf[edgeU[exitEdge]] == c) edgeU[exitEdge] else edgeV[exitEdge]
                    return ExitEdgeResult(edgeIdx = exitEdge, primaryIslandIdx = primaryIdx, contradiction = false)
                }
            }

            // Priority 2: General multigraph cut-edge via Tarjan's bridge algorithm
            var timer = 0
            val disc = IntArray(comp.numComps) { -1 }
            val low = IntArray(comp.numComps)
            var foundBridge = -1

            fun dfs(u: Int, parentEdge: Int) {
                disc[u] = timer
                low[u] = timer
                timer++
                for ((v, eIdx) in potAdj[u]) {
                    if (eIdx == parentEdge) continue
                    if (disc[v] == -1) {
                        dfs(v, eIdx)
                        if (low[v] < low[u]) low[u] = low[v]
                        if (low[v] > disc[u] && foundBridge == -1) {
                            foundBridge = eIdx
                        }
                    } else if (disc[v] < low[u]) {
                        low[u] = disc[v]
                    }
                }
            }

            dfs(0, -1)
            if (foundBridge >= 0) {
                return ExitEdgeResult(
                    edgeIdx = foundBridge,
                    primaryIslandIdx = edgeU[foundBridge],
                    contradiction = false
                )
            }

            return ExitEdgeResult(edgeIdx = -1, primaryIslandIdx = -1, contradiction = false)
        }

        fun isCompletelySolved(): Boolean {
            for (u in 0 until numIslands) {
                if (currentDeg[u] != targetDeg[u]) return false
            }
            for (e in 0 until numEdges) {
                if (placed[e] > 0) {
                    for (c in crossings[e]) {
                        if (placed[c] > 0) return false
                    }
                }
            }
            return computeComponents().numComps == 1
        }

        fun unresolvedEdges(): List<EdgeKey> {
            val list = mutableListOf<EdgeKey>()
            for (e in 0 until numEdges) {
                if (maxCap[e] > placed[e]) {
                    list.add(puzzle.validEdges[e])
                }
            }
            return list
        }

        fun toSolutionMap(): Map<EdgeKey, Int> {
            val map = LinkedHashMap<EdgeKey, Int>(numEdges * 2)
            for (e in 0 until numEdges) {
                map[puzzle.validEdges[e]] = placed[e]
            }
            return map
        }

        fun failDiagnostics(
            stepsUsed: Int,
            rulesUsed: Set<DeductionRule>,
            contradiction: Boolean
        ): SolveDiagnostics {
            return SolveDiagnostics(
                result = SolveResult(
                    solved = false,
                    solution = toSolutionMap(),
                    stepsUsed = stepsUsed,
                    rulesUsed = rulesUsed
                ),
                unresolvedEdges = unresolvedEdges(),
                contradiction = contradiction
            )
        }
    }
}
