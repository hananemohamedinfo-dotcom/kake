package com.kakeatelier.bridges.data

import android.content.Context
import android.content.SharedPreferences
import com.kakeatelier.bridges.engine.BoardState
import com.kakeatelier.bridges.engine.DailySeed
import com.kakeatelier.bridges.engine.Difficulty
import com.kakeatelier.bridges.engine.EdgeKey
import com.kakeatelier.bridges.engine.InfiniteCampaign
import com.kakeatelier.bridges.engine.PaperTheme
import com.kakeatelier.bridges.engine.Puzzle
import com.kakeatelier.bridges.engine.SplitMix64
import org.json.JSONArray
import org.json.JSONObject

data class DifficultyStats(
    val solvedCount: Int = 0,
    val bestSeconds: Int? = null
)

data class SavedBoardSnapshot(
    val puzzleId: String,
    val seed: Long,
    val difficultyId: String,
    val dailyDateKey: String?,
    val bridges: Map<EdgeKey, Int>,
    val elapsedSeconds: Int,
    val hintsUsed: Int
)

class ProgressRepository(context: Context) {

    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedTheme(): PaperTheme {
        val storedId = prefs.getString(KEY_SELECTED_THEME, PaperTheme.PORCELAIN_INDIGO.id)
        return PaperTheme.entries.firstOrNull { it.id == storedId } ?: PaperTheme.PORCELAIN_INDIGO
    }

    fun setSelectedTheme(theme: PaperTheme) {
        prefs.edit().putString(KEY_SELECTED_THEME, theme.id).apply()
    }

    fun isCedarThemeUnlocked(): Boolean = prefs.getBoolean(KEY_CEDAR_UNLOCKED, false)

    fun unlockCedarTheme() {
        prefs.edit().putBoolean(KEY_CEDAR_UNLOCKED, true).apply()
    }

    fun isSoundEnabled(): Boolean = prefs.getBoolean(KEY_SOUND_ENABLED, true)

