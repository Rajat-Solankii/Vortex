package com.rajatsolankii.vortex.core.time

import kotlin.time.Clock

/** A plain calendar date (UTC-free), enough for seasons, years and the episode calendar. */
data class SimpleDate(val year: Int, val month: Int, val day: Int) : Comparable<SimpleDate> {
    override fun compareTo(other: SimpleDate): Int =
        compareValuesBy(this, other, SimpleDate::year, SimpleDate::month, SimpleDate::day)

    /** Days since 1970-01-01. */
    fun epochDay(): Long = daysFromCivil(year, month, day)

    fun plusDays(days: Int): SimpleDate = fromEpochDay(epochDay() + days)

    /** 1 = Monday … 7 = Sunday. */
    fun isoDayOfWeek(): Int = (((epochDay() % 7) + 7 + 3) % 7 + 1).toInt()

    fun isoString(): String = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        fun fromEpochDay(epochDay: Long): SimpleDate {
            // Howard Hinnant's civil_from_days.
            val z = epochDay + 719468
            val era = (if (z >= 0) z else z - 146096) / 146097
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return SimpleDate((if (m <= 2) y + 1 else y).toInt(), m, d)
        }

        fun fromEpochMillis(millis: Long, utcOffsetMinutes: Int = 0): SimpleDate =
            fromEpochDay((millis + utcOffsetMinutes * 60_000L).floorDiv(86_400_000L))

        fun parseIso(value: String?): SimpleDate? {
            val parts = value?.take(10)?.split('-') ?: return null
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val d = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            return SimpleDate(y, m, d)
        }

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val mp = (month + 9) % 12
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097 + doe - 719468
        }
    }
}

object CalendarMath {
    fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

    fun today(utcOffsetMinutes: Int = 0): SimpleDate = SimpleDate.fromEpochMillis(nowMillis(), utcOffsetMinutes)

    fun currentYear(): Int = today().year

    /** AniList season name and year for [date]: WINTER (Jan–Mar), SPRING, SUMMER, FALL. */
    fun animeSeason(date: SimpleDate = today()): Pair<String, Int> = when (date.month) {
        in 1..3 -> "WINTER" to date.year
        in 4..6 -> "SPRING" to date.year
        in 7..9 -> "SUMMER" to date.year
        else -> "FALL" to date.year
    }

    fun nextAnimeSeason(date: SimpleDate = today()): Pair<String, Int> = when (date.month) {
        in 1..3 -> "SPRING" to date.year
        in 4..6 -> "SUMMER" to date.year
        in 7..9 -> "FALL" to date.year
        else -> "WINTER" to date.year + 1
    }
}
