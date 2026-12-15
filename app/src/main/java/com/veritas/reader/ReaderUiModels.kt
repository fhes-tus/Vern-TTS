package com.veritas.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

enum class PaperToneMode {
    ACTIVE_THEME,
    DARK,
    NATURAL_WHITE,
    WARM_SEPIA,
    // Old book leaf: yellowed stock with grain, foxing and a darker edge (see PaperTexture.kt).
    AGED_PAPER;

    companion object {
        fun fromString(value: String): PaperToneMode = when (value.lowercase()) {
            "dark", "amoled", "amoled_black" -> DARK
            "natural_white", "white" -> NATURAL_WHITE
            "warm_sepia", "sepia" -> WARM_SEPIA
            "aged_paper", "aged", "old_paper" -> AGED_PAPER
            else -> ACTIVE_THEME
        }
    }
}

/** Tap-to-cycle order shared by the reader, the original-document view and the PDF viewer. */
fun PaperToneMode.next(): PaperToneMode = when (this) {
    PaperToneMode.ACTIVE_THEME -> PaperToneMode.DARK
    PaperToneMode.DARK -> PaperToneMode.NATURAL_WHITE
    PaperToneMode.NATURAL_WHITE -> PaperToneMode.WARM_SEPIA
    PaperToneMode.WARM_SEPIA -> PaperToneMode.AGED_PAPER
    PaperToneMode.AGED_PAPER -> PaperToneMode.ACTIVE_THEME
}

fun PaperToneMode.labelRes(): Int = when (this) {
    PaperToneMode.ACTIVE_THEME -> R.string.ui_default
    PaperToneMode.DARK -> R.string.ui_dark_slate
    PaperToneMode.NATURAL_WHITE -> R.string.ui_bone
    PaperToneMode.WARM_SEPIA -> R.string.ui_sepia
    PaperToneMode.AGED_PAPER -> R.string.reader_paper_aged
}

/** "Tap for …" hint naming the next tone. */
fun PaperToneMode.nextHintRes(): Int = when (this) {
    PaperToneMode.ACTIVE_THEME -> R.string.ui_tap_for_dark_slate
    PaperToneMode.DARK -> R.string.ui_tap_for_bone
    PaperToneMode.NATURAL_WHITE -> R.string.ui_tap_for_sepia
    PaperToneMode.WARM_SEPIA -> R.string.reader_paper_tap_for_aged
    PaperToneMode.AGED_PAPER -> R.string.ui_tap_for_default
}

/** Sepia-family tones share brown accents in page chrome and tables. */
val PaperToneMode.isWarmPaper: Boolean get() = this == PaperToneMode.WARM_SEPIA || this == PaperToneMode.AGED_PAPER

fun progressFraction(document: SavedDocument): Float {
    return if (document.chunkCount <= 0) {
        0f
    } else {
        ((document.currentIndex + 1).toFloat() / document.chunkCount.toFloat()).coerceIn(0f, 1f)
    }
}

fun createSvgVector(
    name: String,
    svgPath: String,
    viewportWidth: Float = 24f,
    viewportHeight: Float = 24f
): ImageVector {
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(svgPath).toNodes(),
            fill = SolidColor(Color.White)
        )
    }.build()
}

