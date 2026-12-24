package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject

/** A place on a page that leads somewhere: a web address, or "page:N" inside the document. */
internal data class PageArea(val address: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** What the page inside the WebView tells the app (page.js and chapter.js in assets/original). Places are in points on a page 1,000 wide. */
internal sealed interface OriginalMessage {
    data object Ready : OriginalMessage
    data class Opened(val pages: Int, val final: Boolean) : OriginalMessage
    class Page(val page: Int, val width: Int, val height: Int, val blank: Boolean, val picture: ByteArray, val words: List<PdfPageChar>,
        val links: List<PageArea>, val notes: String?, val hidden: Boolean, val pictures: List<PictureBox>) : OriginalMessage
    data class Words(val page: Int, val words: List<PdfPageChar>, val links: List<PageArea>) : OriginalMessage
    /** A chapter: shown, tapped, tapped twice at [text], a link touched, pulled on past its end (1) or its start (-1). */
    data class Shown(val path: String) : OriginalMessage
    data object Tap : OriginalMessage
    data class ReadFrom(val text: String) : OriginalMessage
    data class Link(val address: String) : OriginalMessage
    data class Edge(val step: Int) : OriginalMessage
    data class Failed(val what: String, val page: Int?, val message: String) : OriginalMessage
}

internal object OriginalMessages {
    const val WIDE = 1000f

    fun parse(json: String): OriginalMessage = try { read(JSONObject(json)) } catch (error: Exception) { OriginalMessage.Failed("message", null, error.message.orEmpty()) }

    private fun read(message: JSONObject): OriginalMessage = when (val at = message.getString("at")) {
        "ready" -> OriginalMessage.Ready
        "opened" -> OriginalMessage.Opened(message.getInt("pages").also { require(it > 0) }, message.getBoolean("final"))
        "page" -> {
            val width = message.getInt("width"); val height = message.getInt("height")
            OriginalMessage.Page(message.getInt("page"), width, height, message.optBoolean("blank"), java.util.Base64.getDecoder().decode(message.getString("jpeg")),
                words(message, width, height), links(message, width, height), message.opt("notes")?.takeIf { it != JSONObject.NULL }?.toString()?.ifBlank { null },
                message.optBoolean("hidden"), pictures(message.optJSONArray("pictures")))
        }
        "words" -> message.getInt("width").let { width -> message.getInt("height").let { height ->
            OriginalMessage.Words(message.getInt("page"), words(message, width, height), links(message, width, height))
        } }
        "shown" -> OriginalMessage.Shown(message.getString("path"))
        "tap" -> OriginalMessage.Tap
        "readFrom" -> OriginalMessage.ReadFrom(message.getString("text"))
        "link" -> OriginalMessage.Link(message.getString("address"))
        "edge" -> OriginalMessage.Edge(message.getInt("step"))
        "failed" -> OriginalMessage.Failed(message.getString("what"), message.opt("page") as? Int, message.optString("message"))
        else -> throw IllegalArgumentException("Unknown answer: $at")
    }

    private fun pictures(list: JSONArray?) = List(list?.length() ?: 0) { index ->
        val box = requireNotNull(list).getJSONArray(index)
        fun side(at: Int) = box.getDouble(at).toFloat().coerceIn(0f, 1f)
        PictureBox(side(0), side(1), side(2), side(3))
    }

    private fun words(message: JSONObject, width: Int, height: Int) = places(message.getJSONArray("words"), width, height) { text, box -> PdfPageChar(text, box[0], box[1], box[2], box[3]) }
    private fun links(message: JSONObject, width: Int, height: Int) = places(message.getJSONArray("links"), width, height) { text, box -> PageArea(text, box[0], box[1], box[2], box[3]) }

    private fun <T> places(list: JSONArray, width: Int, height: Int, make: (String, FloatArray) -> T): List<T> {
        val tall = WIDE * height / width
        return List(list.length()) { index ->
            val place = list.getJSONArray(index)
            val x = place.getDouble(1).toFloat(); val y = place.getDouble(2).toFloat()
            make(place.getString(0), floatArrayOf(x * WIDE, y * tall, (x + place.getDouble(3).toFloat()) * WIDE, (y + place.getDouble(4).toFloat()) * tall))
        }
    }
}
