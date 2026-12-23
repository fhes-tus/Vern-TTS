package com.veritas.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun DocumentRepository.recordAppOpen(nowMillis: Long = System.currentTimeMillis()): ReaderTrackerSnapshot {
    synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val key = trackerDateKey(nowMillis)
        val updated = loadTrackerDays().toMutableMap()
        val current = updated[key] ?: ReaderTrackerDay(dateKey = key)
        updated[key] = current.copy(appOpenCount = maxOf(current.appOpenCount, 1))
        saveTrackerDays(updated.values)
        // Books already read to the end before reading counted as finishing them. Once only, so a real finish is never
        // taken for a guessed one, and a book the reader marked as not finished stays that way.
        if (!prefs.getBoolean("finish_dates_fixed_v1", false)) {
            val stored = loadTrackerCompletions()
            val documents = loadDocumentsForTracker()
            val known = ReaderTrackerMath.undateGuessedFinishes(stored, documents)
            val missing = ReaderTrackerMath.missingCompletions(documents, known)
            if (missing.isNotEmpty() || known != stored) saveTrackerCompletions(known + missing)
            prefs.edit { putBoolean("finish_dates_fixed_v1", true) }
        }
    }
    return loadReaderTrackerSnapshot(nowMillis) // Only reads, and takes long with years of sessions.
}

fun DocumentRepository.recordUsageDuration(durationMillis: Long, endMillis: Long = System.currentTimeMillis()): ReaderTrackerSnapshot = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val cleanDuration = durationMillis.coerceIn(0L, DocumentRepository.MAX_TRACKER_SESSION_MILLIS)
    if (cleanDuration <= 0L) return@synchronized loadReaderTrackerSnapshot(endMillis)
    val allocation = linkedMapOf<String, Long>()
    allocation.addDurationByDate(endMillis - cleanDuration, cleanDuration, ZoneId.systemDefault())
    val updated = loadTrackerDays().toMutableMap()
    allocation.forEach { (key, usedMillis) ->
        val current = updated[key] ?: ReaderTrackerDay(dateKey = key)
        updated[key] = current.copy(
            appOpenCount = maxOf(current.appOpenCount, 1),
            usageMillis = current.usageMillis + usedMillis
        )
    }
    saveTrackerDays(updated.values)
    return@synchronized loadReaderTrackerSnapshot(endMillis)
}

fun DocumentRepository.recordDocumentProgress(document: SavedDocument, nowMillis: Long = System.currentTimeMillis()): ReaderTrackerSnapshot {
    // Progress/seek alone does not prove reading or completion. Completion is explicit or actual playback end.
    return loadReaderTrackerSnapshot(nowMillis)
}