val IconChatGPT: ImageVector
    get() = createSvgVector(
        "IconChatGPT",
        "M9.205 8.658v-2.26c0-.19.072-.333.238-.428l4.543-2.616c.619-.357 1.356-.523 2.117-.523 2.854 0 4.662 2.212 4.662 4.566 0 .167 0 .357-.024.547l-4.71-2.759a.797.797 0 00-.856 0l-5.97 3.473zm10.609 8.8V12.06c0-.333-.143-.57-.429-.737l-5.97-3.473 1.95-1.118a.433.433 0 01.476 0l4.543 2.617c1.309.76 2.189 2.378 2.189 3.948 0 1.808-1.07 3.473-2.76 4.163zM7.802 12.703l-1.95-1.142c-.167-.095-.239-.238-.239-.428V5.899c0-2.545 1.95-4.472 4.591-4.472 1 0 1.927.333 2.712.928L8.23 5.067c-.285.166-.428.404-.428.737v6.898zM12 15.128l-2.795-1.57v-3.33L12 8.658l2.795 1.57v3.33L12 15.128zm1.796 7.23c-1 0-1.927-.332-2.712-.927l4.686-2.712c.285-.166.428-.404.428-.737v-6.898l1.974 1.142c.167.095.238.238.238.428v5.233c0 2.545-1.974 4.472-4.614 4.472zm-5.637-5.303l-4.544-2.617c-1.308-.761-2.188-2.378-2.188-3.948A4.482 4.482 0 014.21 6.327v5.423c0 .333.143.571.428.738l5.947 3.449-1.95 1.118a.432.432 0 01-.476 0zm-.262 3.9c-2.688 0-4.662-2.021-4.662-4.519 0-.19.024-.38.047-.57l4.686 2.71c.286.167.571.167.856 0l5.97-3.448v2.26c0 .19-.07.333-.237.428l-4.543 2.616c-.619.357-1.356.523-2.117.523zm5.899 2.83a5.947 5.947 0 005.827-4.756C22.287 18.339 24 15.84 24 13.296c0-1.665-.713-3.282-1.998-4.448.119-.5.19-.999.19-1.498 0-3.401-2.759-5.947-5.946-5.946-.642 0-1.26.095-1.88.31A5.962 5.962 0 0010.205 0a5.947 5.947 0 00-5.827 4.757C1.713 5.447 0 7.945 0 10.49c0 1.666.713 3.283 1.998 4.448-.119.5-.19 1-.19 1.499 0 3.401 2.759 5.946 5.946 5.946.642 0 1.26-.095 1.88-.309a5.96 5.96 0 004.162 1.713z"
    )

val IconGemini: ImageVector
    get() = createSvgVector(
        "IconGemini",
        "M32.447 0c.68 0 1.273.465 1.439 1.125a38.904 38.904 0 001.999 5.905c2.152 5 5.105 9.376 8.854 13.125 3.751 3.75 8.126 6.703 13.125 8.855a38.98 38.98 0 005.906 1.999c.66.166 1.124.758 1.124 1.438 0 .68-.464 1.273-1.125 1.439a38.902 38.902 0 00-5.905 1.999c-5 2.152-9.375 5.105-13.125 8.854-3.749 3.751-6.702 8.126-8.854 13.125a38.973 38.973 0 00-2 5.906 1.485 1.485 0 01-1.438 1.124c-.68 0-1.272-.464-1.438-1.125a38.913 38.913 0 00-2-5.905c-2.151-5-5.103-9.375-8.854-13.125-3.75-3.749-8.125-6.702-13.125-8.854a38.973 38.973 0 00-5.905-2A1.485 1.485 0 010 32.448c0-.68.465-1.272 1.125-1.438a38.903 38.903 0 005.905-2c5-2.151 9.376-5.104 13.125-8.854 3.75-3.749 6.703-8.125 8.855-13.125a38.972 38.972 0 001.999-5.905A1.485 1.485 0 0132.447 0z",
        viewportWidth = 65f,
        viewportHeight = 65f
    )

