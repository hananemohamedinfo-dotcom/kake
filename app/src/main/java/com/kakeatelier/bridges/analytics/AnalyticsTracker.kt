package com.kakeatelier.bridges.analytics

import android.content.Context
import android.os.Bundle
import java.lang.reflect.Method

/**
 * Zero-crash Firebase Analytics wrapper.
 * Uses reflection so the app compiles and runs cleanly in JVM unit tests and
 * before google-services.json matches com.kakeatelier.bridges, while logging
 * real Firebase Analytics events automatically once Firebase is active.
 */
object AnalyticsTracker {

    @Volatile
    private var firebaseInstance: Any? = null

    @Volatile
    private var logEventMethod: Method? = null

    fun init(context: Context) {
        val appContext = context.applicationContext ?: context
        try {
            val clazz = Class.forName("com.google.firebase.analytics.FirebaseAnalytics")
            val getInstance = clazz.getMethod("getInstance", Context::class.java)
            val instance = getInstance.invoke(null, appContext)
            val logEvent = clazz.getMethod("logEvent", String::class.java, Bundle::class.java)
            firebaseInstance = instance
            logEventMethod = logEvent
        } catch (_: Throwable) {
            firebaseInstance = null
            logEventMethod = null
        }
    }

    fun logPrivacyAccepted() {
        logEvent("kake_privacy_accepted")
    }

    fun logTutorialCompleted() {
        logEvent("tutorial_complete")
    }

    fun logLevelStart(levelNumber: Int, chapterNumber: Int, seasonId: String) {
        logEvent("level_start") {
            putInt("level_number", levelNumber)
            putInt("chapter_number", chapterNumber)
            putString("season_id", seasonId)
        }
    }

    fun logLevelComplete(
        levelNumber: Int,
        chapterNumber: Int,
        elapsedSeconds: Int,
        hintsUsed: Int,
        stars: Int
    ) {
        logEvent("level_end") {
            putInt("level_number", levelNumber)
            putInt("chapter_number", chapterNumber)
            putInt("elapsed_seconds", elapsedSeconds.coerceAtLeast(0))
            putInt("hints_used", hintsUsed.coerceAtLeast(0))
            putInt("stars", stars.coerceIn(1, 3))
            putInt("success", 1)
        }
    }

    fun logChapterUnlocked(chapterNumber: Int, seasonId: String) {
        logEvent("unlock_achievement") {
            putString("achievement_id", "chapter_$chapterNumber")
            putInt("chapter_number", chapterNumber)
            putString("season_id", seasonId)
        }
    }

    fun logDailyComplete(dateKey: String, elapsedSeconds: Int) {
        logEvent("kake_daily_complete") {
            putString("date_key", dateKey)
            putInt("elapsed_seconds", elapsedSeconds.coerceAtLeast(0))
        }
    }

    fun logHintUsed(ruleName: String) {
        logEvent("kake_hint_used") {
            putString("rule_name", ruleName)
        }
    }

    private fun logEvent(name: String, configure: (Bundle.() -> Unit)? = null) {
        val instance = firebaseInstance ?: return
        val method = logEventMethod ?: return
        try {
            val bundle = if (configure != null) {
                Bundle().apply(configure)
            } else {
                null
            }
            method.invoke(instance, name, bundle)
        } catch (_: Throwable) {
            // Never allow analytics issues to disrupt gameplay or tests.
        }
    }
}
