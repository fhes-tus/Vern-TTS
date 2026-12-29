package com.veritas.reader

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.content.ContextCompat
import com.veritas.reader.ui.screens.CURATED_CLASSICS
import com.veritas.reader.ui.screens.applyMarkdownFormatting
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser

/** A quote that cannot be made, with the message to show in the reader's language (16 December 2026; was English). */
internal class QuoteProblem(@androidx.annotation.StringRes val messageRes: Int) : IllegalArgumentException()

internal object QuoteSelection {
    const val MAX_SENTENCES = 5
    const val MAX_CHARACTERS = 2400

    fun toggle(chunks: List<String>, selection: List<Int>, index: Int): List<Int> {
        if (index !in chunks.indices) throw QuoteProblem(R.string.quote_problem_readable)
        val current = selection.distinct().filter { it in chunks.indices }.sorted()
        if (index in current) return current - index
        if (current.size >= MAX_SENTENCES) throw QuoteProblem(R.string.quote_problem_five)
        val next = (current + index).sorted()
        text(chunks, next)
        return next
    }

    fun text(chunks: List<String>, selection: List<Int>): String {
        require(selection.size in 1..MAX_SENTENCES && selection.distinct().size == selection.size)
        val order = selection.sorted()
        val sentences = order.map { index ->
            if (index !in chunks.indices || chunks[index].length > MAX_CHARACTERS * 2) throw QuoteProblem(R.string.quote_problem_too_long)
            ReaderTextIndex.stripInternalMarkers(chunks[index]).trim()
        }
        if (sentences.any { it.isBlank() }) throw QuoteProblem(R.string.quote_problem_readable)
        if (sentences.sumOf { it.length } + (sentences.size - 1) * 3 > MAX_CHARACTERS) throw QuoteProblem(R.string.quote_problem_too_long)
        // Sentences that follow each other run on, as in the book; "…" stands where some between them were not chosen.
        return sentences.withIndex().joinToString("") { (i, sentence) -> (if (i == 0) "" else if (order[i] == order[i - 1] + 1) " " else " … ") + sentence }
    }

    private class Word(val before: String, val text: String) { val key = text.filter(Char::isLetterOrDigit) }
    private val marks = setOf("…", "...")
    private val pieces = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]|[^\\s\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]+")
    private fun words(text: String): List<Word> {
        var end = 0
        return pieces.findAll(text).map { Word(text.substring(end, it.range.first), it.value).also { _ -> end = it.range.last + 1 } }.toList()
    }

    /**
     * [edited] with "…" wherever words of [original] were left out, or null when it says something the book does not:
     * words may be left out of a quote, never added or changed.
     */
    fun shortened(original: String, edited: String): String? {
        val said = mutableListOf<Word>()
        val gaps = mutableSetOf<Int>()
        words(original).forEach { if (it.key.isNotEmpty()) said += it else if (it.text in marks) gaps += said.size }
        val kept = words(edited).filterNot { it.text in marks }
        val keys = kept.map { it.key }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return null
        // Words that stand together in the book are matched together, so a repeated word is not found too early.
        var next = (0..said.size - keys.size).firstOrNull { from -> keys.indices.all { said[from + it].key == keys[it] } } ?: 0
        val out = StringBuilder()
        var last = -1
        for (word in kept) {
            if (word.key.isEmpty()) { out.append(word.before).append(word.text); continue }
            while (next < said.size && said[next].key != word.key) next++
            if (next == said.size) return null
            if (next != last + 1 || last >= 0 && next in gaps) out.append(if (out.isBlank()) "… " else " … ") else out.append(word.before)
            out.append(word.text)
            last = next++
        }
        if (last != said.lastIndex) out.append(" …")
        return out.toString().trim()
    }
}

