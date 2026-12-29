package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

data class Flashcard(
    val front: String,
    val back: String,
    /** Page this was taken from, so the card can open the book there. */
    val page: Int? = null
)

data class QuizQuestion(
    val question: String,
    val answer: String,
    val options: List<String>,
    val explanation: String = "",
    val attachments: List<ManagedAttachment> = emptyList(),
    /** Page this was taken from, so the answer can open the book there. */
    val page: Int? = null
) {
    val isPlayable: Boolean get() = question.isNotBlank() && options.size >= 2 &&
        options.all { it.isNotBlank() } && options.distinct().size == options.size && answer in options

    fun toJson(): JSONObject = JSONObject()
        .put("question", question)
        .put("answer", answer)
        .put("options", JSONArray(options))
        .put("explanation", explanation)
        .put("attachments", JSONArray().apply { attachments.forEach { put(it.toJson()) } })
        .apply { if (page != null) put("page", page) }

    companion object {
        fun fromJson(json: JSONObject): QuizQuestion {
            val optArray = json.optJSONArray("options") ?: JSONArray()
            val opts = mutableListOf<String>()
            for (i in 0 until optArray.length()) {
                opts.add(optArray.optString(i))
            }
            return QuizQuestion(
                question = json.optString("question", ""),
                answer = json.optString("answer", ""),
                options = opts,
                explanation = json.optString("explanation", ""),
                attachments = ManagedAttachment.list(json.optJSONArray("attachments")),
                page = json.optInt("page", 0).takeIf { it > 0 }
            )
        }
    }
}

/** One finished go at a quiz. */
data class QuizTry(val score: Int, val total: Int, val at: Long)

data class QuizSet(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val documentId: String = "",
    val questions: List<QuizQuestion>,
    val bestScore: Int = -1,
    val createdAtTimestamp: Long = System.currentTimeMillis(),
    val tries: List<QuizTry> = emptyList()
) {
    // Stored totals in older imports can disagree with the actual question list.
    val totalQuestions: Int get() = questions.size
    val isPlayable: Boolean get() = questions.isNotEmpty() && questions.all { it.isPlayable }

    /** Older versions stored percentages; current quizzes store correct-answer counts. */
    val calibratedBestScore: Int get() = when {
        bestScore < 0 -> -1
        totalQuestions == 0 -> 0
        bestScore > totalQuestions ->
            (bestScore.coerceAtMost(100) / 100f * totalQuestions).roundToInt().coerceIn(0, totalQuestions)
        else -> bestScore
    }

    fun toJson(): JSONObject {
        val qArray = JSONArray()
        questions.forEach { qArray.put(it.toJson()) }
        return JSONObject()
            .put("id", id)
            .put("title", title)
            .put("documentId", documentId)
            .put("questions", qArray)
            .put("bestScore", calibratedBestScore)
            .put("totalQuestions", totalQuestions)
            .put("createdAtTimestamp", createdAtTimestamp)
            .put("tries", JSONArray().apply {
                tries.forEach { put(JSONObject().put("score", it.score).put("total", it.total).put("at", it.at)) }
            })
    }

    companion object {
        fun fromJson(json: JSONObject): QuizSet {
            val qArray = json.optJSONArray("questions") ?: JSONArray()
            val qList = mutableListOf<QuizQuestion>()
            for (i in 0 until qArray.length()) {
                val qObj = qArray.optJSONObject(i) ?: continue
                qList.add(QuizQuestion.fromJson(qObj))
            }
            return QuizSet(
                id = json.optString("id", UUID.randomUUID().toString()),
                title = json.optString("title", "Untitled Quiz"),
                documentId = json.optString("documentId", ""),
                questions = qList,
                bestScore = json.optInt("bestScore", -1),
                createdAtTimestamp = json.optLong("createdAtTimestamp", System.currentTimeMillis()),
                tries = json.optJSONArray("tries")?.let { all ->
                    (0 until all.length()).mapNotNull { all.optJSONObject(it) }.map { QuizTry(it.optInt("score"), it.optInt("total"), it.optLong("at")) }
                }.orEmpty()
            )
        }
    }
}