val IconClaude: ImageVector
    get() = createSvgVector(
        "IconClaude",
        "M4.709 15.955l4.72-2.647.08-.23-.08-.128H9.2l-.79-.048-2.698-.073-2.339-.097-2.266-.122-.571-.121L0 11.784l.055-.352.48-.321.686.06 1.52.103 2.278.158 1.652.097 2.449.255h.389l.055-.157-.134-.098-.103-.097-2.358-1.596-2.552-1.688-1.336-.972-.724-.491-.364-.462-.158-1.008.656-.722.881.06.225.061.893.686 1.908 1.476 2.491 1.833.365.304.145-.103.019-.073-.164-.274-1.355-2.446-1.446-2.49-.644-1.032-.17-.619a2.97 2.97 0 01-.104-.729L6.283.134 6.696 0l.996.134.42.364.62 1.414 1.002 2.229 1.555 3.03.456.898.243.832.091.255h.158V9.01l.128-1.706.237-2.095.23-2.695.08-.76.376-.91.747-.492.584.28.48.685-.067.444-.286 1.851-.559 2.903-.364 1.942h.212l.243-.242.985-1.306 1.652-2.064.73-.82.85-.904.547-.431h1.033l.76 1.129-.34 1.166-1.064 1.347-.881 1.142-1.264 1.7-.79 1.36.073.11.188-.02 2.856-.606 1.543-.28 1.841-.315.833.388.091.395-.328.807-1.969.486-2.309.462-3.439.813-.042.03.049.061 1.549.146.662.036h1.622l3.02.225.79.522.474.638-.079.485-1.215.62-1.64-.389-3.829-.91-1.312-.329h-.182v.11l1.093 1.068 2.006 1.81 2.509 2.33.127.578-.322.455-.34-.049-2.205-1.657-.851-.747-1.926-1.62h-.128v.17l.444.649 2.345 3.521.122 1.08-.17.353-.608.213-.668-.122-1.374-1.925-1.415-2.167-1.143-1.943-.14.08-.674 7.254-.316.37-.729.28-.607-.461-.322-.747.322-1.476.389-1.924.315-1.53.286-1.9.17-.632-.012-.042-.14.018-1.434 1.967-2.18 2.945-1.726 1.845-.414.164-.717-.37.067-.662.401-.589 2.388-3.036 1.44-1.882.93-1.086-.006-.158h-.055L4.132 18.56l-1.13.146-.487-.456.061-.746.231-.243 1.908-1.312-.006.006z"
    )

val IconCopilot: ImageVector
    get() = createSvgVector(
        "IconCopilot",
        "M29.5 4H13.46c-4.583 0-7.332 6.057-9.165 12.113C2.123 23.29-.72 32.885 7.503 32.885h6.925a4.63 4.63 0 004.456-3.358 2078.617 2078.617 0 014.971-17.156c.843-2.843 1.544-5.284 2.621-6.805C27.08 4.714 28.086 4 29.5 4zm-11.002 40h16.04c4.582 0 7.332-6.058 9.165-12.115 2.171-7.177 5.013-16.775-3.208-16.775h-6.926a4.63 4.63 0 00-4.455 3.358 2084.036 2084.036 0 01-4.972 17.16c-.842 2.843-1.544 5.285-2.62 6.806-.604.852-1.61 1.566-3.024 1.566z",
        viewportWidth = 48f,
        viewportHeight = 48f
    )

val IconPerplexity: ImageVector
    get() = createSvgVector(
        "IconPerplexity",
        "M19.785 0v7.272H22.5V17.62h-2.935V24l-7.037-6.194v6.145h-1.091v-6.152L4.392 24v-6.465H1.5V7.188h2.884V0l7.053 6.494V.19h1.09v6.49L19.786 0zm-7.257 9.044v7.319l5.946 5.234V14.44l-5.946-5.397zm-1.099-.08l-5.946 5.398v7.235l5.946-5.234V8.965zm8.136 7.58h1.844V8.349H13.46l6.105 5.54v2.655zm-8.982-8.28H2.59v8.195h1.8v-2.576l6.192-5.62zM5.475 2.476v4.71h5.115l-5.115-4.71zm13.219 0l-5.115 4.71h5.115v-4.71z"
    )

val IconGrok: ImageVector
    get() = createSvgVector(
        "IconGrok",
        "M9.27 15.29l7.978-5.897c.391-.29.95-.177 1.137.272.98 2.369.542 5.215-1.41 7.169-1.951 1.954-4.667 2.382-7.149 1.406l-2.711 1.257c3.889 2.661 8.611 2.003 11.562-.953 2.341-2.344 3.066-5.539 2.388-8.42l.006.007c-.983-4.232.242-5.924 2.75-9.383.06-.082.12-.164.179-.248l-3.301 3.305v-.01L9.267 15.292M7.623 16.723c-2.792-2.67-2.31-6.801.071-9.184 1.761-1.763 4.647-2.483 7.166-1.425l2.705-1.25a7.808 7.808 0 00-1.829-1A8.975 8.975 0 005.984 5.83c-2.533 2.536-3.33 6.436-1.962 9.764 1.022 2.487-.653 4.246-2.34 6.022-.599.63-1.199 1.259-1.682 1.925l7.62-6.815"
    )