internal data class QuotePalette(val id: String, val name: String, val background: Int, val ink: Int, val accent: Int) {
    /** The colour's name in the reader's language. */
    @get:androidx.annotation.StringRes val label: Int get() = when (id) {
        "cream" -> R.string.palette_cream; "ink" -> R.string.palette_ink; "sage" -> R.string.palette_sage
        "rose" -> R.string.palette_rose; "teal" -> R.string.palette_teal; "charcoal" -> R.string.palette_charcoal
        "lavender" -> R.string.palette_lavender; "sky" -> R.string.palette_sky; "sand" -> R.string.palette_sand
        "terracotta" -> R.string.palette_terracotta; "plum" -> R.string.palette_plum; "forest" -> R.string.palette_forest
        "burgundy" -> R.string.palette_burgundy; "theme" -> R.string.palette_theme
        else -> R.string.palette_snow
    }
}
internal val quotePalettes = listOf(
    QuotePalette("cream", "Cream", 0xFFF6F0E6.toInt(), 0xFF292925.toInt(), 0xFF9E4B38.toInt()),
    QuotePalette("ink", "Ink", 0xFF142034.toInt(), 0xFFF7F0E7.toInt(), 0xFF9FC4EF.toInt()),
    QuotePalette("sage", "Sage", 0xFFDCE8DD.toInt(), 0xFF20352B.toInt(), 0xFF4F765D.toInt()),
    QuotePalette("rose", "Rose", 0xFFF3E0E5.toInt(), 0xFF4C2633.toInt(), 0xFFA5536A.toInt()),
    QuotePalette("teal", "Teal", 0xFF123D3B.toInt(), 0xFFECF5E8.toInt(), 0xFFABD4C1.toInt()),
    QuotePalette("charcoal", "Charcoal", 0xFF1F1F24.toInt(), 0xFFF8F5EA.toInt(), 0xFFDEBC74.toInt()),
    QuotePalette("lavender", "Lavender", 0xFFE7DEF4.toInt(), 0xFF382747.toInt(), 0xFF79549B.toInt()),
    QuotePalette("sky", "Sky", 0xFFDCEAF7.toInt(), 0xFF213A53.toInt(), 0xFF497CA8.toInt()),
    QuotePalette("sand", "Sand", 0xFFEBDDCA.toInt(), 0xFF403226.toInt(), 0xFF956E42.toInt()),
    QuotePalette("terracotta", "Terracotta", 0xFF914B38.toInt(), 0xFFFFF0DC.toInt(), 0xFFF3C295.toInt()),
    QuotePalette("plum", "Plum", 0xFF40283F.toInt(), 0xFFF9EAF4.toInt(), 0xFFD7AFD0.toInt()),
    QuotePalette("forest", "Forest", 0xFF263D2D.toInt(), 0xFFF0EED8.toInt(), 0xFFBDD09A.toInt()),
    QuotePalette("burgundy", "Burgundy", 0xFF532537.toInt(), 0xFFFFEADF.toInt(), 0xFFE7B199.toInt()),
    QuotePalette("snow", "Snow", 0xFFFAFAF8.toInt(), 0xFF25282C.toInt(), 0xFF626E7D.toInt())
)

internal data class QuoteBookDetails(val title: String, val author: String, val cover: Bitmap?)
/** The picture's shape: a phone's whole screen, a post, or a message. */
internal enum class QuoteShape(@androidx.annotation.StringRes val label: Int, val width: Int, val height: Int) {
    STORY(R.string.lines_story, 1080, 1920), SQUARE(R.string.lines_square, 1080, 1080), WIDE(R.string.lines_wide, 1800, 945)
}

/** [art] lies behind the words in place of the palette's plain colour. */
internal data class QuoteCardSpec(val text: String, val title: String, val credit: String, val palette: QuotePalette, val cover: Bitmap?,
    val shape: QuoteShape = QuoteShape.STORY, val art: Bitmap? = null)

