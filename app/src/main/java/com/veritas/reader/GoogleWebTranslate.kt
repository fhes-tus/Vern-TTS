package com.veritas.reader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL
import java.net.URLEncoder

/**
 * Google Translate inside Vern (16 December 2026). Before, the dictionary showed Google's web page in a frame that
 * often stayed blank or asked for consent, and the reader's Translate left Vern for the Translate app. Now the text is
 * sent to Google's public translate endpoint, the one its own web page uses, and the translation is shown in Vern.
 * The text goes to Google, as it did before; nothing else is sent. Long text goes in pieces under its size limit.
 */
internal object GoogleWebTranslate {
    private const val PIECE = 4_000

    suspend fun translate(text: String, source: String?, target: String): String = withContext(Dispatchers.IO) {
        val out = StringBuilder()
        for (piece in pieces(text)) out.append(if (piece.isBlank()) piece else retryUntranslated(piece, translatePiece(piece, source, target), source, target))
        out.toString()
    }

    /**
     * Google sometimes hands back a few lines of a block untouched (seen on the phone, 16 December 2026: the last
     * meaning of a dictionary entry stayed English). Lines that came back exactly as sent are asked for again alone.
     */
    private suspend fun retryUntranslated(original: String, translated: String, source: String?, target: String): String {
        val sent = original.lines()
        val back = translated.trimEnd('\n').lines()
        if (sent.size != back.size || target == source) return translated
        val fixed = back.mapIndexed { i, line ->
            val wanted = sent[i].trim()
            if (wanted.any(Char::isLetter) && line.trim() == wanted) runCatching { translatePiece(sent[i], source, target).trimEnd('\n') }.getOrDefault(line)
            else line
        }
        return fixed.joinToString("\n")
    }

    /** Splits [text] into pieces of at most [PIECE] characters, at a paragraph or a space where it can. */
    internal fun pieces(text: String): List<String> = buildList {
        var start = 0
        while (start < text.length) {
            var end = (start + PIECE).coerceAtMost(text.length)
            if (end < text.length) {
                val paragraph = text.lastIndexOf('\n', end - 1)
                val space = text.lastIndexOf(' ', end - 1)
                val boundary = if (paragraph > start + PIECE / 2) paragraph else space
                if (boundary > start + PIECE / 2) end = boundary + 1
                if (Character.isHighSurrogate(text[end - 1])) end--
            }
            add(text.substring(start, end))
            start = end
        }
    }

    private suspend fun translatePiece(piece: String, source: String?, target: String): String {
        currentCoroutineContext().ensureActive()
        val tl = if (target == "zh") "zh-CN" else target
        val sl = source?.takeIf { it.isNotBlank() }?.let { if (it == "zh") "zh-CN" else it } ?: "auto"
        val connection = VernHttp.open(URL("https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl=$sl&tl=$tl"))
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            connection.outputStream.use { it.write(("q=" + URLEncoder.encode(piece, "UTF-8")).toByteArray()) }
            val body = runInterruptible { connection.inputStream.bufferedReader().use { it.readText() } }
            parse(body).also { check(it.isNotBlank()) { "Empty translation" } }
        } finally {
            connection.disconnect()
        }
    }

    /** The translated text in the endpoint's reply: its first array holds [translated, original, …] per sentence. */
    internal fun parse(body: String): String {
        val sentences = JSONArray(body).getJSONArray(0)
        return buildString {
            for (index in 0 until sentences.length()) {
                val sentence = sentences.optJSONArray(index) ?: continue
                append(sentence.optString(0).takeIf { it != "null" }.orEmpty())
            }
        }
    }
}
