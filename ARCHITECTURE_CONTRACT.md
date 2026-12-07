# KAKÉ — Pure Logic Bridges (`com.kakeatelier.bridges`) Shared Architecture Contract

All 4 specialist team members MUST implement and call these exact package names, class names, and method signatures so everything compiles seamlessly on the first try.

## 1. Engine Package (`com.kakeatelier.bridges.engine`) — Owned by `engine-lead`

### `HashiModels.kt`
```kotlin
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
    DEEP_HARBOR("deep_harbor", false),
    SUNLIT_CEDAR("sunlit_cedar", true)
}

data class Island(
    val id: Int,
    val col: Int,
    val row: Int,
    val targetDegree: Int
)

/** Canonical undirected edge between two visible orthogonal islands (a < b). */
data class EdgeKey(val a: Int, val b: Int) {
    init { require(a < b) { "EdgeKey requires a < b" } }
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
    fun islandAt(col: Int, row: Int): Island? = islands.firstOrNull { it.col == col && it.row == row }
    fun edgeBetween(u: Int, v: Int): EdgeKey? {
        if (u == v) return null
        val key = EdgeKey.of(u, v)
        return if (key in validEdges) key else null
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
    fun currentDegree(islandId: Int): Int
    fun isIslandSatisfied(islandId: Int): Boolean
    fun isIslandOverConnected(islandId: Int): Boolean
    fun wouldCrossExisting(edge: EdgeKey): Boolean
    fun toggleBridge(edge: EdgeKey): BoardState? // cycles 0 -> 1 -> 2 -> 0; returns null if crossing blocked
    fun setBridge(edge: EdgeKey, count: Int): BoardState? // sets 0, 1, or 2; returns null if crossing blocked
    fun undo(): BoardState
    fun reset(): BoardState
    fun connectedComponentOf(islandId: Int): Set<Int>
    fun isAllConnected(): Boolean
    fun isSolved(): Boolean
}
```

### `LogicalSolver.kt`
```kotlin
package com.kakeatelier.bridges.engine

data class SolveResult(
    val solved: Boolean,
    val solution: Map<EdgeKey, Int>,
    val stepsUsed: Int,
    val rulesUsed: Set<DeductionRule>
)

object LogicalSolver {
    fun edgesCross(puzzle: Puzzle, e1: EdgeKey, e2: EdgeKey): Boolean
    fun solvePureLogic(puzzle: Puzzle): SolveResult
    fun findNextHumanHint(state: BoardState): HintStep?
}
```

### `DailySeed.kt` & `PuzzleGenerator.kt`
```kotlin
package com.kakeatelier.bridges.engine

object DailySeed {
    fun todayDateKey(): String // "YYYY-MM-DD" in local calendar
    fun dateKey(year: Int, month: Int, day: Int): String
    fun seedForDate(year: Int, month: Int, day: Int): Long
    fun seedForDateKey(dateKey: String): Long
    fun difficultyForDate(year: Int, month: Int, day: Int): Difficulty
    fun daysInMonth(year: Int, month: Int): Int
}

object PuzzleGenerator {
    fun generate(difficulty: Difficulty, seed: Long, id: String? = null, dailyDateKey: String? = null): Puzzle
    fun generateDaily(year: Int, month: Int, day: Int): Puzzle
    fun generateDailyForDateKey(dateKey: String): Puzzle
}
```

## 2. Audio & Data Packages — Owned by `engine-lead`

### `com.kakeatelier.bridges.audio.TactileAudioEngine`
```kotlin
class TactileAudioEngine {
    fun playBridgeSingle()
    fun playBridgeDouble()
    fun playBridgeErase()
    fun playIslandSatisfied()
    fun playErrorTap()
    fun playHintChime()
    fun playVictoryStamp()
    fun release()
}
```

