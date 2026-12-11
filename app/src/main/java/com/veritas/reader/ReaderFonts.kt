package com.veritas.reader

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.veritas.reader.ui.VeritasUiFont
import com.veritas.reader.ui.asTypeface
import com.veritas.reader.ui.fontFamily
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * Reading fonts. The reading text has its own font (ReaderSettings.readerFontId),
 * separate from the app font (uiFontId); blank means "same as the app".
 * Ids are either a built-in VeritasUiFont id or "dl:<id>" for a font downloaded
 * from GitHub into filesDir/reader-fonts.
 */

const val DOWNLOADED_FONT_PREFIX = "dl:"

fun ReaderSettings.readerTextFontId(): String = readerFontId.ifBlank { uiFontId }

/** Typeface for the native reading TextViews. */
fun readerTextTypeface(context: Context, fontId: String, weight: Int = 450, isBold: Boolean = false): Typeface {
    if (fontId.startsWith(DOWNLOADED_FONT_PREFIX)) {
        val base = ReaderFontStore.typeface(context, fontId.removePrefix(DOWNLOADED_FONT_PREFIX)) ?: Typeface.SERIF
        return Typeface.create(base, if (isBold) 700 else weight, false)
    }
    return VeritasUiFont.fromId(fontId).asTypeface(context, weight = weight, isBold = isBold)
}

/** Compose family for showing a font's name in its own face. */
fun readerFontFamily(context: Context, fontId: String): FontFamily? =
    if (fontId.startsWith(DOWNLOADED_FONT_PREFIX)) {
        ReaderFontStore.file(context, fontId.removePrefix(DOWNLOADED_FONT_PREFIX))?.let { FontFamily(Font(it)) }
    } else {
        VeritasUiFont.fromId(fontId).fontFamily() ?: FontFamily.Default
    }

fun readerFontName(context: Context, fontId: String): String =
    if (fontId.startsWith(DOWNLOADED_FONT_PREFIX)) {
        val id = fontId.removePrefix(DOWNLOADED_FONT_PREFIX)
        ReaderFontStore.installed(context).firstOrNull { it.id == id }?.name ?: id
    } else {
        VeritasUiFont.fromId(fontId).label
    }

data class ReaderFontEntry(val id: String, val name: String, val url: String)

object ReaderFontStore {
    private const val RAW = "https://raw.githubusercontent.com"

    /** Suggested downloads, all openly licensed and hosted on GitHub. */
    val suggested = listOf(
        ReaderFontEntry("opendyslexic", "OpenDyslexic", "$RAW/antijingoist/opendyslexic/master/compiled/OpenDyslexic-Regular.otf"),
        ReaderFontEntry("literata", "Literata", "$RAW/google/fonts/main/ofl/literata/Literata%5Bopsz,wght%5D.ttf"),
        ReaderFontEntry("merriweather", "Merriweather", "$RAW/google/fonts/main/ofl/merriweather/Merriweather%5Bopsz,wdth,wght%5D.ttf"),
        ReaderFontEntry("lora", "Lora", "$RAW/google/fonts/main/ofl/lora/Lora%5Bwght%5D.ttf"),
        ReaderFontEntry("sourceserif4", "Source Serif 4", "$RAW/google/fonts/main/ofl/sourceserif4/SourceSerif4%5Bopsz,wght%5D.ttf"),
        ReaderFontEntry("inter", "Inter", "$RAW/google/fonts/main/ofl/inter/Inter%5Bopsz,wght%5D.ttf")
    )

    data class Installed(val id: String, val name: String)

    private val typefaces = ConcurrentHashMap<String, Typeface>()

    private fun dir(context: Context) = File(context.filesDir, "reader-fonts").apply { mkdirs() }
    private fun indexFile(context: Context) = File(dir(context), "index.json")

    // Kept in memory: the font sheet and reader ask for this on every composition.
    @Volatile private var cachedIndex: JSONObject? = null

