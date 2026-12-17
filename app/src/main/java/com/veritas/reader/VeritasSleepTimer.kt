package com.veritas.reader

import kotlin.math.ceil

enum class VeritasSleepTimerAction(val label: String) {
    PAUSE("Pause playback"),
    STOP("Stop playback");

    companion object {
        fun fromName(value: String?): VeritasSleepTimerAction =
            entries.firstOrNull { it.name == value } ?: PAUSE
    }
}

data class VeritasSleepTimerRequest(
    val durationMillis: Long,
    val action: VeritasSleepTimerAction,
    val stopAtEndOfSection: Boolean = false
) {
    init {
        if (!stopAtEndOfSection) {
            require(durationMillis in MIN_DURATION_MILLIS..MAX_DURATION_MILLIS) {
                "Sleep timer duration must be between 1 minute and 12 hours."
            }
        }
    }

    fun endsAt(nowMillis: Long = System.currentTimeMillis()): Long =
        nowMillis + durationMillis

    companion object {
        const val MIN_DURATION_MILLIS: Long = 60_000L
        const val MAX_DURATION_MILLIS: Long = 12L * 60L * 60L * 1000L
    }
}

data class VeritasSleepTimerSnapshot(
    val durationMillis: Long,
    val endsAtMillis: Long,
    val action: VeritasSleepTimerAction,
    val stopAtEndOfSection: Boolean = false
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        if (stopAtEndOfSection) 0L else (endsAtMillis - nowMillis).coerceAtLeast(0L)

    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        stopAtEndOfSection || remainingMillis(nowMillis) > 0L

    fun menuLabel(nowMillis: Long = System.currentTimeMillis()): String =
        if (stopAtEndOfSection) "Sleep timer • End of section"
        else "Sleep timer • ${VeritasSleepTimerFormatter.formatRemaining(remainingMillis(nowMillis))}"

    /** [menuLabel] in the reader's language. */
    fun menuLabel(context: android.content.Context, nowMillis: Long = System.currentTimeMillis()): String =
        if (stopAtEndOfSection) AppText.get(context, R.string.timer_label_end_of_section)
        else AppText.get(context, R.string.timer_label_remaining, VeritasSleepTimerFormatter.formatRemaining(context, remainingMillis(nowMillis)))
}

object VeritasSleepTimerPresets {
    val durationsMillis: List<Long> = listOf(5L, 10L, 15L, 30L, 45L, 60L)
        .map { it * 60L * 1000L }
}

object VeritasSleepTimerFormatter {
    /** [formatDuration] in the reader's language and digits. */
    fun formatDuration(context: android.content.Context, durationMillis: Long): String {
        val text = AppText.context(context)
        val numbers = java.text.NumberFormat.getIntegerInstance(text.resources.configuration.locales[0]).apply { isGroupingUsed = false }
        val totalMinutes = ceil(durationMillis.coerceAtLeast(0L) / 60_000.0).toLong()
        if (totalMinutes < 60L) return text.getString(R.string.timer_minutes, numbers.format(totalMinutes))
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes == 0L) text.getString(R.string.timer_hours, numbers.format(hours))
        else text.getString(R.string.timer_hours_minutes, numbers.format(hours), numbers.format(minutes))
    }

    /** [formatRemaining] in the reader's language and digits. */
    fun formatRemaining(context: android.content.Context, remainingMillis: Long): String {
        val totalSeconds = ceil(remainingMillis.coerceAtLeast(0L) / 1000.0).toLong()
        if (totalSeconds / 60L >= 60L) return formatDuration(context, remainingMillis)
        val locale = AppText.context(context).resources.configuration.locales[0]
        return String.format(locale, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
    }

    fun formatDuration(durationMillis: Long): String {
        val totalMinutes = ceil(durationMillis.coerceAtLeast(0L) / 60_000.0).toLong()
        if (totalMinutes < 60L) return "$totalMinutes min"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
    }

    fun formatRemaining(remainingMillis: Long): String {
        val totalSeconds = ceil(remainingMillis.coerceAtLeast(0L) / 1000.0).toLong()
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes >= 60L) {
            formatDuration(remainingMillis)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }
}