fun DocumentRepository.loadReaderTrackerSnapshot(nowMillis: Long = System.currentTimeMillis()): ReaderTrackerSnapshot {
    val days = loadTrackerDays().values.sortedBy { it.dateKey }
    val todayKey = trackerDateKey(nowMillis)
    val sessions = loadReadingSessions()
    val datesOf = sessions.associate { it.id to it.millisByDate() } // Time zone work for every span; do it once.
    fun totals(mode: ReadingSessionMode): Map<String, Long> {
        val totals = mutableMapOf<String, Long>()
        sessions.filter { it.mode == mode }.forEach { session -> datesOf.getValue(session.id).forEach { (day, millis) ->
            totals[day] = (totals[day] ?: 0) + millis
        } }
        return totals
    }
    val reading = totals(ReadingSessionMode.READING)
    val listening = totals(ReadingSessionMode.LISTENING)
    val legacy = days.filter { it.readingMillis > 0 }.associate { it.dateKey to it.readingMillis }
    val combined = (reading.keys + listening.keys + legacy.keys).associateWith { (reading[it] ?: 0) + (listening[it] ?: 0) + (legacy[it] ?: 0) }
    // Older releases recorded reading-day markers without a duration. Preserve
    // those earned days for streaks/the calendar; unknown minutes stay unknown.
    // App opens alone still do not qualify, and measured totals remain unchanged.
    val readingDateKeys = combined.filterValues { it > 0 }.keys +
        days.filter { it.readDocumentIds.isNotEmpty() }.map { it.dateKey }
    val openedDateKeys = days
        .filter { it.appOpenCount > 0 || it.usageMillis > 0L }
        .map { it.dateKey }
        .toSet()
    val restored = loadRestoredStreakDays()
    val streakDays = readingDateKeys + restored
    val weekKeys = trackerWeekKeys(nowMillis)
    val lastWeekKeys = trackerWeekKeys(nowMillis - 7L * 86_400_000L)
    val documentsById = loadDocumentsForTracker().associateBy { it.id }
    val pace = ReadingPace.measure(sessions, documentsById).also { ReadingPace.wordsPerMinute = it }
    val (weeklyUsage, weeklyAverage) = ReaderTrackerMath.weeklyUsage(days, weekKeys)
    val daysByKey = days.associateBy { it.dateKey }
    val weeklyUsageByDay = weekKeys.map { key -> daysByKey[key]?.usageMillis ?: 0L }
    // Last 8 weeks of Monday-first daily totals for the swipeable weekly chart,
    // ordered oldest -> newest so the chart defaults to the current (last) week.
    val weeksToShow = 8
    val weeklyHistory = (weeksToShow - 1 downTo 0).map { offset ->
        val weekTime = Calendar.getInstance().apply { timeInMillis = nowMillis; add(Calendar.WEEK_OF_YEAR, -offset) }.timeInMillis
        val keys = trackerWeekKeys(weekTime)
        val values = keys.map { daysByKey[it]?.usageMillis ?: 0L }
        val label = when (offset) {
            0 -> "This week"
            1 -> "Last week"
            else -> trackerWeekRangeLabel(keys.first(), keys.last())
        }
        WeekBars(label = label, values = values, totalMillis = values.sum(), isCurrentWeek = offset == 0)
    }
    val readingWeeks = weeklyHistory.mapIndexed { index, week ->
        val weekTime = Calendar.getInstance().apply { timeInMillis = nowMillis; add(Calendar.WEEK_OF_YEAR, -(weeksToShow - 1 - index)) }.timeInMillis
        val values = ReaderTrackerMath.dayTotals(trackerWeekKeys(weekTime), combined, emptyMap())
        week.copy(values = values, totalMillis = values.sum())
    }
    val readThisWeek = (sessions.filter { datesOf.getValue(it.id).any { (date, duration) -> date in weekKeys && duration > 0 } }
        .map { it.documentId } + weekKeys.flatMap { key -> daysByKey[key]?.readDocumentIds.orEmpty() }).toSet().size
    val completions = loadTrackerCompletions()
    FinishedBooks.ids = completions.mapTo(HashSet()) { it.documentId }
    val completedThisMonth = ReaderTrackerMath.monthCompletionCount(
        completions = completions,
        monthPrefix = trackerDateKey(nowMillis).take(7),
        dateKeyFor = ::trackerDateKey
    )
    return ReaderTrackerSnapshot(
        currentStreak = ReaderTrackerMath.currentStreak(streakDays, todayKey),
        longestStreak = ReaderTrackerMath.longestStreak(streakDays),
        weeklyUsageMillis = weeklyUsage,
        weeklyAverageMillis = weeklyAverage,
        documentsReadThisWeek = readThisWeek,
        documentsCompletedThisMonth = completedThisMonth,
        weeklyUsageByDay = weeklyUsageByDay,
        weeklyHistory = weeklyHistory,
        recentCompletions = completions.sortedByDescending { it.completedAt }.take(8),
        activeDateKeys = readingDateKeys,
        openedDateKeys = openedDateKeys,
        readingMillisByDate = combined,
        weeklyReadingMillis = weekKeys.sumOf { combined[it] ?: 0 },
        sessions = sessions,
        measuredReadingMillisByDate = reading,
        listeningMillisByDate = listening,
        legacyReadingMillisByDate = legacy,
        // The latest finish of each book.
        completionDates = completions.sortedBy { it.completedAt }.associate { it.documentId to it.completedAt },
        readingWeeks = readingWeeks,
        restoredDateKeys = restored,
        restoreGap = ReaderTrackerMath.restorableGap(streakDays, todayKey),
        restoresLeftThisMonth = streakRestoresLeft(nowMillis),
        readingWordsPerMinute = pace,
        peakHour = peakReadingHour(sessions, nowMillis - 30L * 86_400_000L),
        lastWeekReadingMillis = lastWeekKeys.sumOf { combined[it] ?: 0 },
        daysReadThisWeek = weekKeys.count { it in readingDateKeys },
        goal = loadReadingGoal()?.let { ReadingGoals.progress(it, completions, combined, java.time.LocalDate.parse(todayKey)) }
    )
}

