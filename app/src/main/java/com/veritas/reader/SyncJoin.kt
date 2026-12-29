package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject

/** The shared list of items, "card:<id>" and so on. What each item holds: `docs/vern-sync.md`. */
internal typealias SyncItems = Map<String, JSONObject>

/** What a sync will change, for the reader to see before the first one. */
internal data class SyncSummary(val toPhone: Map<String, Int>, val toPc: Map<String, Int>, val both: Int)

/**
 * Joins the list of this phone with the list of the PC. Both are compared with [base], the list after the last sync, so
 * something that is missing on one side was deleted there only when it was in [base]. Never swaps one list for the other.
 */
internal object SyncJoin {
    private const val DAY = 86_400_000L

    fun join(phone: SyncItems, pc: SyncItems, base: SyncItems): SyncItems {
        val joined = sortedMapOf<String, JSONObject>()
        for (key in phone.keys + pc.keys) {
            val mine = phone[key]
            val theirs = pc[key]
            val before = base[key]
            val item = when {
                mine != null && theirs != null -> merge(key.substringBefore(':'), before, mine, theirs)
                // Deleted on the other side, unless this side changed it since: then the change stays.
                before != null && same(mine ?: theirs, before) -> null
                else -> mine ?: theirs
            }
            if (item != null) joined[key] = item
        }
        // Both devices saw the end of the same book: it was read once. Read again after a month counts again.
        joined.filterKeys { it.startsWith("done:") }.values.groupBy { it.optString("book") }.values.forEach { all ->
            var last: Long? = null
            all.sortedBy { it.optLong("at") }.forEach { done ->
                val key = "done:" + done.optString("book") + "@"
                val twin = last?.let { done.optLong("at") - it <= 30 * DAY } == true
                if (twin) joined.entries.removeAll { it.key.startsWith(key) && it.value === done && it.key !in base } else last = done.optLong("at")
            }
        }
        return joined
    }

    private fun merge(kind: String, before: JSONObject?, phone: JSONObject, pc: JSONObject): JSONObject {
        if (same(phone, pc) || (before != null && same(pc, before))) return phone
        if (before != null && same(phone, before)) return pc
        val phoneIsNewer = time(phone) >= time(pc)
        val newer = if (phoneIsNewer) phone else pc
        when (kind) {
            "place" -> {
                // A book that one device only has, without a word read, does not take the place of the other away.
                if (before == null) listOf(phone, pc).singleOrNull { it.optInt("part") > 0 }?.let { return it }
                return newer
            }
            "session" -> return newer
        }
        val result = JSONObject()
        val old = before ?: JSONObject()
        for (field in (phone.fields() + pc.fields() + old.fields()).distinct()) {
            val a = phone.value(field)
            val b = pc.value(field)
            val o = old.value(field)
            result.put(field, when {
                same(a, b) || same(b, o) -> a
                same(a, o) -> b
                // Before the first sync the two sides never spoke: what only one of them knows, both know now.
                before == null && kind == "book" && (a == null || a == "") -> b
                before == null && (kind == "book" && (b == null || b == "") || field == "color" && b == null) -> a
                before == null && field == "color" && a == null -> b
                field in LARGEST -> maxOf((a as? Number)?.toLong() ?: 0L, (b as? Number)?.toLong() ?: 0L)
                field in EITHER && before == null || kind == "day" -> a == true || b == true
                field == "content" || field == "note" || field == "text" -> bothTexts(newer.optString(field), (if (phoneIsNewer) pc else phone).optString(field))
                field == "tries" -> bothTries(a as? JSONArray, b as? JSONArray)
                field == "sched" -> if (reviewed(a) >= reviewed(b)) a else b
                field == "books" -> bothLists(newer.optJSONArray(field), (if (phoneIsNewer) pc else phone).optJSONArray(field), o as? JSONArray)
                else -> newer.value(field)
            } ?: JSONObject.NULL)
        }
        // A note put in the trash here and edited there stays out of the trash.
        if (kind == "note" && !same(phone.value("content"), pc.value("content")) && phone.isNull("deleted") != pc.isNull("deleted")) result.put("deleted", JSONObject.NULL)
        return result
    }

    private val LARGEST = setOf("updated", "opens", "usage", "ms", "best")
    private val EITHER = setOf("favorite", "excluded")

    private fun time(item: JSONObject) = maxOf(item.optLong("at"), item.optLong("updated"))
    /** When a card was last rated: a review sets the next one [days] later. */
    private fun reviewed(sched: Any?) = (sched as? JSONObject)?.let { it.optLong("due") - it.optLong("days") * DAY } ?: 0L

    private fun bothTexts(newer: String, older: String): String = when {
        older.isBlank() || older.trim() in newer -> newer
        newer.isBlank() || newer.trim() in older -> older
        else -> newer.trimEnd() + "\n\n———\n\n" + older.trimStart()
    }
    private fun bothTries(a: JSONArray?, b: JSONArray?) = JSONArray((a.objects() + b.objects()).distinctBy { it.optLong("at") }.sortedBy { it.optLong("at") })
    /** Every book that is on one of the lists and was not taken off the other. */
    private fun bothLists(newer: JSONArray?, older: JSONArray?, before: JSONArray?): JSONArray {
        fun books(list: JSONArray?) = list.objects().associateBy { it.optString("book") }
        val (a, b, o) = Triple(books(newer), books(older), books(before))
        return JSONArray((a + (b - a.keys)).filterKeys { it !in o || (it in a && it in b) }.values.toList())
    }