/** Resolve only local metadata; never invent an author or fetch book data from the network. */
internal fun loadQuoteBookDetails(context: Context, documentId: String?, title: String, coverFile: File?): QuoteBookDetails {
    val repository = DocumentRepository(context)
    val saved = documentId?.let(repository::findDocument)
    val named = getBookAndAuthor(title)
    val catalogAuthor = saved?.catalogId?.let { id -> CURATED_CLASSICS.firstOrNull { it.id == id || id.startsWith("${it.id}:") }?.author }
    val author = catalogAuthor?.takeIf { it.isNotBlank() } ?: saved?.let { readQuoteAuthor(context, repository.originalFile(it), it.sourceLabel) }
        ?.takeIf { it.isNotBlank() } ?: named.second
    val cover = documentId?.let { BookCoverLoader.document(context, it, saved?.catalogId.orEmpty()) }
        ?: coverFile?.takeIf { it.isFile }?.let { runCatching { OcrImageLoader.load(context, Uri.fromFile(it), 400, 240_000) }.getOrNull() }
        ?: BookCoverLoader.generated(context, documentId ?: title, named.first, saved?.sourceLabel.orEmpty(), author)
    return QuoteBookDetails(named.first, author.trim().take(140), cover)
}

private fun readQuoteAuthor(context: Context, original: File?, sourceLabel: String): String = runCatching {
    if (original == null || !original.isFile) return ""
    when (sourceLabel.uppercase()) {
        "PDF" -> {
            // Metadata is optional. Do not reopen a very large source merely to prefill a credit.
            if (original.length() > 16L * 1024 * 1024) return ""
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
            PDDocument.load(original, MemoryUsageSetting.setupMixed(8L * 1024 * 1024).apply { setTempDir(context.cacheDir) })
                .use { it.documentInformation.author.orEmpty() }
        }
        "DOCX", "EPUB" -> ZipFile(original).use { zip ->
            val entry = if (sourceLabel.equals("DOCX", true)) zip.getEntry("docProps/core.xml")
                else zip.entries().asSequence().take(20_000).firstOrNull { it.name.endsWith(".opf", true) }
            if (entry == null) return ""
            val xml = zip.getInputStream(entry).use { ResourceLimits.read(it, 256 * 1024L) }.toString(Charsets.UTF_8)
            val parser = android.util.Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                setInput(StringReader(xml))
            }
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "creator") return parser.nextText()
                parser.next()
            }
            ""
        }
        else -> ""
    }
}.getOrDefault("")

internal object QuoteCardRenderer {
    /** The picture, [scale] times its full size: small for the page where it is made, full when it is sent. */
    fun render(context: Context, spec: QuoteCardSpec, scale: Float = 1f): Bitmap {
        require(spec.text.isNotBlank() && spec.text.length <= QuoteSelection.MAX_CHARACTERS * 2)
        val shape = spec.shape
        val face = runCatching { ResourcesCompat.getFont(context, R.font.literata) }.getOrNull() ?: Typeface.SERIF
        val sans = runCatching { ResourcesCompat.getFont(context, R.font.outfit) }.getOrNull() ?: Typeface.DEFAULT
        fun paint(font: Typeface, weight: Int, size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            // These are variable fonts: the weight is one of their axes.
            color = spec.palette.ink; textSize = size; typeface = font; fontVariationSettings = "'wght' $weight"
        }
        fun lay(text: CharSequence, paint: TextPaint, width: Float, lines: Int = Int.MAX_VALUE): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt()).setIncludePad(false).setMaxLines(lines)
                .apply { if (lines != Int.MAX_VALUE) setEllipsize(TextUtils.TruncateAt.END) }.build()