internal const val STREAK_RESTORED_DAYS = "streak_restored_days"
internal const val STREAK_RESTORES = "streak_restores"
internal const val READING_GOAL = "reading_goal"
internal const val STREAK_RESTORES_PER_MONTH = 2

internal fun DocumentRepository.loadRestoredStreakDays(): Set<String> = prefs.getStringSet(STREAK_RESTORED_DAYS, emptySet()).orEmpty()

/** How many restores are left in the calendar month of [nowMillis] (the owner allows two). */
internal fun DocumentRepository.streakRestoresLeft(nowMillis: Long): Int {
    val month = trackerDateKey(nowMillis).take(7)
    val used = prefs.getStringSet(STREAK_RESTORES, emptySet()).orEmpty().count { it.startsWith(month) }
    return (STREAK_RESTORES_PER_MONTH - used).coerceAtLeast(0)
}

/** Fills the missed days that broke the streak, if one of this month's restores is left. Returns whether it did. */
fun DocumentRepository.restoreStreak(nowMillis: Long = System.currentTimeMillis()): Boolean = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val snapshot = loadReaderTrackerSnapshot(nowMillis)
    if (!snapshot.canRestoreStreak) return@synchronized false
    val uses = prefs.getStringSet(STREAK_RESTORES, emptySet()).orEmpty()
    prefs.edit()
        .putStringSet(STREAK_RESTORED_DAYS, loadRestoredStreakDays() + snapshot.restoreGap)
        .putStringSet(STREAK_RESTORES, uses + "${trackerDateKey(nowMillis)}#${nowMillis}")
        .commit()
        .also { if (it) updateVeritasWidgets(appContext) }
}

fun DocumentRepository.loadReadingGoal(): ReadingGoal? = prefs.getString(READING_GOAL, null)?.let { stored ->
    val (kind, target) = stored.split(':').takeIf { it.size == 2 } ?: return null
    val goalKind = runCatching { ReadingGoalKind.valueOf(kind) }.getOrNull() ?: return null
    target.toIntOrNull()?.takeIf { it > 0 }?.let { ReadingGoal(goalKind, it) }
}

fun DocumentRepository.saveReadingGoal(goal: ReadingGoal?) {
    prefs.edit().apply { if (goal == null) remove(READING_GOAL) else putString(READING_GOAL, "${goal.kind.name}:${goal.target}") }.commit()
}

/** A month ("2026-12") or a year ("2026") of reading for the review card. */
fun DocumentRepository.readingReview(period: String, snapshot: ReaderTrackerSnapshot): ReadingReview {
    return ReadingReviews.build(period, snapshot.sessions, snapshot.activeDateKeys, loadTrackerCompletions(),
        legacyMillisByDate = snapshot.legacyReadingMillisByDate)
}

/**
 * The last sentence of [document] was reached, read or heard. It counts as finishing the book only when enough time was
 * spent in it, so jumping to the end does not. A book read again counts again, more than 30 days after the last finish.
 */
internal fun DocumentRepository.recordEndReached(document: SavedDocument, nowMillis: Long = System.currentTimeMillis()) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val completions = loadTrackerCompletions()
    val last = completions.filter { it.documentId == document.id }.maxOfOrNull { it.completedAt }
    if (last != null && nowMillis - last <= 30L * 86_400_000L) return@synchronized
    val spent = loadReadingSessions().filter { it.documentId == document.id && it.startedAt > (last ?: 0L) }.sumOf { it.activeMillis }
    // With only a hand-started timer most reading is never measured, so time says nothing.
    if (loadReadingTimerSettings().explicitOnly || ReaderTrackerMath.readRatherThanSkipped(spent, document.charCount))
        saveTrackerCompletions(completions + ReaderTrackerCompletion(document.id, document.title, nowMillis))
}

