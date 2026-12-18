package com.ssevban.mailspringmobile.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** "14:02" today, "dün" yesterday, "16 Ara" this year, a short date before that. */
fun shortTime(unixSeconds: Long, yesterday: String): String {
    if (unixSeconds <= 0) return ""
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochSecond(unixSeconds).atZone(zone)
    val today = LocalDate.now(zone)
    return when {
        time.toLocalDate() == today -> time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        time.toLocalDate() == today.minusDays(1) -> yesterday
        time.year == today.year -> time.format(DateTimeFormatter.ofPattern("d MMM"))
        else -> time.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT))
    }
}

fun fullTime(unixSeconds: Long): String =
    Instant.ofEpochSecond(unixSeconds).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