fun aiAssistantIcon(assistantId: String): ImageVector {
    return when (assistantId.lowercase()) {
        "chatgpt" -> IconChatGPT
        "gemini" -> IconGemini
        "claude" -> IconClaude
        "copilot" -> IconCopilot
        "perplexity" -> IconPerplexity
        "grok" -> IconGrok
        "chooser" -> Icons.Outlined.Share
        else -> Icons.Outlined.Psychology
    }
}

fun progressPercent(document: SavedDocument): Int = (progressFraction(document) * 100f).toInt().coerceIn(0, 100)

internal fun estimatedReadMinutes(document: SavedDocument): Int {
    val wordCount = if (document.charCount > 0) {
        document.charCount / 5
    } else {
        document.chunkCount * 17
    }
    // The reader's own speed once Vern has measured it (ReadingPace), 200 words a minute until then.
    return (wordCount / (ReadingPace.wordsPerMinute ?: ReadingPace.DEFAULT_WORDS_PER_MINUTE)).coerceAtLeast(1)
}

internal fun estimatedRemainingReadMinutes(document: SavedDocument): Int =
    kotlin.math.ceil(estimatedReadMinutes(document) * (1.0 - progressFraction(document))).toInt()

fun capWords(text: String, maxWords: Int): String {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.size <= maxWords) return text
    return words.take(maxWords).joinToString(" ")
}

data class AiAssistantOption(
    val id: String,
    val label: String,
    val packageName: String,
    val alternatePackageNames: List<String> = emptyList(),
    val labelKeywords: List<String> = emptyList()
) {
    val packageNames: List<String>
        get() = (listOf(packageName) + alternatePackageNames).filter { it.isNotBlank() }.distinct()
}

enum class LibraryViewMode(val label: String, val icon: String) {
    MEDIUM("Medium-sized icons", "▣"),
    SMALL("Small icons", "▫"),
    LIST("List", "☰"),
    DETAILS("Details", "≡"),
    TILES("Tiles", "▦")
}

val aiAssistantOptions = listOf(
    AiAssistantOption("chooser", "Choose each time", ""),
    AiAssistantOption("chatgpt", "ChatGPT", "com.openai.chatgpt"),
    AiAssistantOption(
        "gemini",
        "Gemini",
        "com.google.android.apps.bard",
        alternatePackageNames = listOf("com.google.android.googlequicksearchbox"),
        labelKeywords = listOf("gemini", "google")
    ),
    AiAssistantOption("claude", "Claude", "com.anthropic.claude"),
    AiAssistantOption(
        "copilot",
        "Copilot",
        "com.microsoft.copilot",
        alternatePackageNames = listOf("com.microsoft.bing"),
        labelKeywords = listOf("copilot", "bing")
    ),
    AiAssistantOption("perplexity", "Perplexity", "ai.perplexity.app.android", labelKeywords = listOf("perplexity")),
    AiAssistantOption(
        "grok",
        "Grok",
        "com.xai.grok",
        alternatePackageNames = listOf("ai.x.grok"),
        labelKeywords = listOf("grok")
    )
)

fun String.veritasSortKey(): String = lowercase(Locale.getDefault())

enum class ReaderMode {
    TEXT, LISTEN, ORIGINAL
}

@Composable
fun ReaderModeToggle(
    currentMode: ReaderMode,
    onModeSelected: (ReaderMode) -> Unit,
    hasCanvas: Boolean,
    modifier: Modifier = Modifier,
    showIcons: Boolean = true
) {
    val modes = remember(hasCanvas) {
        if (hasCanvas) ReaderMode.values().toList() else listOf(ReaderMode.TEXT, ReaderMode.LISTEN)
    }
    val labels = modes.map { mode ->
        com.veritas.reader.ui.screens.menuString(when (mode) {
            ReaderMode.TEXT -> R.string.ui_text
            ReaderMode.LISTEN -> R.string.ui_listen
            ReaderMode.ORIGINAL -> R.string.ui_original
        })
    }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold)
    BoxWithConstraints(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
            .padding(3.dp)
    ) {
    val minimumTabWidthPx = maxOf(with(density) { 48.dp.roundToPx() },
        labels.maxOf { textMeasurer.measure(it, style = labelStyle, maxLines = 1, softWrap = false).size.width } +
            with(density) { (8.dp + if (showIcons) 16.dp else 0.dp).roundToPx() })
    val equalWidths = constraints.hasBoundedWidth &&
        minimumTabWidthPx * modes.size + with(density) { 3.dp.roundToPx() } * (modes.size - 1) <= constraints.maxWidth
    Row(
        modifier = Modifier.fillMaxWidth().then(
            if (constraints.hasBoundedWidth && !equalWidths) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        modes.forEachIndexed { index, mode ->
            val selected = mode == currentMode
            val background = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            val textColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            val icon = when (mode) {
                ReaderMode.TEXT -> Icons.AutoMirrored.Filled.MenuBook
                ReaderMode.LISTEN -> Icons.Filled.Headphones
                ReaderMode.ORIGINAL -> Icons.Filled.Description
            }
            val modeLabel = labels[index]
            Box(
                modifier = Modifier
                    .then(if (equalWidths) Modifier.weight(1f) else Modifier.widthIn(min = with(density) { minimumTabWidthPx.toDp() }))
                    .testTag("reader-mode-${mode.name}")
                    .clip(RoundedCornerShape(9.dp))
                    .background(background)
                    .clickable { onModeSelected(mode) }
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (showIcons) Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = modeLabel,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Clip
                    )
                }
            }
        }
    }
}
}