    private fun readIndex(context: Context): JSONObject =
        cachedIndex ?: runCatching { JSONObject(indexFile(context).readText()) }.getOrDefault(JSONObject())
            .also { cachedIndex = it }

    fun installed(context: Context): List<Installed> {
        val index = readIndex(context)
        return index.keys().asSequence()
            .filter { File(dir(context), index.getJSONObject(it).optString("file")).isFile }
            .map { Installed(it, index.getJSONObject(it).optString("name", it)) }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    fun file(context: Context, id: String): File? =
        readIndex(context).optJSONObject(id)?.optString("file")?.let { File(dir(context), it) }?.takeIf { it.isFile }

    fun typeface(context: Context, id: String): Typeface? =
        typefaces[id] ?: file(context, id)?.let { f ->
            runCatching { Typeface.createFromFile(f) }.getOrNull()?.also { typefaces[id] = it }
        }

    @Synchronized
    private fun writeIndex(context: Context, index: JSONObject) {
        indexFile(context).writeText(index.toString())
        cachedIndex = index
    }

    /** Downloads [url] and registers it under [id]. Throws on network or font errors. */
    suspend fun download(context: Context, id: String, name: String, url: String) = withContext(Dispatchers.IO) {
        val ext = if (url.substringBefore('?').endsWith(".otf", ignoreCase = true)) "otf" else "ttf"
        val target = File(dir(context), "$id.$ext")
        val tmp = File(dir(context), "$id.part")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            connection.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
        // Refuse anything Android cannot load as a font.
        runCatching { Typeface.createFromFile(tmp) }.getOrElse { tmp.delete(); throw it }
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        typefaces.remove(id)
        val index = readIndex(context)
        index.put(id, JSONObject().put("name", name).put("file", target.name).put("url", url))
        writeIndex(context, index)
    }

    fun delete(context: Context, id: String) {
        val index = readIndex(context)
        index.optJSONObject(id)?.optString("file")?.let { File(dir(context), it).delete() }
        index.remove(id)
        typefaces.remove(id)
        writeIndex(context, index)
    }

    /** Size in bytes from a HEAD request, or null when offline. */
    suspend fun remoteSize(url: String): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"; connectTimeout = 8_000; readTimeout = 8_000
            }
            try { c.contentLengthLong.takeIf { it > 0 } } finally { c.disconnect() }
        }.getOrNull()
    }
}

/** Browses the google/fonts repository on GitHub (ofl, apache and ufl folders). */
object GitHubFontLibrary {
    data class Family(val path: String, val id: String, val label: String)

    private const val API = "https://api.github.com/repos/google/fonts"
    private const val RAW = "https://raw.githubusercontent.com/google/fonts/main"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    private fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** All families, cached for a day so browsing stays well inside GitHub's rate limit. */
    suspend fun families(context: Context): List<Family> = withContext(Dispatchers.IO) {
        val cache = File(context.cacheDir, "github-font-families.json")
        val json = if (cache.isFile && System.currentTimeMillis() - cache.lastModified() < DAY_MS) {
            cache.readText()
        } else {
            val root = JSONObject(get("$API/git/trees/main")).getJSONArray("tree")
            val out = JSONArray()
            for (i in 0 until root.length()) {
                val node = root.getJSONObject(i)
                val folder = node.getString("path")
                if (folder !in setOf("ofl", "apache", "ufl") || node.getString("type") != "tree") continue
                val entries = JSONObject(get("$API/git/trees/${node.getString("sha")}")).getJSONArray("tree")
                for (j in 0 until entries.length()) {
                    val e = entries.getJSONObject(j)
                    if (e.getString("type") == "tree") out.put("$folder/${e.getString("path")}")
                }
            }
            out.toString().also { cache.writeText(it) }
        }
        val arr = JSONArray(json)
        val paths = (0 until arr.length()).map { arr.getString(it) }.associateBy { it.substringAfter('/') }
        // Real family names come from the repo's tags/all/families.csv.
        val namesFile = File(context.cacheDir, "github-font-names.csv")
        val csv = if (namesFile.isFile && System.currentTimeMillis() - namesFile.lastModified() < DAY_MS) {
            namesFile.readText()
        } else {
            runCatching { get("$RAW/tags/all/families.csv") }.getOrNull()?.also { namesFile.writeText(it) }.orEmpty()
        }
        val names = csv.lineSequence().map { it.substringBefore(',').trim() }.filter { it.isNotEmpty() }
            .associateBy { idFor(it) }
        paths.map { (id, path) -> Family(path, id, names[id] ?: prettify(id)) }
            .sortedBy { it.label.lowercase() }
    }

