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
    /** Chapters, by their place in the book (-1 for a part outside its order). This one can be looked at. */
    data class Shown(val index: Int, val path: String) : OriginalMessage
    /** The reader or the voice has come to this one. */
    data class Chapter(val index: Int) : OriginalMessage
    /** The reader has scrolled to where the page says [text], and rests there. */
    data class Seen(val index: Int, val text: String) : OriginalMessage
    data object Tap : OriginalMessage
    /** Tapped twice at [text]. */
    data class ReadFrom(val index: Int, val text: String) : OriginalMessage
    data class Link(val address: String) : OriginalMessage
    /** The finger lies on something wider than the page, which it may move sideways. */
    data object Sideways : OriginalMessage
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
        "shown" -> OriginalMessage.Shown(message.getInt("index"), message.getString("path"))
        "chapter" -> OriginalMessage.Chapter(message.getInt("index"))
        "seen" -> OriginalMessage.Seen(message.getInt("index"), message.getString("text"))
        "tap" -> OriginalMessage.Tap
        "readFrom" -> OriginalMessage.ReadFrom(message.getInt("index"), message.getString("text"))
        "link" -> OriginalMessage.Link(message.getString("address"))
        "sideways" -> OriginalMessage.Sideways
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