        val bitmap = Bitmap.createBitmap((shape.width * scale).toInt(), (shape.height * scale).toInt(), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawColor(spec.palette.background)
            spec.art?.let { canvas.drawBitmap(it, null, RectF(0f, 0f, shape.width.toFloat(), shape.height.toFloat()), smooth) }

            val wide = shape == QuoteShape.WIDE
            val edge = 96f
            val cover = spec.cover ?: BookCoverLoader.generated(context, spec.title, spec.title, "")
            val coverHigh = when (shape) { QuoteShape.STORY -> 180f; QuoteShape.SQUARE -> 132f; QuoteShape.WIDE -> shape.height - edge * 2 }
            // Beside the words of a wide picture the cover may be very broad: keep it to a third.
            val coverWide = (coverHigh * cover.width / cover.height.coerceAtLeast(1)).coerceAtMost(shape.width / 3f)
            val coverHeight = coverWide * cover.height / cover.width.coerceAtLeast(1)
            // A story is shown with the app's own buttons over its foot.
            val foot = shape.height - if (shape == QuoteShape.STORY) 190f else edge
            val coverTop = if (wide) (shape.height - coverHeight) / 2 else foot - coverHeight
            canvas.drawBitmap(cover, null, RectF(edge, coverTop, edge + coverWide, coverTop + coverHeight), smooth)

            val left = if (wide) edge + coverWide + 80f else edge
            val across = shape.width - edge - left
            val top = if (shape == QuoteShape.STORY) 210f else edge
            val credit = spec.credit.trim().take(140)
            val small = paint(sans, 400, 30f).apply { alpha = 215 }
            val brand = paint(sans, 600, 32f)
            val brandWide = brand.measureText("Vern") + 62f
            val creditAcross = if (wide) across else shape.width - edge * 2 - coverWide - 32f - brandWide - 32f
            val name = lay(spec.title.take(240), paint(sans, 600, 34f), creditAcross, 2)
            val author = credit.takeIf { it.isNotBlank() }?.let { lay(it, small, creditAcross, 1) }
            val creditHigh = name.height + (author?.let { it.height + 8 } ?: 0)

            // The words shrink until all of them fit; nothing is ever cut.
            val room = if (wide) shape.height - edge * 2 - creditHigh - 44f else coverTop - 72f - top
            val formatted = SpannableString(spec.text).also { applyMarkdownFormatting(it, spec.text) }
            var size = when (shape) { QuoteShape.STORY -> 84f; QuoteShape.SQUARE -> 72f; QuoteShape.WIDE -> 66f }
            var words = lay(formatted, paint(face, 500, size), across)
            while (words.height > room && size > 10f) { size -= 1.5f; words = lay(formatted, paint(face, 500, size), across) }
            fun put(block: StaticLayout, x: Float, y: Float) { canvas.save(); canvas.translate(x, y); block.draw(canvas); canvas.restore() }
            val wordsTop = if (wide) (shape.height - words.height - 44f - creditHigh) / 2 else top + (room - words.height) / 2
            put(words, left, wordsTop)

            val creditLeft = if (wide) left else edge + coverWide + 32f
            val creditTop = if (wide) wordsTop + words.height + 44f else coverTop + (coverHeight - creditHigh) / 2
            put(name, creditLeft, creditTop)
            author?.let { put(it, creditLeft, creditTop + name.height + 8f) }

            val brandLeft = shape.width - edge - brandWide + 62f
            val line = if (wide) shape.height - 44f else foot - coverHeight / 2 + 11f
            ContextCompat.getDrawable(context, R.drawable.vern_v_cream)?.mutate()?.apply {
                setTint(spec.palette.ink)
                setBounds((brandLeft - 58f).toInt(), (line - 30f).toInt(), (brandLeft - 12f).toInt(), (line + 5f).toInt())
                draw(canvas)
            }
            canvas.drawText("Vern", brandLeft, line, brand)
            return bitmap
        } catch (error: Throwable) { bitmap.recycle(); throw error }
    }

    /** Puts the picture with the phone's own pictures, in an album called Vern. Android 10 and later need no permission for it. */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    fun keep(context: Context, bitmap: Bitmap) {
        val resolver = context.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Vern ${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Vern")
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } catch (error: Throwable) { resolver.delete(uri, null, null); throw error }
    }

    fun save(context: Context, bitmap: Bitmap): File {
        val directory = File(context.cacheDir, "shared_exports").apply { check(isDirectory || mkdirs()) }
        directory.listFiles()?.filter { it.name.startsWith("quote_") && it.lastModified() < System.currentTimeMillis() - 24 * 3600_000L }
            ?.forEach { it.delete() }
        val file = File.createTempFile("quote_", ".png", directory)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            return file
        } catch (error: Throwable) { file.delete(); throw error }
    }
}

internal fun quoteShareIntent(context: Context, file: File): Intent {
    val uri = SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, "Quote image", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
