# KAKÉ V3 — International Studio Architecture Contract (`com.kakeatelier.bridges`)

All 5 specialist agents MUST strictly adhere to these exact package names, class names, enums, and method signatures.

## 1. Engine & Campaign (`com.kakeatelier.bridges.engine`) — Owned by `campaign-engine-lead`

### Extended `PaperTheme` (in `HashiModels.kt`)
Keep existing entries intact and add the 3 new chapter themes (6 total):
```kotlin
enum class PaperTheme(val id: String, val requiresUnlock: Boolean) {
    PORCELAIN_INDIGO("porcelain_indigo", false),
    BAMBOO_MIST("bamboo_mist", false),
    SUNLIT_CEDAR("sunlit_cedar", true),
    ALPINE_BLUEPRINT("alpine_blueprint", false),
    SAKURA_DAWN("sakura_dawn", false),
    DEEP_HARBOR("deep_harbor", false)
}
```

### `CampaignModels.kt` (NEW)
```kotlin
package com.kakeatelier.bridges.engine

enum class ChapterSeason(val index: Int, val id: String, val theme: PaperTheme) {
    KYOTO_HARBOR(0, "kyoto_harbor", PaperTheme.PORCELAIN_INDIGO),
    BAMBOO_MIST(1, "bamboo_mist", PaperTheme.BAMBOO_MIST),
    AMBER_LANTERN(2, "amber_lantern", PaperTheme.SUNLIT_CEDAR),
    ALPINE_BLUEPRINT(3, "alpine_blueprint", PaperTheme.ALPINE_BLUEPRINT),
    SAKURA_DAWN(4, "sakura_dawn", PaperTheme.SAKURA_DAWN),
    MIDNIGHT_OBSERVATORY(5, "midnight_observatory", PaperTheme.DEEP_HARBOR)
}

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
    fun chapterForLevel(levelNumber: Int): Int
    fun levelInChapter(levelNumber: Int): Int
    fun seasonForChapter(chapterNumber: Int): ChapterSeason
    fun levelRangeForChapter(chapterNumber: Int): IntRange
    fun levelConfig(levelNumber: Int): CampaignLevel
    fun generateLevelPuzzle(levelNumber: Int): Puzzle
    fun starsForCompletion(hintsUsed: Int): Int // 0 -> 3, 1 -> 2, 2+ -> 1
}
```

## 2. Extended Persistence (`ProgressRepository.kt`) — Owned by `campaign-engine-lead`
Keep ALL V1/V2 methods untouched and ADD:
```kotlin
fun isPrivacyAccepted(): Boolean
fun setPrivacyAccepted(accepted: Boolean)
fun isAutoChapterThemeEnabled(): Boolean
fun setAutoChapterThemeEnabled(enabled: Boolean)

fun getHighestUnlockedLevel(): Int // starts at 1
fun isLevelUnlocked(levelNumber: Int): Boolean
fun getLevelStars(levelNumber: Int): Int // 0 if unsolved, else 1..3
fun getLevelBestSeconds(levelNumber: Int): Int?
fun getTotalStarsEarned(): Int
fun getCompletedCountInChapter(chapterNumber: Int): Int
/** Marks level solved, unlocks levelNumber+1 if needed, returns true if a brand-new chapter unlocked. */
fun recordLevelSolved(levelNumber: Int, elapsedSeconds: Int, hintsUsed: Int): Boolean
```

## 3. Firebase Analytics Wrapper (`com.kakeatelier.bridges.analytics.AnalyticsTracker`) — Owned by `campaign-engine-lead`
```kotlin
package com.kakeatelier.bridges.analytics

object AnalyticsTracker {
    fun init(context: Context)
    fun logPrivacyAccepted()
    fun logTutorialCompleted()
    fun logLevelStart(levelNumber: Int, chapterNumber: Int, seasonId: String)
    fun logLevelComplete(levelNumber: Int, chapterNumber: Int, elapsedSeconds: Int, hintsUsed: Int, stars: Int)
    fun logChapterUnlocked(chapterNumber: Int, seasonId: String)
    fun logDailyComplete(dateKey: String, elapsedSeconds: Int)
    fun logHintUsed(ruleName: String)
}
```