    fun setSoundEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
    }

    fun isHapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
    }

    fun getLanguageTag(): String = prefs.getString(KEY_LANGUAGE_TAG, "") ?: ""

    fun setLanguageTag(tag: String) {
        prefs.edit().putString(KEY_LANGUAGE_TAG, tag.trim()).apply()
    }

    fun isTutorialSeen(): Boolean = prefs.getBoolean(KEY_TUTORIAL_SEEN, false)

    fun setTutorialSeen(seen: Boolean) {
        prefs.edit().putBoolean(KEY_TUTORIAL_SEEN, seen).apply()
    }

    fun isAdsRemoved(): Boolean = prefs.getBoolean(KEY_ADS_REMOVED, false)

    fun setAdsRemoved(removed: Boolean) {
        prefs.edit().putBoolean(KEY_ADS_REMOVED, removed).apply()
    }

    fun getFreeDailyHintsRemaining(dateKey: String): Int {
        val used = prefs.getInt(KEY_FREE_HINT_PREFIX + dateKey, 0)
        return (FREE_DAILY_HINTS_PER_DAY - used).coerceAtLeast(0)
    }

    fun consumeFreeDailyHint(dateKey: String): Boolean {
        val used = prefs.getInt(KEY_FREE_HINT_PREFIX + dateKey, 0)
        if (used >= FREE_DAILY_HINTS_PER_DAY) return false
        prefs.edit().putInt(KEY_FREE_HINT_PREFIX + dateKey, used + 1).apply()
        return true
    }

    fun recordSolved(puzzle: Puzzle, elapsedSeconds: Int) {
        val safeSeconds = elapsedSeconds.coerceAtLeast(0)
        val diffId = puzzle.difficulty.id
        val solvedKey = KEY_SOLVED_COUNT_PREFIX + diffId
        val bestKey = KEY_BEST_SECONDS_PREFIX + diffId

        val nextSolvedCount = prefs.getInt(solvedKey, 0) + 1
        val prevBest = prefs.getInt(bestKey, NO_BEST_TIME)
        val nextBest = if (prevBest == NO_BEST_TIME || safeSeconds < prevBest) safeSeconds else prevBest

        val editor = prefs.edit()
            .putInt(solvedKey, nextSolvedCount)
            .putInt(bestKey, nextBest)
            .remove(KEY_SAVED_BOARD_PREFIX + puzzle.id)

        val dailyKey = puzzle.dailyDateKey
        if (!dailyKey.isNullOrBlank()) {
            val existing = prefs.getStringSet(KEY_COMPLETED_DAILIES, emptySet())
            val updated = LinkedHashSet<String>()
            if (existing != null) updated.addAll(existing)
            updated.add(dailyKey)
            editor.putStringSet(KEY_COMPLETED_DAILIES, updated)
        }

        editor.apply()
    }

    fun getStats(difficulty: Difficulty): DifficultyStats {
        val diffId = difficulty.id
        val solvedCount = prefs.getInt(KEY_SOLVED_COUNT_PREFIX + diffId, 0)
        val bestRaw = prefs.getInt(KEY_BEST_SECONDS_PREFIX + diffId, NO_BEST_TIME)
        return DifficultyStats(
            solvedCount = solvedCount,
            bestSeconds = if (bestRaw == NO_BEST_TIME) null else bestRaw
        )
    }

    fun getCampaignSolvedCount(): Int {
        val highest = getHighestUnlockedLevel()
        var count = 0
        for (lv in 1..highest) {
            if (getLevelStars(lv) > 0) {
                count++
            }
        }
        return count
    }

    fun getTotalSolved(): Int {
        var total = getCampaignSolvedCount()
        for (difficulty in Difficulty.entries) {
            total += prefs.getInt(KEY_SOLVED_COUNT_PREFIX + difficulty.id, 0)
        }
        return total
    }

    fun getCompletedDailyDates(): Set<String> {
        val stored = prefs.getStringSet(KEY_COMPLETED_DAILIES, emptySet())
        return if (stored == null) emptySet() else LinkedHashSet(stored)
    }

    fun isDailyCompleted(dateKey: String): Boolean = dateKey in getCompletedDailyDates()

    fun getCurrentDailyStreak(todayKey: String = DailySeed.todayDateKey()): Int {
        return DailySeed.computeDailyStreak(getCompletedDailyDates(), todayKey)
    }

    fun saveBoard(state: BoardState) {
        val puzzle = state.puzzle
        val bridgesArray = JSONArray()
        for ((edge, count) in state.bridges) {
            if (count in 1..2) {
                val entry = JSONObject()
                entry.put("a", edge.a)
                entry.put("b", edge.b)
                entry.put("c", count)
                bridgesArray.put(entry)
            }
        }

        val root = JSONObject()
        root.put("puzzleId", puzzle.id)
        root.put("seed", puzzle.seed)
        root.put("difficultyId", puzzle.difficulty.id)
        root.put("dailyDateKey", puzzle.dailyDateKey ?: JSONObject.NULL)
        root.put("elapsedSeconds", state.elapsedSeconds.coerceAtLeast(0))
        root.put("hintsUsed", state.hintsUsed.coerceAtLeast(0))
        root.put("bridges", bridgesArray)

        prefs.edit()
            .putString(KEY_SAVED_BOARD_PREFIX + puzzle.id, root.toString())
            .apply()
    }

    fun loadSavedBoard(puzzleId: String): SavedBoardSnapshot? {
        val raw = prefs.getString(KEY_SAVED_BOARD_PREFIX + puzzleId, null) ?: return null
        return try {
            val root = JSONObject(raw)
            val storedId = root.optString("puzzleId", puzzleId)
            val seed = root.getLong("seed")
            val difficultyId = root.getString("difficultyId")
            val dailyDateKey = if (root.isNull("dailyDateKey")) {
                null
            } else {
                root.optString("dailyDateKey", "").takeIf { it.isNotEmpty() }
            }
            val elapsedSeconds = root.optInt("elapsedSeconds", 0).coerceAtLeast(0)
            val hintsUsed = root.optInt("hintsUsed", 0).coerceAtLeast(0)

            val bridges = LinkedHashMap<EdgeKey, Int>()
            val bridgesArray = root.optJSONArray("bridges")
            if (bridgesArray != null) {
                for (i in 0 until bridgesArray.length()) {
                    val obj = bridgesArray.optJSONObject(i) ?: continue
                    val a = obj.optInt("a", -1)
                    val b = obj.optInt("b", -1)
                    val c = obj.optInt("c", 0)
                    if (a >= 0 && b > a && c in 1..2) {
                        bridges[EdgeKey(a, b)] = c
                    }
                }
            }

            SavedBoardSnapshot(
                puzzleId = storedId,
                seed = seed,
                difficultyId = difficultyId,
                dailyDateKey = dailyDateKey,
                bridges = bridges,
                elapsedSeconds = elapsedSeconds,
                hintsUsed = hintsUsed
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearSavedBoard(puzzleId: String) {
        prefs.edit().remove(KEY_SAVED_BOARD_PREFIX + puzzleId).apply()
    }

    fun nextPuzzleSeed(difficulty: Difficulty): Long {
        val key = KEY_SEED_COUNTER_PREFIX + difficulty.id
        val nextCounter = prefs.getLong(key, 0L) + 1L
        prefs.edit().putLong(key, nextCounter).apply()
        return SplitMix64.mix64(
            (difficulty.ordinal.toLong() shl 40) xor nextCounter xor SEED_SEQUENCE_SALT
        )
    }

    // --- V3 Privacy, Auto-Chapter Theme & Infinite Campaign Persistence ---

    fun isPrivacyAccepted(): Boolean = prefs.getBoolean(KEY_PRIVACY_ACCEPTED, false)

    fun setPrivacyAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_PRIVACY_ACCEPTED, accepted).apply()
    }

    fun isAutoChapterThemeEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_CHAPTER_THEME, true)

    fun setAutoChapterThemeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHAPTER_THEME, enabled).apply()
    }

    fun getHighestUnlockedLevel(): Int =
        prefs.getInt(KEY_HIGHEST_UNLOCKED_LEVEL, 1).coerceAtLeast(1)

    fun isLevelUnlocked(levelNumber: Int): Boolean =
        levelNumber >= 1 && levelNumber <= getHighestUnlockedLevel()

    fun getLevelStars(levelNumber: Int): Int {
        if (levelNumber < 1) return 0
        return prefs.getInt(KEY_LEVEL_STARS_PREFIX + levelNumber, 0).coerceIn(0, 3)
    }

    fun getLevelBestSeconds(levelNumber: Int): Int? {
        if (levelNumber < 1) return null
        val raw = prefs.getInt(KEY_LEVEL_BEST_SECONDS_PREFIX + levelNumber, NO_BEST_TIME)
        return if (raw == NO_BEST_TIME) null else raw
    }

    fun getTotalStarsEarned(): Int =
        prefs.getInt(KEY_TOTAL_STARS_EARNED, 0).coerceAtLeast(0)

    fun getCompletedCountInChapter(chapterNumber: Int): Int {
        var count = 0
        for (level in InfiniteCampaign.levelRangeForChapter(chapterNumber)) {
            if (getLevelStars(level) > 0) {
                count++
            }
        }
        return count
    }

    /** Marks level solved, unlocks levelNumber+1 if needed, returns true if a brand-new chapter unlocked. */
    fun recordLevelSolved(levelNumber: Int, elapsedSeconds: Int, hintsUsed: Int): Boolean {
        val safeLevel = levelNumber.coerceAtLeast(1)
        val safeSeconds = elapsedSeconds.coerceAtLeast(0)
        val earnedStars = InfiniteCampaign.starsForCompletion(hintsUsed)

        val prevStars = getLevelStars(safeLevel)
        val bestStars = maxOf(prevStars, earnedStars)
        val starDelta = (bestStars - prevStars).coerceAtLeast(0)

        val prevBest = prefs.getInt(KEY_LEVEL_BEST_SECONDS_PREFIX + safeLevel, NO_BEST_TIME)
        val nextBest = if (prevBest == NO_BEST_TIME || safeSeconds < prevBest) safeSeconds else prevBest

        val prevHighest = getHighestUnlockedLevel()
        val nextHighest = maxOf(prevHighest, safeLevel + 1)
        val unlockedNewChapter =
            InfiniteCampaign.chapterForLevel(nextHighest) > InfiniteCampaign.chapterForLevel(prevHighest)

        val nextTotalStars = getTotalStarsEarned() + starDelta

        prefs.edit()
            .putInt(KEY_LEVEL_STARS_PREFIX + safeLevel, bestStars)
            .putInt(KEY_LEVEL_BEST_SECONDS_PREFIX + safeLevel, nextBest)
            .putInt(KEY_HIGHEST_UNLOCKED_LEVEL, nextHighest)
            .putInt(KEY_TOTAL_STARS_EARNED, nextTotalStars)
            .remove(KEY_SAVED_BOARD_PREFIX + "campaign_lv_$safeLevel")
            .apply()

        return unlockedNewChapter
    }

    companion object {
        private const val PREFS_NAME = "kake_bridges_progress_v1"

        private const val KEY_SELECTED_THEME = "selected_theme"
        private const val KEY_CEDAR_UNLOCKED = "cedar_theme_unlocked"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_LANGUAGE_TAG = "language_tag"
        private const val KEY_TUTORIAL_SEEN = "tutorial_seen"
        private const val KEY_ADS_REMOVED = "ads_removed"
        private const val KEY_COMPLETED_DAILIES = "completed_daily_dates"
        private const val KEY_PRIVACY_ACCEPTED = "privacy_accepted"
        private const val KEY_AUTO_CHAPTER_THEME = "auto_chapter_theme"
        private const val KEY_HIGHEST_UNLOCKED_LEVEL = "highest_unlocked_level"
        private const val KEY_TOTAL_STARS_EARNED = "total_stars_earned"

        private const val KEY_FREE_HINT_PREFIX = "free_hint_used_"
        private const val KEY_SOLVED_COUNT_PREFIX = "solved_count_"
        private const val KEY_BEST_SECONDS_PREFIX = "best_seconds_"
        private const val KEY_SAVED_BOARD_PREFIX = "saved_board_"
        private const val KEY_SEED_COUNTER_PREFIX = "seed_counter_"
        private const val KEY_LEVEL_STARS_PREFIX = "campaign_stars_"
        private const val KEY_LEVEL_BEST_SECONDS_PREFIX = "campaign_best_seconds_"

        private const val FREE_DAILY_HINTS_PER_DAY = 1
        private const val NO_BEST_TIME = -1
        private const val SEED_SEQUENCE_SALT = 0x4B414B4553455101L
    }
}