    /** Items that both devices made for themselves before they knew each other: this phone's key to the PC's. */
    fun twins(phone: SyncItems, pc: SyncItems, base: SyncItems): Map<String, String> {
        val free = pc.filterKeys { it !in phone && it !in base }.entries.groupByTo(hashMapOf()) { sign(it.key, it.value) }
        return phone.filterKeys { it !in pc && it !in base }.mapNotNull { (key, item) ->
            val sign = sign(key, item) ?: return@mapNotNull null
            free[sign]?.removeFirstOrNull()?.let { key to it.key }
        }.toMap()
    }

    /**
     * Marks of the PC that say what a mark of this phone says about the same words. An earlier backup of this phone, opened on
     * the PC, left one for each sentence; the phone has one for the whole selection.
     */
    fun covered(phone: SyncItems, pc: SyncItems, base: SyncItems): Set<String> {
        fun marks(items: SyncItems) = items.filterKeys { it.startsWith("mark:") }
        val here = marks(phone).values.groupBy { it.optString("book") }.mapValues { (_, all) -> all.map { it to letters(it.optString("words")) } }
        val texts = phone.filterKeys { it.startsWith("booknote:") }.values.associate { it.optString("book") to letters(it.optString("text")) }
        return marks(pc).filter { (key, mark) ->
            val book = mark.optString("book")
            val words = letters(mark.optString("words"))
            val note = letters(mark.optString("note"))
            key !in phone && key !in base && words.isNotEmpty() && ((note.isNotEmpty() && note == texts[book]) || here[book].orEmpty().any { (mine, all) ->
                mine.optString("kind") == mark.optString("kind") && letters(mine.optString("note")) == note && words in all
            })
        }.keys
    }

    private fun sign(key: String, item: JSONObject): String? {
        fun of(vararg parts: String) = (listOf(key.substringBefore(':')) + parts.map(::letters)).joinToString("|").takeIf { parts.any(String::isNotBlank) }
        val book = item.optString("book")
        return when (key.substringBefore(':')) {
            "note" -> of(item.optString("title"), item.optString("content"))
            "notebook" -> of(item.optString("name"))
            "list" -> of(item.optString("title"))
            "card" -> of(item.optString("front"), item.optString("back"))
            "quiz" -> of(item.optString("title"), *item.optJSONArray("questions").objects().map { it.optString("question") + it.optString("answer") }.toTypedArray())
            "mark" -> of(book, item.optString("kind"), item.optString("note"), item.optString("words")).takeIf { item.optString("words").isNotBlank() }
            else -> null
        }
    }

    fun summary(phone: SyncItems, pc: SyncItems, joined: SyncItems): SyncSummary {
        fun new(old: SyncItems) = joined.filter { (key, item) -> !same(old[key], item) }.keys.groupingBy { it.substringBefore(':') }.eachCount()
        return SyncSummary(new(phone), new(pc), joined.keys.count { it.startsWith("book:") && it in phone && it in pc })
    }

    /** Equal in content, however the numbers and the order of the fields are written. */
    fun same(a: Any?, b: Any?): Boolean = canonical(a) == canonical(b)
    private fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.fields().sorted().joinToString(",", "{", "}") { name -> canonical(value.value(name)).let { if (it == "null") "" else "$name:$it" } }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
        is Number -> value.toLong().toString()
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    /** Only the letters and digits, as `letters` in sync.rs on the PC: spaces, hyphens and quotes differ between the two apps. */
    fun letters(text: String): String = buildString(text.length) {
        var at = 0
        while (at < text.length) {
            val sign = text.codePointAt(at)
            at += Character.charCount(sign)
            val kind = Character.getType(sign).toByte()
            if (Character.isAlphabetic(sign) || kind == Character.DECIMAL_DIGIT_NUMBER || kind == Character.LETTER_NUMBER || kind == Character.OTHER_NUMBER)
                appendCodePoint(Character.toLowerCase(sign))
        }
    }
}

internal fun JSONObject.fields(): List<String> = keys().asSequence().toList()
internal fun JSONObject.value(field: String): Any? = opt(field).takeIf { it != JSONObject.NULL }
internal fun JSONArray?.objects(): List<JSONObject> = this?.let { (0 until it.length()).mapNotNull(it::optJSONObject) }.orEmpty()

/** Finds words in a book whose sentences may be cut in other places than where they came from. */
internal class WordFinder(chunks: List<String>) {
    private val starts = IntArray(chunks.size)
    private val letters = buildString { chunks.forEachIndexed { i, chunk -> starts[i] = length; append(SyncJoin.letters(chunk)) } }

    private fun sentence(at: Int): Int = starts.binarySearch(at).let { found ->
        // Sentences without a letter begin where the next one does; the last of them has the words.
        if (found < 0) -found - 2 else (found until starts.size).takeWhile { starts[it] == at }.last()
    }.coerceAtLeast(0)

    /** First and last sentence of [words]; of several places the one nearest to [part] of 10,000. */
    fun find(words: String, part: Int): IntRange? {
        val wanted = SyncJoin.letters(words).ifEmpty { return null }
        val near = (letters.length.toLong() * part.coerceIn(0, 10_000) / 10_000).toInt()
        nearest(wanted, near)?.let { return sentence(it)..sentence(it + wanted.length - 1) }
        val head = wanted.take(60)
        return if (head.length < 20) null else nearest(head, near)?.let { sentence(it)..sentence(it) }
    }
    private fun nearest(needle: String, near: Int): Int? {
        val after = letters.indexOf(needle, near).takeIf { it >= 0 }
        val before = letters.lastIndexOf(needle, near).takeIf { it >= 0 }
        return listOfNotNull(before, after).minByOrNull { kotlin.math.abs(it - near) }
    }
}