## 4. Visual Craft (`com.kakeatelier.bridges.ui`) — Owned by `ux-canvas-master`

### `ThemePalette.kt`
6 rich WCAG-AA/AAA palettes:
- `PORCELAIN_INDIGO`, `BAMBOO_MIST`, `SUNLIT_CEDAR`, `ALPINE_BLUEPRINT`, `SAKURA_DAWN`, `DEEP_HARBOR`
- Helpers:
  - `fun forTheme(theme: PaperTheme): ThemePalette`
  - `fun forSeason(season: ChapterSeason): ThemePalette`
  - `fun seasonTitle(context: Context, season: ChapterSeason): String` (uses exact string keys: `kake_season_kyoto`, `kake_season_bamboo`, `kake_season_amber`, `kake_season_alpine`, `kake_season_sakura`, `kake_season_midnight`)
  - `fun seasonSubtitle(context: Context, season: ChapterSeason): String` (uses exact string keys: `kake_season_kyoto_sub`, `kake_season_bamboo_sub`, `kake_season_amber_sub`, `kake_season_alpine_sub`, `kake_season_sakura_sub`, `kake_season_midnight_sub`)

### `HashiBoardView.kt`
Keep ALL existing public methods and ADD:
```kotlin
fun setChapterSeason(season: ChapterSeason?)
fun playCompletionWave(onComplete: (() -> Unit)? = null)
```
Upgrades: 3D ceramic/stone island discs with radial specular sheen, live radial rim progress arc (`currentDegree / targetDegree`), 6 unique procedural chapter canvas motifs, and BFS luminous completion wave!

### `VictoryStampOverlay.kt`
Keep `applyPalette(palette)`, `hideStamp()`, `playStamp(onComplete)` AND add:
```kotlin
fun playCelebration(
    headline: String,
    stars: Int = 3,
    onComplete: (() -> Unit)? = null
)
```

### `ChapterBadgeView.kt` (NEW)
```kotlin
class ChapterBadgeView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) : View(context, attrs, defStyleAttr) {
    fun configure(palette: ThemePalette, season: ChapterSeason? = null)
}
```

## 5. Multi-Activity Navigation — Owned by `multi-screen-architect`
- `OnboardingPrivacyActivity`: Full-screen first-launch Privacy Policy gate -> launches `TutorialActivity.createOnboardingIntent(this)`.
- `TutorialActivity`: Keep `createIntent(context, launchZenAfter: Boolean = false)` AND add `createOnboardingIntent(context)` that launches Level 1 (`GameActivity.createCampaignIntent(this, 1)`) upon completion.
- `MainActivity`: Spacious Studio Hub (redirects to `OnboardingPrivacyActivity` if `!progressRepo.isPrivacyAccepted()`). Hero card for **Continue Level N (Chapter X)**, **Today's Daily Puzzle** card, prominent **Chapters & Levels Map** CTA -> `LevelsActivity`, **Interactive Tutorial** card, top-bar **Settings** -> `SettingsActivity`, plus 2s double-back exit guard.
- `LevelsActivity`: Dedicated full-screen Infinite Chapters & Levels Map (`Ch 1: Lv 1–10`, `Ch 2: Lv 11–20`, ... up to current unlocked chapter + 1 preview chapter) with `ChapterBadgeView` artwork, progress bar, and 10 level tiles showing stars, best time, active highlight, or lock.
- `SettingsActivity`: Dedicated spacious full-screen Preferences Activity (Auto-Chapter Theme toggle, 6-theme visual picker with `ChapterBadgeView`, Sound & Haptics, 6-language selector, Replay Tutorial, Remove Ads / Restore Purchases, UMP Privacy Options, Privacy Policy).
- `GameActivity`: Add `createCampaignIntent(context: Context, levelNumber: Int): Intent` alongside `createDailyIntent` and `createPracticeIntent`. Supports Chapter theme auto-switching, `playCompletionWave()` + `playCelebration(...)`, star ratings, **"Next Level (Lv N+1)"**, and **"New Chapter Unlocked!"** banner!
