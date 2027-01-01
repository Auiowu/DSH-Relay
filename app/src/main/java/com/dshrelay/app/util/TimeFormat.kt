package com.dshrelay.app.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Relative timestamps for session lists and date dividers for timelines. */
object TimeFormat {
    private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun relative(nowMillis: Long, timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        if (minutes < 1L) return "刚刚"
        if (minutes < 60L) return "$minutes 分钟前"
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val then = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(then, now)
        return when {
            days <= 0L -> "${minutes / 60L} 小时前"
            days == 1L -> "昨天"
            days < 7L -> "$days 天前"
            now.year == then.year -> "${then.monthValue} 月 ${then.dayOfMonth} 日"
            else -> "${then.year} 年 ${then.monthValue} 月 ${then.dayOfMonth} 日"
        }
    }

    fun dividerLabel(nowMillis: Long, timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val then = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val time = HHMM.format(then)
        val days = ChronoUnit.DAYS.between(then.toLocalDate(), now.toLocalDate())
        return when {
            days <= 0L -> "今天 $time"
            days == 1L -> "昨天 $time"
            then.year == now.year -> "${then.monthValue} 月 ${then.dayOfMonth} 日 $time"
            else -> "${then.year} 年 ${then.monthValue} 月 ${then.dayOfMonth} 日 $time"
        }
    }
}
