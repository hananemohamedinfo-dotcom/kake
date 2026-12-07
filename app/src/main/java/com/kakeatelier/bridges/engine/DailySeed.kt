package com.kakeatelier.bridges.engine

import java.util.Calendar
import java.util.Locale

/**
 * Deterministic SplitMix64 PRNG so seeds produce identical puzzles across all JVMs/Android APIs.
 */
internal class SplitMix64(initialSeed: Long) {
    private var state: Long = initialSeed

    fun nextLong(): Long {
        state += INCREMENT
        var z = state
        z = (z xor (z ushr 30)) * MUL1
        z = (z xor (z ushr 27)) * MUL2
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive: $bound" }
        val r = nextLong() ushr 1
        return (r % bound.toLong()).toInt()
    }

    fun nextInt(minInclusive: Int, maxExclusive: Int): Int {
        require(maxExclusive > minInclusive) { "Empty range [$minInclusive, $maxExclusive)" }
        return minInclusive + nextInt(maxExclusive - minInclusive)
    }

    fun nextDouble(): Double {
        return (nextLong() ushr 11).toDouble() * DOUBLE_UNIT
    }

    fun <T> shuffle(list: MutableList<T>) {
        for (i in list.size - 1 downTo 1) {
            val j = nextInt(i + 1)
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
        }
    }

    companion object {
        private const val INCREMENT = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15UL
        private const val MUL1 = -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9UL
        private const val MUL2 = -0x6b2fb644ecceee15L // 0x94D049BB133111EBUL
        private const val DOUBLE_UNIT = 1.0 / (1L shl 53).toDouble()

        fun mix64(input: Long): Long {
            var z = input + INCREMENT
            z = (z xor (z ushr 30)) * MUL1
            z = (z xor (z ushr 27)) * MUL2
            return z xor (z ushr 31)
        }
    }
}

object DailySeed {
    private const val DAILY_SALT = 0x4B414B4544415901L // "KAKE_DAY\x01"
    private val SAKAMOTO_OFFSETS = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)

    fun todayDateKey(): String {
        val cal = Calendar.getInstance()
        return dateKey(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun dateKey(year: Int, month: Int, day: Int): String {
        validateDate(year, month, day)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun seedForDate(year: Int, month: Int, day: Int): Long {
        validateDate(year, month, day)
        val packed = (year.toLong() shl 16) or (month.toLong() shl 8) or day.toLong()
        return SplitMix64.mix64(packed xor DAILY_SALT)
    }

    fun seedForDateKey(dateKey: String): Long {
        val (year, month, day) = parseDateKey(dateKey)
        return seedForDate(year, month, day)
    }

    fun difficultyForDate(year: Int, month: Int, day: Int): Difficulty {
        validateDate(year, month, day)
        // 0 = Sunday, 1 = Monday, 2 = Tuesday, 3 = Wednesday, 4 = Thursday, 5 = Friday, 6 = Saturday
        val dow = dayOfWeek(year, month, day)
        return when (dow) {
            1 -> Difficulty.ZEN
            2 -> Difficulty.CALM
            3, 4 -> Difficulty.CRAFT
            5, 6 -> Difficulty.DEEP
            else -> Difficulty.MASTER // Sunday (0)
        }
    }

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> throw IllegalArgumentException("Month must be in 1..12, got $month")
    }

    internal fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    internal fun parseDateKey(dateKey: String): Triple<Int, Int, Int> {
        val parts = dateKey.trim().split("-")
        require(parts.size == 3) { "Invalid dateKey format (expected YYYY-MM-DD): $dateKey" }
        val year = parts[0].toIntOrNull()
            ?: throw IllegalArgumentException("Invalid year in dateKey: $dateKey")
        val month = parts[1].toIntOrNull()
            ?: throw IllegalArgumentException("Invalid month in dateKey: $dateKey")
        val day = parts[2].toIntOrNull()
            ?: throw IllegalArgumentException("Invalid day in dateKey: $dateKey")
        validateDate(year, month, day)
        return Triple(year, month, day)
    }

    internal fun previousDateKey(dateKey: String): String {
        val (year, month, day) = parseDateKey(dateKey)
        return if (day > 1) {
            dateKey(year, month, day - 1)
        } else if (month > 1) {
            val prevMonth = month - 1
            dateKey(year, prevMonth, daysInMonth(year, prevMonth))
        } else {
            val prevYear = year - 1
            dateKey(prevYear, 12, 31)
        }
    }

    internal fun computeDailyStreak(completedDates: Set<String>, todayKey: String): Int {
        if (completedDates.isEmpty()) return 0
        // Validate todayKey; if malformed, fail gracefully with 0
        val startKey = try {
            parseDateKey(todayKey)
            if (todayKey in completedDates) todayKey else previousDateKey(todayKey)
        } catch (_: IllegalArgumentException) {
            return 0
        }

        var streak = 0
        var cursor = startKey
        while (cursor in completedDates) {
            streak++
            cursor = previousDateKey(cursor)
        }
        return streak
    }

    /** Sakamoto's pure Gregorian day-of-week formula: 0=Sun, 1=Mon, ..., 6=Sat. */
    private fun dayOfWeek(year: Int, month: Int, day: Int): Int {
        val y = if (month < 3) year - 1 else year
        val raw = (y + y / 4 - y / 100 + y / 400 + SAKAMOTO_OFFSETS[month - 1] + day) % 7
        return if (raw < 0) raw + 7 else raw
    }

    private fun validateDate(year: Int, month: Int, day: Int) {
        require(year in 1900..2999) { "Year out of supported range: $year" }
        require(month in 1..12) { "Month must be in 1..12, got $month" }
        val maxDay = daysInMonth(year, month)
        require(day in 1..maxDay) { "Day must be in 1..$maxDay for $year-$month, got $day" }
    }
}
