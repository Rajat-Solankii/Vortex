package com.rajatsolankii.vortex.features.details

import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.core.time.SimpleDate
import com.rajatsolankii.vortex.features.library.calendar.EpisodeCalendarRepository

/**
 * Formats an upcoming anime airing timestamp into a concise, local-time countdown label,
 * e.g. `"Next Ep 5 · In 2d 4h · Sat 7:30 PM"` or `"S2 E5 · Today 7:30 PM"`.
 * Returns null if the episode aired more than an hour ago.
 */
fun formatNextAiringEpisode(
    next: NextAiringEpisode,
    nowEpochMs: Long = CalendarMath.nowMillis(),
    utcOffsetMinutes: Int = EpisodeCalendarRepository.utcOffsetMinutes(),
): String? {
    val diffSec = next.airingAtEpochSeconds - (nowEpochMs / 1000L)
    if (diffSec < -3_600L) return null

    val prefix = if (next.season != null && next.season > 1) {
        "S${next.season} E${next.episode}"
    } else {
        "Next Ep ${next.episode}"
    }

    if (diffSec <= 0L) return "$prefix · Airing now"

    val localMinutesTotal = (next.airingAtEpochSeconds / 60L) + utcOffsetMinutes
    val targetDate = SimpleDate.fromEpochDay(localMinutesTotal.floorDiv(1440L))
    val todayDate = SimpleDate.fromEpochMillis(nowEpochMs, utcOffsetMinutes)
    val minuteOfDay = localMinutesTotal.mod(1440L).toInt()
    val timeText = formatClockTime(minuteOfDay)

    val dayDiff = (targetDate.epochDay() - todayDate.epochDay()).toInt()
    val countdown = formatCountdown(diffSec)

    return when {
        dayDiff == 0 -> "$prefix · $countdown · Today $timeText"
        dayDiff == 1 -> "$prefix · $countdown · Tomorrow $timeText"
        dayDiff in 2..6 -> "$prefix · $countdown · ${dayName(targetDate.isoDayOfWeek())} $timeText"
        else -> "$prefix · $countdown · ${monthName(targetDate.month)} ${targetDate.day}, $timeText"
    }
}

private fun formatCountdown(diffSec: Long): String {
    val totalMinutes = (diffSec + 59L) / 60L
    val days = totalMinutes / 1440L
    val hours = (totalMinutes % 1440L) / 60L
    val minutes = totalMinutes % 60L
    return when {
        days > 0L && hours > 0L -> "In ${days}d ${hours}h"
        days > 0L -> "In ${days}d"
        hours > 0L && minutes > 0L -> "In ${hours}h ${minutes}m"
        hours > 0L -> "In ${hours}h"
        else -> "In ${minutes.coerceAtLeast(1L)}m"
    }
}

private fun formatClockTime(minuteOfDay: Int): String {
    val hour24 = minuteOfDay / 60
    val minute = minuteOfDay % 60
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return "$hour12:${minute.toString().padStart(2, '0')} ${if (hour24 < 12) "AM" else "PM"}"
}

private fun dayName(isoDayOfWeek: Int): String = when (isoDayOfWeek) {
    1 -> "Mon"
    2 -> "Tue"
    3 -> "Wed"
    4 -> "Thu"
    5 -> "Fri"
    6 -> "Sat"
    else -> "Sun"
}

private fun monthName(month: Int): String = when (month) {
    1 -> "Jan"
    2 -> "Feb"
    3 -> "Mar"
    4 -> "Apr"
    5 -> "May"
    6 -> "Jun"
    7 -> "Jul"
    8 -> "Aug"
    9 -> "Sep"
    10 -> "Oct"
    11 -> "Nov"
    else -> "Dec"
}
