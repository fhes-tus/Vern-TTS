package com.veritas.reader.ui

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import java.util.Locale

/** "now", "1 hour ago", "yesterday": worded and pluralised by the platform in the app's language. */
internal fun relativeTime(elapsedMillis: Long, locale: Locale): String {
    val formatter = RelativeDateTimeFormatter.getInstance(locale)
    val minutes = elapsedMillis.coerceAtLeast(0L) / 60_000L
    val hours = minutes / 60
    val days = hours / 24
    val text = when {
        minutes < 1 -> formatter.format(Direction.PLAIN, AbsoluteUnit.NOW)
        hours < 1 -> formatter.format(minutes.toDouble(), Direction.LAST, RelativeUnit.MINUTES)
        days < 1 -> formatter.format(hours.toDouble(), Direction.LAST, RelativeUnit.HOURS)
        days == 1L -> formatter.format(Direction.LAST, AbsoluteUnit.DAY)
        else -> formatter.format(days.toDouble(), Direction.LAST, RelativeUnit.DAYS)
    }
    return text.replaceFirstChar { it.titlecase(locale) }
}