/**
 * SuperMemo SM-2 Lite Spaced Repetition Scheduler.
 * Computes optimal review intervals (1d, 3d, 7d, 16d, 30d+) and tracks retention ease.
 */
object SpacedRepetitionScheduler {
    const val BUCKET_AGAIN = "again"
    const val BUCKET_HARD = "hard"
    const val BUCKET_GOOD = "good"
    const val BUCKET_EASY = "easy"

    fun rateCard(
        card: FlashcardProgress,
        rating: String,
        now: Long = System.currentTimeMillis()
    ): FlashcardProgress {
        val currentReps = card.repetitionCount
        val currentInterval = card.intervalDays
        val currentEase = card.easeFactor.coerceIn(1.3f, 3.0f)

        val newReps: Int
        val newInterval: Int
        val newEase: Float

        when (rating.lowercase()) {
            BUCKET_AGAIN -> {
                newReps = 0
                newInterval = 1
                newEase = (currentEase - 0.2f).coerceAtLeast(1.3f)
            }
            BUCKET_HARD -> {
                newReps = currentReps + 1
                newInterval = if (currentInterval <= 1) 1 else (currentInterval * 1.2f).roundToInt()
                newEase = (currentEase - 0.15f).coerceAtLeast(1.3f)
            }
            BUCKET_GOOD -> {
                newReps = currentReps + 1
                newInterval = when (currentReps) {
                    0 -> 1
                    1 -> 3
                    else -> (currentInterval * currentEase).roundToInt().coerceAtLeast(currentInterval + 1)
                }
                newEase = currentEase
            }
            BUCKET_EASY -> {
                newReps = currentReps + 1
                newInterval = when (currentReps) {
                    0 -> 3
                    1 -> 7
                    else -> (currentInterval * currentEase * 1.3f).roundToInt().coerceAtLeast(currentInterval + 2)
                }
                newEase = (currentEase + 0.15f).coerceAtMost(3.0f)
            }
            else -> return card
        }

        val nextDue = now + (newInterval.toLong() * 86_400_000L)

        return card.copy(
            recall = rating.lowercase(),
            nextReviewDueTimestamp = nextDue,
            intervalDays = newInterval,
            repetitionCount = newReps,
            easeFactor = newEase
        )
    }

    fun isDue(card: FlashcardProgress, now: Long = System.currentTimeMillis()): Boolean {
        return card.recall.isBlank() || card.nextReviewDueTimestamp <= now
    }

    /** Days until the card would come back if it were rated like this. */
    fun daysAfter(card: FlashcardProgress, rating: String): Int = rateCard(card, rating).intervalDays
}

/**
 * Universal Resilient Study Parser.
 * Seamlessly parses:
 * 1. Raw JSON arrays or objects from direct LLM generation
 * 2. Markdown tables (| Term | Definition |)
 * 3. Numbered bold term definitions (1. **Term**: Definition)
 * 4. Lenient multi-line Q/A pairs tolerant of conversational AI chatter and various prompt formats.
 */
object AiResultParser {

