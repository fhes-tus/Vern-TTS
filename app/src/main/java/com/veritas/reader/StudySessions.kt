package com.veritas.reader

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * One sitting with a deck. A rating moves a card's date once; going over it again in the same
 * sitting is practice and leaves the date alone.
 */
internal data class CardSession(
    val deck: List<String>,
    val round: List<String> = deck,
    val index: Int = 0,
    val results: Map<String, String> = emptyMap(),
    val scheduled: Set<String> = emptySet()
) {
    val current: String? get() = round.getOrNull(index)
    val finished: Boolean get() = index >= round.size
    val toGoOver: List<String> get() = deck.filter { results[it] == null || results[it] == SpacedRepetitionScheduler.BUCKET_AGAIN }

    fun at(next: Int) = copy(index = next.coerceIn(0, round.size))
    fun rate(id: String, recall: String) = copy(results = results + (id to recall), scheduled = scheduled + id, index = (index + 1).coerceAtMost(round.size))
    fun again() = toGoOver.let { copy(round = it, index = 0, results = results - it.toSet()) }
    fun without(id: String) = CardSession(deck - id, round - id, index, results - id, scheduled - id).at(index)

    fun toJson(): JSONObject = JSONObject().put("deck", JSONArray(deck)).put("round", JSONArray(round)).put("index", index)
        .put("results", JSONObject(results)).put("scheduled", JSONArray(scheduled))

    companion object {
        fun fromJson(json: JSONObject) = CardSession(json.strings("deck"), json.strings("round"), json.optInt("index"),
            json.optJSONObject("results")?.let { all -> all.keys().asSequence().associateWith(all::optString) }.orEmpty(), json.strings("scheduled").toSet())

        /** The sitting that was left, if these cards are still part of it; otherwise a new one. */
        fun open(cards: List<String>, saved: JSONObject?): CardSession =
            saved?.let(::fromJson)?.takeIf { !it.finished && it.deck.containsAll(cards) } ?: CardSession(cards)
    }
}

/** One go at a quiz. [order] holds the questions of this go: all of them, or only the missed ones. */
internal data class QuizRun(
    val order: List<Int>,
    val at: Int = 0,
    /** What was answered, by question; an answer is here once it has been checked. */
    val answers: Map<Int, String> = emptyMap(),
    val flagged: Set<Int> = emptySet(),
    val skipped: Set<Int> = emptySet()
) {
    val finished: Boolean get() = at >= order.size
    fun right(questions: List<QuizQuestion>): Int = order.count { answers[it] == questions[it].answer }
    fun missed(questions: List<QuizQuestion>): List<Int> = order.filter { answers[it] != questions[it].answer }

    fun toJson(): JSONObject = JSONObject().put("order", JSONArray(order)).put("at", at)
        .put("answers", JSONObject().apply { answers.forEach { (index, answer) -> put(index.toString(), answer) } })
        .put("flagged", JSONArray(flagged)).put("skipped", JSONArray(skipped))

    companion object {
        /** The go that was left, if it still fits the quiz; otherwise a new one. */
        fun open(size: Int, saved: JSONObject?): QuizRun = saved?.let { json ->
            fun ints(name: String) = json.optJSONArray(name)?.let { list -> List(list.length()) { list.optInt(it, -1) } }.orEmpty()
            QuizRun(ints("order"), json.optInt("at"),
                json.optJSONObject("answers")?.let { all -> all.keys().asSequence().associate { (it.toIntOrNull() ?: -1) to all.optString(it) } }.orEmpty(),
                ints("flagged").toSet(), ints("skipped").toSet())
        }?.takeIf { run -> !run.finished && (run.order + run.answers.keys).all { it in 0 until size } } ?: QuizRun(List(size) { it })
    }
}

private fun JSONObject.strings(name: String): List<String> = optJSONArray(name)?.let { list -> List(list.length()) { list.optString(it) } }.orEmpty()

/** Practice that was left in the middle, so it goes on at the same card or question. */
internal class StudySessions(context: Context) {
    private val prefs = context.getSharedPreferences("study_sessions", Context.MODE_PRIVATE)
    fun load(key: String): JSONObject? = prefs.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun save(key: String, session: JSONObject?) = prefs.edit { if (session == null) remove(key) else putString(key, session.toString()) }
}
