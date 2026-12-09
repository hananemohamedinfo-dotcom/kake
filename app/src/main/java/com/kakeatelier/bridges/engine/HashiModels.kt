package com.kakeatelier.bridges.engine

enum class Difficulty(
    val id: String,
    val cols: Int,
    val rows: Int,
    val targetIslands: Int
) {
    ZEN("zen", 6, 6, 10),
    CALM("calm", 7, 9, 16),
    CRAFT("craft", 9, 11, 24),
    DEEP("deep", 10, 13, 32),
    MASTER("master", 11, 15, 42)
}

enum class PaperTheme(val id: String, val requiresUnlock: Boolean) {
    PORCELAIN_INDIGO("porcelain_indigo", false),
    BAMBOO_MIST("bamboo_mist", false),
    SUNLIT_CEDAR("sunlit_cedar", true),
    ALPINE_BLUEPRINT("alpine_blueprint", false),
    SAKURA_DAWN("sakura_dawn", false),
    DEEP_HARBOR("deep_harbor", false)
}

data class Island(
    val id: Int,
    val col: Int,
    val row: Int,
    val targetDegree: Int
)

/** Canonical undirected edge between two visible orthogonal islands (a < b). */
data class EdgeKey(val a: Int, val b: Int) {
    init {
        require(a < b) { "EdgeKey requires a < b" }
    }

    fun other(islandId: Int): Int = if (islandId == a) b else a

    fun contains(islandId: Int): Boolean = islandId == a || islandId == b

    companion object {
        fun of(u: Int, v: Int): EdgeKey = if (u < v) EdgeKey(u, v) else EdgeKey(v, u)
    }
}

data class Puzzle(
    val id: String,
    val seed: Long,
    val difficulty: Difficulty,
    val cols: Int,
    val rows: Int,
    val islands: List<Island>,
    val validEdges: List<EdgeKey>,
    val solution: Map<EdgeKey, Int>, // values 0, 1, or 2
    val dailyDateKey: String? = null // "YYYY-MM-DD" if daily puzzle
) {
    internal val islandById: Map<Int, Island> = islands.associateBy { it.id }

    internal val validEdgeSet: Set<EdgeKey> = validEdges.toSet()

    internal val incidentEdgesByIsland: Map<Int, List<EdgeKey>> = run {
        val temp = LinkedHashMap<Int, MutableList<EdgeKey>>(islands.size * 2)
        for (island in islands) {
            temp[island.id] = ArrayList(4)
        }
        for (edge in validEdges) {
            temp[edge.a]?.add(edge)
            temp[edge.b]?.add(edge)
        }
        temp
    }

    fun islandAt(col: Int, row: Int): Island? =
        islands.firstOrNull { it.col == col && it.row == row }

    fun edgeBetween(u: Int, v: Int): EdgeKey? {
        if (u == v) return null
        val key = EdgeKey.of(u, v)
        return if (key in validEdgeSet) key else null
    }
}

enum class DeductionRule {
    MISTAKE_OVER_LIMIT,
    MISTAKE_WRONG_BRIDGE,
    MISTAKE_ISOLATED_CLUSTER,
    SINGLE_NEIGHBOR_FORCED,
    EXACT_SATURATION,
    MANDATORY_BRIDGE,
    ISOLATION_AVOIDANCE,
    CONNECTIVITY_EXIT,
    DIRECT_NEXT_STEP
}

data class HintStep(
    val rule: DeductionRule,
    val primaryIslandId: Int,
    val targetEdge: EdgeKey?,
    val recommendedCount: Int, // 0, 1, or 2
    val islandDegree: Int,
    val openNeighbors: Int
)