    private val frontMarkers = listOf("q:", "front:", "question:", "term:", "concept:", "prompt:")
    private val backMarkers = listOf("a:", "back:", "answer:", "definition:", "meaning:", "explanation:")
    private val optionRegex = Regex("""^\(?([A-Ha-h0-9])[).:\-]\s*(.+)$""")
    private val answerLineRegex = Regex("""^(?:correct\s*)?answer(?:\s*key)?\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val explanationRegex = Regex("""^(?:explanation|reason|why)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val pageLineRegex = Regex("""^\(?(?:page|p\.)\s*:?\s*(\d{1,5})\)?$""", RegexOption.IGNORE_CASE)
    private val listLineRegex = Regex("""^(?:[-*•]|\d+[.)])\s+(?!\*\*Q|Q:).+""")
    private val answerHeading = Regex("""^\W*(?:answers?|answer key|correct answers|key|solutions)\W*$""", RegexOption.IGNORE_CASE)
    private val answerInList = Regex("""(?:^|[\s,;])(\d{1,3})\s*[.):\-–]?\s*\(?([A-Ha-h]|true|false)\b\)?""", RegexOption.IGNORE_CASE)
    private val boldDefRegex = Regex("""^\s*(?:\d+[.)]|[-*•])\s*\*\*([^*]+)\*\*[:\s—–-]+(.+)$""")

    /** Strips markdown emphasis, list numbering, and stray bullets from a line. */
    fun cleanLine(raw: String): String = raw
        .replace(Regex("""\*\*|__|`"""), "")
        .replace(Regex("""^\s*(?:[-*•]|\d+[.)])\s*"""), "")
        .trim()

    // Numeric option labels are meaningful in a quiz, unlike list numbering in prose.
    private fun cleanQuizLine(raw: String): String = raw
        .replace(Regex("""\*\*|__|`"""), "")
        .replace(Regex("""^\s*[-*•]\s*"""), "")
        .trim()

    private fun resolveQuizAnswer(raw: String, options: Map<String, String>): String? {
        val answer = raw.trim()
        // Match the whole answer first: "Carbon" must not be interpreted as label C.
        options.values.firstOrNull { it.equals(answer, ignoreCase = true) }?.let { return it }
        val label = Regex("""^([A-Za-z0-9])(?:[).:\-]\s*(.*))?$""").matchEntire(answer) ?: return null
        val resolved = options[label.groupValues[1].uppercase()] ?: return null
        val trailingText = label.groupValues[2].trim()
        return resolved.takeIf { trailingText.isEmpty() || it.equals(trailingText, ignoreCase = true) }
    }

    private fun markerContent(line: String, markers: List<String>): String? {
        val cleaned = cleanLine(line)
        val lower = cleaned.lowercase()
        markers.forEach { marker ->
            if (lower.startsWith(marker)) return cleaned.substring(marker.length).trim()
        }
        return null
    }

    fun isLikelyQuiz(text: String): Boolean {
        val distinctOptions = mutableSetOf<Char>()
        var hasAnswerLine = false
        text.lineSequence().forEach { rawLine ->
            val line = cleanQuizLine(rawLine)
            val match = optionRegex.matchEntire(line)
            if (match != null) {
                val key = match.groupValues[1].uppercase().firstOrNull()
                if (key != null) {
                    val isAColon = (key == 'A' && (line.startsWith("A:", ignoreCase = true) || line.startsWith("Answer:", ignoreCase = true)))
                    if (!isAColon) {
                        distinctOptions.add(key)
                    }
                }
            }
            if (answerLineRegex.matches(line)) hasAnswerLine = true
        }
        val hasMultipleOptions = distinctOptions.contains('B') || distinctOptions.size >= 2
        // Numbered definitions also look like choices; a numeric quiz needs an answer marker.
        return hasMultipleOptions && (distinctOptions.any { it in 'A'..'D' } || hasAnswerLine)
    }

    fun parseFlashcards(text: String): List<Flashcard> {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return emptyList()

        // Strategy 1: JSON array or object detection
        parseFlashcardsFromJson(trimmed)?.let { if (it.isNotEmpty()) return it }

        // Tabs between two columns: Anki, Quizlet and anything copied out of a spreadsheet.
        DelimitedCards.read(trimmed, '\t')?.let { return it }

        // If the snippet is formatted as multiple choice options, it is a quiz, not flashcards
        if (isLikelyQuiz(trimmed)) return emptyList()

        // Strategy 2: Markdown table detection (| Term | Definition |)
        parseFlashcardsFromTable(trimmed).let { if (it.isNotEmpty()) return it }

        // Strategy 3: Numbered bold definitions (1. **Term**: Definition)
        parseFlashcardsFromBoldDefs(trimmed).let { if (it.isNotEmpty()) return it }

        // Strategy 4: Lenient line-by-line markers (Q: / A:)
        return parseFlashcardsFromMarkers(trimmed)
    }

    private fun parseFlashcardsFromJson(text: String): List<Flashcard>? {
        if (!text.contains('{') && !text.contains('[')) return null
        return runCatching {
            val cards = mutableListOf<Flashcard>()
            val jsonSnippet = extractJsonSubstring(text)
            if (jsonSnippet.startsWith("[")) {
                val array = JSONArray(jsonSnippet)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val front = obj.optString("front", "").ifBlank { obj.optString("question", "").ifBlank { obj.optString("term", "") } }
                    val back = obj.optString("back", "").ifBlank { obj.optString("answer", "").ifBlank { obj.optString("definition", "") } }
                    if (front.isNotBlank() && back.isNotBlank()) {
                        cards.add(Flashcard(front.trim(), back.trim(), obj.pageOrNull()))
                    }
                }
            } else if (jsonSnippet.startsWith("{")) {
                val obj = JSONObject(jsonSnippet)
                val array = obj.optJSONArray("flashcards") ?: obj.optJSONArray("cards") ?: obj.optJSONArray("deck")
                if (array != null) {
                    for (i in 0 until array.length()) {
                        val cardObj = array.optJSONObject(i) ?: continue
                        val front = cardObj.optString("front", "").ifBlank { cardObj.optString("question", "").ifBlank { cardObj.optString("term", "") } }
                        val back = cardObj.optString("back", "").ifBlank { cardObj.optString("answer", "").ifBlank { cardObj.optString("definition", "") } }
                        if (front.isNotBlank() && back.isNotBlank()) {
                            cards.add(Flashcard(front.trim(), back.trim(), cardObj.pageOrNull()))
                        }
                    }
                }
            }
            cards.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun parseFlashcardsFromTable(text: String): List<Flashcard> {
        val tableLines = text.lineSequence().map { it.trim() }.filter { it.startsWith("|") && it.endsWith("|") }.toList()
        if (tableLines.size < 2) return emptyList()

        val cards = mutableListOf<Flashcard>()
        val skipHeaderWords = setOf("front", "back", "term", "definition", "question", "answer", "concept", "meaning", "#")

        for (line in tableLines) {
            if (line.contains("---")) continue
            val cols = line.split("|").map { cleanLine(it) }.filter { it.isNotBlank() }
            if (cols.size >= 2) {
                val front = cols[0]
                val back = cols[1]
                if (skipHeaderWords.contains(front.lowercase()) && skipHeaderWords.contains(back.lowercase())) {
                    continue
                }
                cards.add(Flashcard(front, back))
            }
        }
        return cards
    }

    private fun parseFlashcardsFromBoldDefs(text: String): List<Flashcard> {
        val cards = mutableListOf<Flashcard>()
        text.lineSequence().forEach { rawLine ->
            val match = boldDefRegex.find(rawLine)
            if (match != null) {
                val front = cleanLine(match.groupValues[1])
                val back = cleanLine(match.groupValues[2])
                if (front.isNotBlank() && back.isNotBlank() && !front.equals("note", true) && !front.equals("tip", true)) {
                    cards.add(Flashcard(front, back))
                }
            }
        }
        return cards
    }

    private fun parseFlashcardsFromMarkers(text: String): List<Flashcard> {
        val cards = mutableListOf<Flashcard>()
        var front: String? = null
        var back = StringBuilder()
        var inBack = false
        var page: Int? = null

        fun flush() {
            val f = front?.trim().orEmpty()
            val b = back.toString().trim()
            if (f.isNotBlank() && b.isNotBlank()) cards.add(Flashcard(f, b, page))
            front = null
            page = null
            back = StringBuilder()
            inBack = false
        }

        val lines = text.lines()
        lines.forEachIndexed { at, rawLine ->
            val line = rawLine.trim()
            val frontContent = markerContent(line, frontMarkers)
            val backContent = markerContent(line, backMarkers)
            when {
                frontContent != null -> {
                    flush()
                    front = frontContent
                }
                backContent != null && front != null -> {
                    inBack = true
                    back.append(backContent)
                }
                // A list inside an answer may have empty lines around it; prose after one is the AI talking.
                line.isBlank() -> if (inBack && lines.drop(at + 1).firstOrNull { it.isNotBlank() }?.trim()?.matches(listLineRegex) != true) flush()
                inBack -> pageLineRegex.matchEntire(line)?.let { page = it.groupValues[1].toIntOrNull() }
                    ?: back.append('\n').append(line.replace(Regex("""\*\*|__|`"""), ""))
                front != null && markerContent(line, backMarkers) == null && line.isNotBlank() ->
                    front = "${front} ${cleanLine(line)}".trim()
            }
        }
        flush()
        return cards
    }

    fun parseQuiz(text: String): List<QuizQuestion> {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return emptyList()

        // Strategy 1: JSON detection
        parseQuizFromJson(trimmed)?.let { if (it.isNotEmpty()) return it }

        // Strategy 2: Structured line parser
        // The answers may stand in a list of their own at the end.
        val lines = trimmed.lines()
        val heading = lines.indexOfLast { answerHeading.matches(it) }.takeIf { it > 0 }
        val section = if (heading != null) lines.drop(heading + 1).joinToString("\n")
            else lines.last().takeIf { answerInList.findAll(it).count() > 1 }?.substringAfter(':')
        val key = section?.let { answerInList.findAll(it).associate { found -> found.groupValues[1].toInt() to found.groupValues[2] } }.orEmpty()
        val asked = if (key.isEmpty()) trimmed else lines.take(heading ?: lines.lastIndex).joinToString("\n")
        return parseQuizFromText(asked, key)
    }

    private fun JSONObject.pageOrNull(): Int? = optInt("page", 0).takeIf { it > 0 }

    private fun parseQuizFromJson(text: String): List<QuizQuestion>? {
        if (!text.contains('{') && !text.contains('[')) return null
        return runCatching {
            val questions = mutableListOf<QuizQuestion>()
            val jsonSnippet = extractJsonSubstring(text)
            val array = if (jsonSnippet.startsWith("[")) {
                JSONArray(jsonSnippet)
            } else if (jsonSnippet.startsWith("{")) {
                val obj = JSONObject(jsonSnippet)
                obj.optJSONArray("quiz") ?: obj.optJSONArray("questions") ?: obj.optJSONArray("items")
            } else null

            if (array != null) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val q = obj.optString("question", "").ifBlank { obj.optString("q", "") }
                    val explanation = obj.optString("explanation", "").ifBlank { obj.optString("reason", "") }
                    val optionsByLabel = linkedMapOf<String, String>()

                    val optArray = obj.optJSONArray("options")
                    if (optArray != null) {
                        for (j in 0 until optArray.length()) {
                            optionsByLabel[('A' + j).toString()] = optArray.optString(j).trim()
                        }
                    } else {
                        val optObj = obj.optJSONObject("options")
                        if (optObj != null) {
                            optObj.keys().asSequence().filter { it.length == 1 }.sorted().forEach { key ->
                                if (optObj.has(key)) optionsByLabel[key.uppercase()] = optObj.optString(key).trim()
                            }
                        }
                    }

                    val opts = optionsByLabel.values.toList()
                    val rawAnswer = obj.optString("answer", "").ifBlank { obj.optString("correct", "") }
                    val ansIndex = obj.optInt("answerIndex", -1)
                    val ans = if (ansIndex in opts.indices) opts[ansIndex]
                        else resolveQuizAnswer(rawAnswer, optionsByLabel)

                    if (q.isNotBlank() && opts.size >= 2 && opts.all { it.isNotBlank() } && opts.distinct().size == opts.size && ans != null) {
                        questions.add(QuizQuestion(q.trim(), ans, opts, explanation.trim(), page = obj.pageOrNull()))
                    }
                }
            }
            questions.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** [key] holds the answers of a list at the end, by question number. */
    private fun parseQuizFromText(text: String, key: Map<Int, String>): List<QuizQuestion> {
        val questions = mutableListOf<QuizQuestion>()
        var asked = 0
        var number: Int? = null
        // True or false is a quiz only when the whole text is one; a deck may well have a card answered "True".
        var trueOrFalse = 0
        var open = 0
        var question: String? = null
        val options = linkedMapOf<String, String>()
        var answerKeyOrText: String? = null
        var explanation = ""

        fun flush() {
            val q = question?.trim().orEmpty()
            if (q.isNotBlank()) asked++
            val answerRaw = (answerKeyOrText ?: key[number ?: asked]).orEmpty().trim()
            if (q.isNotBlank() && options.isEmpty()) {
                if (answerRaw.trimEnd('.').lowercase() in setOf("true", "false")) {
                    trueOrFalse++
                    options["T"] = "True"; options["F"] = "False"
                } else open++
            }
            val answerText = resolveQuizAnswer(answerRaw.trimEnd('.'), options) ?: resolveQuizAnswer(answerRaw, options)
            val values = options.values.toList()
            if (q.isNotBlank() && values.size >= 2 && values.all { it.isNotBlank() } && values.distinct().size == values.size && answerText != null) {
                questions.add(
                    QuizQuestion(
                        question = q,
                        answer = answerText,
                        options = values,
                        explanation = explanation.trim()
                    )
                )
            }
            question = null
            options.clear()
            answerKeyOrText = null
            explanation = ""
            number = null
        }
        val numberRegex = Regex("""^\W*(?:Q(?:uestion)?\s*)?(\d{1,3})[.):]\s+(.+)$""", RegexOption.IGNORE_CASE)
        val quizLines = text.lines()

        quizLines.forEachIndexed { at, rawLine ->
            val line = cleanLine(rawLine)
            val questionContent = markerContent(rawLine.trim(), listOf("q:", "question:"))
            val optionMatch = optionRegex.matchEntire(cleanQuizLine(rawLine))
            val answerMatch = answerLineRegex.matchEntire(line)
            val explanationMatch = explanationRegex.matchEntire(line)
            val numbered = numberRegex.matchEntire(rawLine.trim().replace("**", ""))
            // A numbered line asks something when it ends that way, when its choices follow, or when the list at the end answers it.
            val numberedQuestion = numbered != null && (line.endsWith('?') ||
                quizLines.drop(at + 1).firstOrNull { it.isNotBlank() }?.let { cleanQuizLine(it) }?.matches(Regex("""^\(?[Aa][).:]\s*.+""")) == true ||
                key.containsKey(numbered.groupValues[1].toInt()) && optionRegex.matchEntire(cleanQuizLine(rawLine)) == null)

            when {
                questionContent != null -> {
                    flush()
                    question = questionContent
                }
                numberedQuestion && (question == null || answerKeyOrText != null || options.isNotEmpty() || key.isNotEmpty()) -> {
                    flush()
                    number = numbered?.groupValues?.get(1)?.toInt()
                    question = cleanLine(numbered!!.groupValues[2])
                }
                answerMatch != null && question != null -> {
                    answerKeyOrText = answerMatch.groupValues[1]
                }
                explanationMatch != null && question != null -> {
                    explanation = explanationMatch.groupValues[1]
                }
                optionMatch != null && question != null -> {
                    val key = optionMatch.groupValues[1].uppercase()
                    val value = optionMatch.groupValues[2].trim()
                    options[key] = value
                }
                (rawLine.trim().matches(Regex("""^\d+[.)]\s+.+\?$""")) || rawLine.trim().startsWith("**Q")) && question == null -> {
                    flush()
                    question = cleanLine(rawLine)
                }
                question != null && options.isEmpty() && answerKeyOrText == null && line.isNotBlank() -> {
                    question = "${question} $line".trim()
                }
                explanation.isNotBlank() && line.isNotBlank() && quizLines[at - 1].isNotBlank() -> explanation += " $line"
            }
        }
        flush()
        return if (open > 0 && trueOrFalse > 0) questions.filterNot { it.options == listOf("True", "False") } else questions
    }

    private fun extractJsonSubstring(text: String): String {
        val firstBrace = text.indexOf('{')
        val firstBracket = text.indexOf('[')
        val start = when {
            firstBrace >= 0 && firstBracket >= 0 -> minOf(firstBrace, firstBracket)
            firstBrace >= 0 -> firstBrace
            firstBracket >= 0 -> firstBracket
            else -> return text
        }
        val lastBrace = text.lastIndexOf('}')
        val lastBracket = text.lastIndexOf(']')
        val end = maxOf(lastBrace, lastBracket)
        return if (end > start) text.substring(start, end + 1) else text
    }
}
