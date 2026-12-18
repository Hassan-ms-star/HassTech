package com.example.core

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyBucket(
    val dayLabel: String,
    val count: Int,
    val isToday: Boolean,
)

object TimeFormatters {
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val shortDateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
    private val shortDateYearFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    private val sectionDateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    private val dayOfWeekFormat = SimpleDateFormat("EEEEE", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("MMM d · h:mm a", Locale.getDefault())

    fun formatRelative(timestamp: Timestamp?, nowMillis: Long = System.currentTimeMillis()): String {
        val date = timestamp?.toDate() ?: return "Just now"
        val diffMs = (nowMillis - date.time).coerceAtLeast(0L)
        val seconds = diffMs / 1000L
        val minutes = seconds / 60L
        val hours = minutes / 60L
        return when {
            seconds < 45L -> "just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            isYesterday(date, nowMillis) -> "yesterday"
            else -> shortDateFormat.format(date)
        }
    }

    fun formatDurationSince(timestamp: Timestamp?, nowMillis: Long = System.currentTimeMillis()): String {
        val date = timestamp?.toDate() ?: return "moments"
        val seconds = ((nowMillis - date.time) / 1000L).coerceAtLeast(1L)
        return when {
            seconds < 60L -> "${seconds}s"
            seconds < 3600L -> "${seconds / 60L}m"
            else -> "${seconds / 3600L}h"
        }
    }

    fun formatTime(timestamp: Timestamp?): String =
        timestamp?.toDate()?.let { timeFormat.format(it) } ?: "Now"

    fun formatShortDate(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "—"
        val nowCal = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { time = date }
        return if (nowCal.get(Calendar.YEAR) == cal.get(Calendar.YEAR)) {
            shortDateFormat.format(date)
        } else {
            shortDateYearFormat.format(date)
        }
    }

    fun formatDateTime(timestamp: Timestamp?): String =
        timestamp?.toDate()?.let { dateTimeFormat.format(it) } ?: "Just now"

    fun formatSectionHeader(timestamp: Timestamp?, nowMillis: Long = System.currentTimeMillis()): String {
        val date = timestamp?.toDate() ?: return "Today"
        return when {
            isSameDay(date, Date(nowMillis)) -> "Today"
            isYesterday(date, nowMillis) -> "Yesterday"
            else -> sectionDateFormat.format(date)
        }
    }

    fun dayBoundsMillis(nowMillis: Long = System.currentTimeMillis()): LongRange {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return start until cal.timeInMillis
    }

    fun isToday(timestamp: Timestamp?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val date = timestamp?.toDate() ?: return false
        return date.time in dayBoundsMillis(nowMillis)
    }

    fun isWithinDays(timestamp: Timestamp?, days: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val date = timestamp?.toDate() ?: return false
        val cutoff = nowMillis - days.toLong() * 24L * 60L * 60L * 1000L
        return date.time >= cutoff
    }

    fun buildLast7DaysBuckets(timestamps: List<Timestamp?>, nowMillis: Long = System.currentTimeMillis()): List<DailyBucket> {
        val todayCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dates = timestamps.mapNotNull { it?.toDate() }
        return (6 downTo 0).map { offset ->
            val cal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val dayDate = cal.time
            val count = dates.count { isSameDay(it, dayDate) }
            DailyBucket(
                dayLabel = dayOfWeekFormat.format(dayDate).uppercase(Locale.getDefault()),
                count = count,
                isToday = offset == 0,
            )
        }
    }

    private fun isYesterday(date: Date, nowMillis: Long): Boolean {
        val yesterday = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }.time
        return isSameDay(date, yesterday)
    }

    private fun isSameDay(a: Date, b: Date): Boolean {
        val ca = Calendar.getInstance().apply { time = a }
        val cb = Calendar.getInstance().apply { time = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }
}