### `com.kakeatelier.bridges.data.ProgressRepository`
```kotlin
data class DifficultyStats(
    val solvedCount: Int = 0,
    val bestSeconds: Int? = null
)

class ProgressRepository(context: Context) {
    fun getSelectedTheme(): PaperTheme
    fun setSelectedTheme(theme: PaperTheme)
    fun isCedarThemeUnlocked(): Boolean
    fun unlockCedarTheme()
    fun isSoundEnabled(): Boolean
    fun setSoundEnabled(enabled: Boolean)
    fun isHapticsEnabled(): Boolean
    fun setHapticsEnabled(enabled: Boolean)
    fun getLanguageTag(): String // "" for system default, or "en","de","fr","ja","es","ar"
    fun setLanguageTag(tag: String)
    fun isTutorialSeen(): Boolean
    fun setTutorialSeen(seen: Boolean)

    fun isAdsRemoved(): Boolean
    fun setAdsRemoved(removed: Boolean)

    fun getFreeDailyHintsRemaining(dateKey: String): Int
    fun consumeFreeDailyHint(dateKey: String): Boolean

    fun recordSolved(puzzle: Puzzle, elapsedSeconds: Int)
    fun getStats(difficulty: Difficulty): DifficultyStats
    fun getTotalSolved(): Int
    fun getCompletedDailyDates(): Set<String>
    fun isDailyCompleted(dateKey: String): Boolean
    fun getCurrentDailyStreak(todayKey: String = DailySeed.todayDateKey()): Int

    fun saveBoard(state: BoardState)
    fun loadSavedBoard(puzzleId: String): SavedBoardSnapshot?
    fun clearSavedBoard(puzzleId: String)
    fun nextPuzzleSeed(difficulty: Difficulty): Long
}

data class SavedBoardSnapshot(
    val puzzleId: String,
    val seed: Long,
    val difficultyId: String,
    val dailyDateKey: String?,
    val bridges: Map<EdgeKey, Int>,
    val elapsedSeconds: Int,
    val hintsUsed: Int
)
```

## 3. Monetization Package (`com.kakeatelier.bridges.monetization`) — Owned by `legal-aso-lead`

### `AdConfig.kt`
```kotlin
package com.kakeatelier.bridges.monetization

object AdConfig {
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

    // Replace with real AdMob Unit IDs before publishing production release
    const val PROD_BANNER_ID = TEST_BANNER_ID
    const val PROD_INTERSTITIAL_ID = TEST_INTERSTITIAL_ID
    const val PROD_REWARDED_ID = TEST_REWARDED_ID

    const val INTERSTITIAL_COOLDOWN_MS = 240_000L // Strict 4-minute cap
    const val PRODUCT_REMOVE_ADS = "remove_ads_forever"
    const val PRIVACY_POLICY_URL = "https://kakeatelier.github.io/kake-bridges/privacy.html"

    fun bannerUnitId(isDebug: Boolean): String = if (isDebug) TEST_BANNER_ID else PROD_BANNER_ID
    fun interstitialUnitId(isDebug: Boolean): String = if (isDebug) TEST_INTERSTITIAL_ID else PROD_INTERSTITIAL_ID
    fun rewardedUnitId(isDebug: Boolean): String = if (isDebug) TEST_REWARDED_ID else PROD_REWARDED_ID
}
```

### `ConsentAndAdsManager.kt`
```kotlin
package com.kakeatelier.bridges.monetization

class ConsentAndAdsManager(private val appContext: Context, private val progressRepo: ProgressRepository) {
    val isPrivacyOptionsRequired: Boolean
    fun initializeWithConsent(activity: Activity, onReady: () -> Unit)
    fun showPrivacyOptionsForm(activity: Activity, onDismissed: () -> Unit)
    fun attachAdaptiveBanner(activity: Activity, container: ViewGroup)
    fun canShowInterstitial(nowMs: Long = System.currentTimeMillis()): Boolean
    fun maybeShowPostVictoryInterstitial(activity: Activity, onDone: () -> Unit)
    fun showRewardedAd(activity: Activity, onRewardEarned: () -> Unit, onUnavailable: () -> Unit)
}
```

### `BillingManager.kt`
```kotlin
package com.kakeatelier.bridges.monetization

class BillingManager(
    context: Context,
    private val progressRepo: ProgressRepository,
    private val onAdsRemovedChanged: (Boolean) -> Unit
) {
    fun startConnection(onReady: (() -> Unit)? = null)
    fun getRemoveAdsPrice(): String // e.g., "$2.99" fallback if offline/Play unavailable
    fun launchRemoveAdsPurchase(activity: Activity, onStatusMessage: (String) -> Unit)
    fun restorePurchases(onResult: (Boolean) -> Unit)
    fun endConnection()
}
```