/** Marks a book finished at [finishedAt], replacing its latest finish, or not finished at all when that is null. */
internal fun DocumentRepository.setFinished(documentId: String, title: String, finishedAt: Long?) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val (own, others) = loadTrackerCompletions().partition { it.documentId == documentId }
    saveTrackerCompletions(others + if (finishedAt == null) emptyList()
        else own.sortedBy { it.completedAt }.dropLast(1) + ReaderTrackerCompletion(documentId, title, finishedAt))
}

/** Books with a recorded finish, for the word "Finished" on the shelves. */
object FinishedBooks { var ids by androidx.compose.runtime.mutableStateOf(emptySet<String>()) }

fun DocumentRepository.loadTrackerDays(): Map<String, ReaderTrackerDay> {
    val raw = prefs.getString(DocumentRepository.KEY_TRACKER_DAYS, "[]") ?: "[]"
    val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    val days = linkedMapOf<String, ReaderTrackerDay>()
    for (i in 0 until array.length()) {
        val day = array.optJSONObject(i)?.let(ReaderTrackerDay::fromJson) ?: continue
        if (day.dateKey.isNotBlank()) days[day.dateKey] = day
    }
    return days
}

fun DocumentRepository.saveTrackerDays(days: Collection<ReaderTrackerDay>) {
    val array = JSONArray()
    days.sortedByDescending { it.dateKey }
        .take(DocumentRepository.MAX_TRACKER_DAYS)
        .sortedBy { it.dateKey }
        .forEach { array.put(it.toJson()) }
    prefs.edit { putString(DocumentRepository.KEY_TRACKER_DAYS, array.toString()) }
    updateVeritasWidgets(appContext)
}

internal fun DocumentRepository.loadTrackerCompletions(): List<ReaderTrackerCompletion> {
    val raw = prefs.getString(DocumentRepository.KEY_TRACKER_COMPLETIONS, "[]") ?: "[]"
    val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    val completions = mutableListOf<ReaderTrackerCompletion>()
    val seen = mutableSetOf<String>()
    for (i in 0 until array.length()) {
        val completion = array.optJSONObject(i)?.let(ReaderTrackerCompletion::fromJson) ?: continue
        if (completion.documentId.isNotBlank() && seen.add(completion.documentId + "@" + trackerDateKey(completion.completedAt))) completions.add(completion)
    }
    return completions
}

internal fun DocumentRepository.saveTrackerCompletions(completions: List<ReaderTrackerCompletion>) {
    val array = JSONArray()
    completions.sortedByDescending { it.completedAt }
        .distinctBy { it.documentId + "@" + trackerDateKey(it.completedAt) }
        .take(DocumentRepository.MAX_TRACKER_COMPLETIONS)
        .forEach { array.put(it.toJson()) }
    prefs.edit { putString(DocumentRepository.KEY_TRACKER_COMPLETIONS, array.toString()) }
    FinishedBooks.ids = completions.mapTo(HashSet()) { it.documentId }
    updateVeritasWidgets(appContext)
}

internal fun trackerDateKey(timestamp: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestamp))

internal fun trackerWeekRangeLabel(startKey: String, endKey: String): String {
    val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val out = SimpleDateFormat("MMM d", Locale.getDefault())
    return runCatching {
        val start = parser.parse(startKey)
        val end = parser.parse(endKey)
        if (start != null && end != null) "${out.format(start)} – ${out.format(end)}" else startKey
    }.getOrDefault(startKey)
}

internal fun trackerWeekKeys(timestamp: Long): List<String> {
    val cursor = Calendar.getInstance().apply {
        timeInMillis = timestamp
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        while (get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) {
            add(Calendar.DAY_OF_YEAR, -1)
        }
    }
    return List(7) {
        val key = trackerDateKey(cursor.timeInMillis)
        cursor.add(Calendar.DAY_OF_YEAR, 1)
        key
    }
}