    fun idFor(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }

    /** Real family name (METADATA.pb) and the upright font file to download. */
    suspend fun resolve(family: Family): Pair<String, String> = withContext(Dispatchers.IO) {
        val name = runCatching {
            Regex("""(?m)^name:\s*"([^"]+)"""").find(get("$RAW/${family.path}/METADATA.pb"))?.groupValues?.get(1)
        }.getOrNull() ?: family.label
        val files = JSONArray(get("$API/contents/${family.path}"))
        val fonts = (0 until files.length()).map { files.getJSONObject(it) }
            .filter { it.getString("name").let { n -> n.endsWith(".ttf", true) || n.endsWith(".otf", true) } }
            .filterNot { it.getString("name").contains("italic", ignoreCase = true) }
        val pick = fonts.firstOrNull { '[' in it.getString("name") }
            ?: fonts.firstOrNull { it.getString("name").contains("-Regular.", ignoreCase = true) }
            ?: fonts.firstOrNull()
            ?: error("No font file in ${family.path}")
        name to pick.getString("download_url")
    }

    private fun prettify(id: String): String =
        id.replaceFirstChar { it.uppercase() }.replace(Regex("(?<=[a-z])(?=[0-9])"), " ")
}

/*
 * Name previews: each font's name drawn in that font before it is downloaded.
 * Google Fonts' css2 API returns a tiny subset holding only the requested letters
 * (a few kB); fonts not on Google Fonts fall back to their full file.
 */
object FontPreviews {
    private val inFlight = ConcurrentHashMap<String, Boolean>()

    private fun dir(context: Context) = File(context.cacheDir, "font-previews").apply { mkdirs() }

    suspend fun file(context: Context, name: String, fallbackUrl: String? = null): File? = withContext(Dispatchers.IO) {
        val target = File(dir(context), GitHubFontLibrary.idFor(name) + ".ttf")
        if (target.isFile) return@withContext target
        if (inFlight.putIfAbsent(target.name, true) != null) return@withContext null
        try {
            val url = runCatching { subsetUrl(name) }.getOrNull() ?: fallbackUrl ?: return@withContext null
            val tmp = File(dir(context), target.name + ".part")
            val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 20_000 }
            try {
                if (c.responseCode !in 200..299) return@withContext null
                c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            } finally {
                c.disconnect()
            }
            if (runCatching { Typeface.createFromFile(tmp) }.isFailure) { tmp.delete(); return@withContext null }
            tmp.renameTo(target)
            target.takeIf { it.isFile }
        } catch (_: Exception) {
            null
        } finally {
            inFlight.remove(target.name)
        }
    }

    private fun subsetUrl(name: String): String? {
        val family = java.net.URLEncoder.encode(name, "UTF-8")
        val text = java.net.URLEncoder.encode(name, "UTF-8")
        val c = (URL("https://fonts.googleapis.com/css2?family=$family&text=$text").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            // An Android user agent gets TrueType rather than WOFF2, which Typeface cannot read.
            setRequestProperty("User-Agent", "Dalvik/2.1.0 (Linux; U; Android 14)")
        }
        try {
            if (c.responseCode !in 200..299) return null
            val css = c.inputStream.bufferedReader().use { it.readText() }
            return Regex("""url\((https://[^)]+)\)\s*format\('(truetype|opentype)'\)""").find(css)?.groupValues?.get(1)
        } finally {
            c.disconnect()
        }
    }
}