data class VocabularyEntry(
    val word: String,
    val explanation: String,
    val source: String,
    val sentenceIndex: Int,
    val contextSentence: String? = null,
    val pronunciation: String? = null,
    val lookupId: String? = null,
    val meaningSourceUrl: String? = null,
    val examples: List<String> = emptyList()
)

fun parseVocabularyNoteContent(content: String): List<VocabularyEntry> {
    if (content.isBlank()) return emptyList()
    val chunks = content.split("\n\n")
    return chunks.mapNotNull { chunk ->
        val lines = chunk.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return@mapNotNull null
        val word = lines.getOrNull(0).orEmpty()
        val explanation = lines.getOrNull(1).orEmpty()
        val source = lines.getOrNull(2).orEmpty()
        val sentenceIndex = runCatching {
            val match = Regex("""sentence\s+(\d+)""", RegexOption.IGNORE_CASE).find(source)
            match?.groupValues?.getOrNull(1)?.toIntOrNull()?.minus(1) ?: -1
        }.getOrDefault(-1)

        var context: String? = null
        var pron: String? = null
        var lookupId: String? = null
        var meaningSourceUrl: String? = null
        val examples = mutableListOf<String>()
        for (i in 3 until lines.size) {
            val line = lines[i]
            if (line.startsWith("context:", ignoreCase = true)) {
                context = line.substringAfter("context:").trim().removeSurrounding("\"")
            } else if (line.startsWith("pronunciation:", ignoreCase = true)) {
                pron = line.substringAfter("pronunciation:").trim()
            } else if (line.startsWith("lookup:", ignoreCase = true)) {
                lookupId = line.substringAfter("lookup:").trim().takeIf { it.isNotBlank() }
            } else if (line.startsWith("meaning-source:", ignoreCase = true)) {
                meaningSourceUrl = line.substringAfter("meaning-source:").trim()
                    .takeIf { it.startsWith("https://en.wiktionary.org/") || it.startsWith("https://en-word.net/") }
            } else if (line.startsWith("example:", ignoreCase = true)) {
                line.substringAfter(":").trim().takeIf { it.isNotBlank() }?.let { examples.add(it) }
            }
        }
        VocabularyEntry(word, explanation, source, sentenceIndex, context, pron, lookupId, meaningSourceUrl, examples.distinct().take(4))
    }
}

enum class ShareScope {
    SELECTED_TEXT,
    CURRENT_SENTENCE,
    CURRENT_SECTION,
    CUSTOM_PAGE_RANGE,
    ENTIRE_DOCUMENT
}

fun getBookAndAuthor(title: String): Pair<String, String> {
    val idx = title.lastIndexOf(" - ")
    if (idx != -1) {
        val book = title.substring(0, idx).trim()
        val author = title.substring(idx + 3).trim()
        return Pair(book, author)
    }
    val idxBy = title.lastIndexOf(" by ", ignoreCase = true)
    if (idxBy != -1) {
        val book = title.substring(0, idxBy).trim()
        val author = title.substring(idxBy + 4).trim()
        return Pair(book, author)
    }
    return Pair(title, "")
}