data class BoardState(
    val puzzle: Puzzle,
    val bridges: Map<EdgeKey, Int> = emptyMap(), // only edges with count 1 or 2
    val moveHistory: List<Map<EdgeKey, Int>> = emptyList(),
    val elapsedSeconds: Int = 0,
    val hintsUsed: Int = 0
) {
    fun countOn(edge: EdgeKey): Int = bridges[edge] ?: 0

    fun currentDegree(islandId: Int): Int {
        var total = 0
        for ((edge, count) in bridges) {
            if (count > 0 && (edge.a == islandId || edge.b == islandId)) {
                total += count
            }
        }
        return total
    }

    fun isIslandSatisfied(islandId: Int): Boolean {
        val island = puzzle.islandById[islandId] ?: return false
        return currentDegree(islandId) == island.targetDegree
    }

    fun isIslandOverConnected(islandId: Int): Boolean {
        val island = puzzle.islandById[islandId] ?: return false
        return currentDegree(islandId) > island.targetDegree
    }

    fun wouldCrossExisting(edge: EdgeKey): Boolean {
        for ((other, count) in bridges) {
            if (count > 0 && other != edge && LogicalSolver.edgesCross(puzzle, edge, other)) {
                return true
            }
        }
        return false
    }

    fun toggleBridge(edge: EdgeKey): BoardState? {
        val next = (countOn(edge) + 1) % 3
        return setBridge(edge, next)
    }

    fun setBridge(edge: EdgeKey, count: Int): BoardState? {
        require(count in 0..2) { "Bridge count must be 0, 1, or 2, got $count" }
        if (edge !in puzzle.validEdgeSet) return null
        if (count > 0 && wouldCrossExisting(edge)) return null

        val current = countOn(edge)
        if (count == current) return this

        val updated = LinkedHashMap(bridges)
        if (count == 0) {
            updated.remove(edge)
        } else {
            updated[edge] = count
        }

        val nextHistory = if (moveHistory.size >= MAX_UNDO_HISTORY) {
            moveHistory.drop(1) + listOf(bridges)
        } else {
            moveHistory + listOf(bridges)
        }

        return copy(
            bridges = updated,
            moveHistory = nextHistory
        )
    }

    fun undo(): BoardState {
        if (moveHistory.isEmpty()) return this
        val previous = moveHistory.last()
        return copy(
            bridges = previous,
            moveHistory = moveHistory.dropLast(1)
        )
    }

    fun reset(): BoardState {
        if (bridges.isEmpty()) return this
        val nextHistory = if (moveHistory.size >= MAX_UNDO_HISTORY) {
            moveHistory.drop(1) + listOf(bridges)
        } else {
            moveHistory + listOf(bridges)
        }
        return copy(
            bridges = emptyMap(),
            moveHistory = nextHistory
        )
    }

    fun connectedComponentOf(islandId: Int): Set<Int> {
        if (islandId !in puzzle.islandById) return emptySet()
        val adjacency = HashMap<Int, MutableList<Int>>()
        for ((edge, count) in bridges) {
            if (count > 0) {
                adjacency.getOrPut(edge.a) { mutableListOf() }.add(edge.b)
                adjacency.getOrPut(edge.b) { mutableListOf() }.add(edge.a)
            }
        }

        val visited = LinkedHashSet<Int>()
        val queue = ArrayDeque<Int>()
        visited.add(islandId)
        queue.addLast(islandId)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val neighbors = adjacency[current] ?: continue
            for (next in neighbors) {
                if (visited.add(next)) {
                    queue.addLast(next)
                }
            }
        }
        return visited
    }

    fun isAllConnected(): Boolean {
        val islands = puzzle.islands
        if (islands.size <= 1) return true
        return connectedComponentOf(islands[0].id).size == islands.size
    }

    fun isSolved(): Boolean {
        if (puzzle.islands.isEmpty()) return false

        val activeEdges = mutableListOf<EdgeKey>()
        val degreeMap = HashMap<Int, Int>(puzzle.islands.size * 2)
        for ((edge, count) in bridges) {
            if (count == 0) continue
            if (count !in 1..2 || edge !in puzzle.validEdgeSet) return false
            activeEdges.add(edge)
            degreeMap[edge.a] = (degreeMap[edge.a] ?: 0) + count
            degreeMap[edge.b] = (degreeMap[edge.b] ?: 0) + count
        }

        for (island in puzzle.islands) {
            if ((degreeMap[island.id] ?: 0) != island.targetDegree) {
                return false
            }
        }

        for (i in activeEdges.indices) {
            val e1 = activeEdges[i]
            for (j in i + 1 until activeEdges.size) {
                if (LogicalSolver.edgesCross(puzzle, e1, activeEdges[j])) {
                    return false
                }
            }
        }

        return isAllConnected()
    }

    companion object {
        private const val MAX_UNDO_HISTORY = 500
    }
}
