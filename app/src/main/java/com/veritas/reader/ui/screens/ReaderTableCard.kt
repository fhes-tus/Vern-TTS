package com.veritas.reader.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.veritas.reader.CellLines
import com.veritas.reader.CellLook
import com.veritas.reader.DarkPage
import com.veritas.reader.PaperToneMode
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.R
import com.veritas.reader.ReaderLineKinds
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTableRules
import com.veritas.reader.TableLayout
import com.veritas.reader.TableSpan
import com.veritas.reader.readableDocumentInk
import com.veritas.reader.readerPaperColors
import com.veritas.reader.readerTextFontId
import com.veritas.reader.readerTextTypeface
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.readableInk

/** What the reader or a search has marked, by sentence. A row carries a mark when any of its sentences does. */
internal data class ReaderCellMarks(
    val highlights: Map<Int, String>, val noted: Set<Int>, val matches: Set<Int>, val currentMatch: Int?, val query: String,
    val selected: IntRange? = null
)

/** The colours of a table card. [line] and [header] are seen through to [card], and [card] to the paper. */
internal data class ReaderTableColors(val card: Color, val line: Color, val header: Color, val ink: Color, val accent: Color,
    val spoken: Color, val shownView: Color, val otherView: Color, val switch: Color)

/** From the paper itself, which for aged paper is light by day and dark at night. */
internal fun readerTableColors(scheme: ColorScheme, tone: PaperToneMode): ReaderTableColors {
    val (paper, paperInk) = readerPaperColors(scheme, tone)
    val darkPaper = paper.luminance() < .4f
    val brown = if (darkPaper) paperInk else Color(0xFF8D6E63)
    val card = when (tone) {
        PaperToneMode.WARM_SEPIA -> Color(0xFFEFE4CC)
        PaperToneMode.AGED_PAPER -> if (darkPaper) Color(0xFF382E22) else Color(0xFFE0CEA6)
        PaperToneMode.DARK -> Color(0xFF22252A)
        PaperToneMode.NATURAL_WHITE -> Color(0xFFF8F9FA)
        else -> scheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val line = when (tone) {
        PaperToneMode.WARM_SEPIA, PaperToneMode.AGED_PAPER -> brown.copy(alpha = 0.25f)
        PaperToneMode.DARK -> Color(0xFF44474E).copy(alpha = 0.35f)
        PaperToneMode.NATURAL_WHITE -> Color(0xFFE2E4E8)
        else -> scheme.outlineVariant.copy(alpha = 0.25f)
    }
    val header = when (tone) {
        PaperToneMode.WARM_SEPIA, PaperToneMode.AGED_PAPER -> brown.copy(alpha = 0.12f)
        else -> scheme.primary.copy(alpha = 0.08f)
    }
    val ink = if (tone == PaperToneMode.NATURAL_WHITE) Color(0xFF1C1B1F) else paperInk
    val solidCard = card.compositeOver(paper)
    fun tint(alpha: Float, on: Color) = scheme.primary.copy(alpha = alpha).compositeOver(on)
    // The header row, then the buttons: the same accent is written on both, and on the bare card.
    val accent = readableInk(readableInk(readableDocumentInk(scheme.primary, solidCard), header.compositeOver(solidCard)), tint(.12f, solidCard))
    val quiet = ink.copy(alpha = 0.6f)
    val darkTheme = scheme.background.luminance() < .4f
    // On a paper unlike the theme (dark paper in a light app) the theme's own grey is no guide: the switch is made from the card.
    val switchFill = if (darkTheme == darkPaper) scheme.surfaceVariant.copy(alpha = 0.5f) else ink.copy(alpha = 0.08f).compositeOver(solidCard)
    if (!darkTheme && !darkPaper) return ReaderTableColors(card, line, header, ink, accent, accent, accent, quiet, switchFill)
    val switch = switchFill.compositeOver(solidCard)
    return ReaderTableColors(card, line, header, ink, accent, spoken = readableInk(accent, tint(.22f, tint(.18f, solidCard))),
        shownView = readableInk(accent, tint(.22f, switch)), otherView = readableInk(quiet.compositeOver(switch), switch), switch = switchFill)
}

/** Rows added a frame, so a long table never holds up a touch. */
private const val ROWS_A_FRAME = 20
/** Rows measured for the width of the columns. */
private const val ROWS_MEASURED = 200

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReaderComposeTableCard(
    table: PageContentSegment.Table,
    layout: TableLayout? = null,
    activeSentenceIndex: Int,
    marks: ReaderCellMarks,
    readerSettings: ReaderSettings,
    paperTone: PaperToneMode,
    onSentenceClick: (Int) -> Unit,
    onSentenceDoubleTap: (Int) -> Unit,
    onCopy: (String) -> Unit,
    onTranslate: (String, IntRange) -> Unit,
    onHighlight: (IntRange) -> Unit,
    onNote: (IntRange) -> Unit,
    onRowPlaced: (row: Int, top: Float, bottom: Float) -> Unit,
    onSkipTable: () -> Unit,
    onSeeOriginal: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, paperTone) { readerTableColors(scheme, paperTone) }
    val paperAccent = colors.accent
    val rowTextColor = colors.ink
    val lineColor = colors.line
    val hasHeader = remember(table) { ReaderTableRules.hasHeader(table.rows) }
    var isCardView by rememberSaveable(table.segmentIndex) { mutableStateOf(false) }
    val selectionColor = LocalTextSelectionColors.current.backgroundColor

    // Cells read like the text around them: the reader's own font at nine tenths of its size.
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontId = readerSettings.readerTextFontId()
    val typeface = remember(fontId, paperTone) { readerTextTypeface(context, fontId, if (paperTone == PaperToneMode.DARK) 400 else 450) }
    val boldTypeface = remember(fontId) { readerTextTypeface(context, fontId, 700, isBold = true) }
    val cellSize = (readerSettings.fontSizeSp * 0.9f).sp
    val cellStyle = remember(typeface, cellSize) { TextStyle(fontFamily = FontFamily(typeface), fontSize = cellSize, lineHeight = cellSize * 1.35f) }
    val boldFont = remember(boldTypeface) { FontFamily(boldTypeface) }
    // A table whose look is known is drawn as the document draws it: its lines, its colours, its bold words.
    val looks = remember(layout) { layout?.looks.orEmpty().associateBy { it.row to it.column } }
    val lined = layout?.grid == true
    val gridColor = colors.ink.copy(alpha = .3f)
    val ownHeader = remember(looks) { looks.values.any { look -> look.row == 0 && (look.fill != 0 || look.lines.any { it.bold.isNotEmpty() }) } }
    val padding = if (layout == null) CellPadding else 5.dp
    val fills = remember(looks, paperTone, scheme) {
        val (paper, ink) = readerPaperColors(scheme, paperTone)
        looks.values.map { it.fill }.filter { it != 0 }.distinct().associateWith { readerCellFill(Color(it), paper, ink) }
    }
    fun fillOf(row: Int, column: Int): Color? = looks[row to column]?.fill?.let(fills::get)

    fun sentencesOf(row: Int): IntRange = table.rowSentences.getOrNull(row)
        ?: (table.sentenceStartIndex + row).coerceAtMost((table.sentenceEndIndexExclusive - 1).coerceAtLeast(table.sentenceStartIndex)).let { it..it }
    val activeRow = table.rows.indices.firstOrNull { activeSentenceIndex in sentencesOf(it) } ?: -1
    // The voice counts columns inside its own sentence, which may begin in the middle of the row.
    val activeColumn = if (activeRow < 0) -1
        else PlaybackStateStore.activeTableColumnIndex.coerceAtLeast(0) + (table.firstColumn[activeSentenceIndex] ?: 0)

    var shownRows by remember(table) { mutableIntStateOf(ROWS_A_FRAME) }
    LaunchedEffect(table) {
        while (shownRows < table.rows.size) {
            withFrameNanos { }
            shownRows += ROWS_A_FRAME
        }
    }
    var menuCell by remember(table) { mutableStateOf<Pair<Int, Int>?>(null) }
    val placedTable = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun Modifier.reportRow(row: Int) = onGloballyPositioned { place ->
        placedTable[0]?.takeIf { it.isAttached }?.let { card ->
            val top = card.localPositionOf(place, Offset.Zero).y
            onRowPlaced(row, top, top + place.size.height)
        }
    }
    fun cellText(said: String, sentences: IntRange, look: CellLook? = null): AnnotatedString {
        val lines = look?.let { CellLines.drawn(said, it.lines) }
        val text = if (lines == null) AnnotatedString(said) else buildAnnotatedString {
            for (drawn in lines) {
                val marker = drawn.line.marker
                val sign = marker.ifEmpty { ReaderLineKinds.listPrefix(drawn.text)?.let { drawn.text.take(2) }.orEmpty() }
                val hangs = if (sign.isEmpty()) 0f else if (sign.first().isLetterOrDigit()) .85f else .6f
                withStyle(ParagraphStyle(textIndent = TextIndent((drawn.line.level * .8f).em, (drawn.line.level * .8f + hangs).em))) {
                    if (marker.isNotEmpty()) append("$marker ")
                    val from = length
                    append(drawn.text)
                    for (bold in drawn.bold) addStyle(SpanStyle(fontFamily = boldFont), from + bold.first, from + bold.last + 1)
                }
            }
        }
        if (marks.query.length < 2 || sentences.none { it in marks.matches }) return text
        val current = marks.currentMatch != null && marks.currentMatch in sentences
        return buildAnnotatedString {
            append(text)
            var at = text.text.indexOf(marks.query, ignoreCase = true)
            while (at >= 0) {
                addStyle(SpanStyle(color = Color.Black, background = if (current) Color(0xFFFF8F00) else Color(0xFFFFD54F)), at, at + marks.query.length)
                at = text.text.indexOf(marks.query, at + marks.query.length, ignoreCase = true)
            }
        }
    }
    fun Modifier.rowMarks(row: Int, sentences: IntRange): Modifier {
        val highlight = sentences.firstNotNullOfOrNull { marks.highlights[it] }
            ?.let { hex -> runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull() }
        val selected = marks.selected != null && sentences.any { it in marks.selected }
        return this.then(if (highlight != null) Modifier.background(highlight.copy(alpha = 0.4f)) else Modifier)
            .then(if (row == activeRow) Modifier.background(scheme.primary.copy(alpha = 0.18f)) else Modifier)
            .then(if (selected) Modifier.background(selectionColor) else Modifier)
    }
    @Composable
    fun CellWords(row: Int, column: Int, across: Int, size: TextUnit, modifier: Modifier = Modifier) {
        val spoken = row == activeRow && activeColumn in column until column + across
        val isHeaderRow = hasHeader && row == 0 && !ownHeader
        val fill = fillOf(row, column)
        val side = when (layout?.align?.getOrNull(row)?.getOrNull(column)) { TableLayout.ALIGN_CENTER -> TextAlign.Center; TableLayout.ALIGN_END -> TextAlign.End; else -> null }
        Box(
            modifier.padding(horizontal = padding - 4.dp, vertical = if (layout == null) 4.dp else 2.dp)
                .background(if (spoken) scheme.primary.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            Text(cellText(table.rows[row].getOrNull(column).orEmpty(), sentencesOf(row), looks[row to column]), if (side == null) Modifier else Modifier.fillMaxWidth(),
                style = cellStyle.copy(fontFamily = if (isHeaderRow) boldFont else cellStyle.fontFamily, fontSize = size, lineHeight = size * if (layout == null) 1.35f else 1.28f),
                color = if (fill != null) readableInk(rowTextColor, fill) else if (spoken) colors.spoken else if (isHeaderRow) paperAccent else rowTextColor, textAlign = side)
        }
    }

    Surface(modifier = modifier.padding(vertical = 6.dp), shape = RoundedCornerShape(12.dp), color = colors.card) {
        Column(Modifier.fillMaxWidth().onGloballyPositioned { placedTable[0] = it }.padding(bottom = 6.dp)) {
            TableTopRow(table.rows.size, isCardView, { isCardView = it }, colors, onSkipTable, onSeeOriginal)
            HorizontalDivider(color = lineColor.copy(alpha = 0.5f), modifier = Modifier.padding(bottom = 4.dp))

            if (!isCardView) BoxWithConstraints {
                val noteMark = if (table.rows.indices.any { row -> sentencesOf(row).any { it in marks.noted } }) 36.dp else 0.dp
                val available = maxWidth - noteMark - if (lined) 12.dp else 0.dp
                val (widths: List<Dp>, letters: TextUnit) = remember(table, layout, available, typeface, boldTypeface, cellSize, density) {
                    with(density) {
                        val paint = android.text.TextPaint().apply { this.typeface = typeface; textSize = cellSize.toPx() }
                        val bold = android.text.TextPaint().apply { this.typeface = boldTypeface; textSize = cellSize.toPx() }
                        val measured = table.rows.take(ROWS_MEASURED)
                        val heads = (if (hasHeader) measured.first() else emptyList()).toSet() +
                            looks.values.filter { look -> look.lines.any { it.bold.isNotEmpty() } }.mapNotNull { table.rows.getOrNull(it.row)?.getOrNull(it.column) }
                        val room = (padding * 2).toPx() + 2f
                        // The words of a cell over several columns do not widen the first of them.
                        val wide = layout?.spans.orEmpty().filter { it.across > 1 }.map { it.row to it.column }.toSet()
                        val single = if (wide.isEmpty()) measured else measured.mapIndexed { row, cells -> cells.mapIndexed { column, cell -> if (row to column in wide) "" else cell } }
                        // Like the page it comes from, the table takes the width of the screen when it can be read there, in smaller letters if need be.
                        listOf(1f, .9f, .82f).firstNotNullOfOrNull { scale ->
                            ReaderTableRules.fitted(single, available.toPx(), paint.measureText("m") * 7 * scale + room, layout?.widths.orEmpty()) { cell ->
                                (if (cell in heads) bold else paint).measureText(cell) * scale + room
                            }?.let { fitted -> fitted.map { kotlin.math.floor(it).toDp() } to cellSize * scale }
                        } ?: (ReaderTableRules.columnWidths(single, available.toPx(), paint.measureText("m") * 4 + room, paint.measureText("m") * 18 + room, layout?.widths.orEmpty()) { cell ->
                            (if (cell in heads) bold else paint).measureText(cell) + room
                            // Whole pixels, so that a merged cell is as wide as the cells above it.
                        }.map { if (layout == null) it.toDp() else kotlin.math.floor(it).toDp() } to cellSize)
                    }
                }
                val grid = remember(table, layout) { layout?.let { ReaderTableRules.grid(table.rows, it.spans) } }
                val runs = remember(table, grid) { grid?.let(ReaderTableRules::runs) ?: table.rows.indices.map { it..it } }
                fun lineBelow(row: Int) = if (lined) gridColor else if (hasHeader && row == 0) paperAccent.copy(alpha = 0.5f) else lineColor.copy(alpha = lineColor.alpha * 0.6f)
                val sideways = rememberScrollState()
                LaunchedEffect(activeRow, activeColumn, widths) {
                    if (activeColumn !in widths.indices || sideways.maxValue == 0) return@LaunchedEffect
                    val (left, right) = with(density) {
                        val start = widths.take(activeColumn).sumOf { it.toPx().toDouble() }.toInt()
                        start to start + widths[activeColumn].roundToPx()
                    }
                    if (left < sideways.value || right > sideways.value + sideways.viewportSize) sideways.animateScrollTo(left)
                }
                Column(Modifier.movesUnderPageCurl(sideways).horizontalScroll(sideways)
                    .then(if (lined) Modifier.padding(horizontal = 6.dp).border(1.dp, gridColor) else Modifier).testTag("reader-table-${table.segmentIndex}")) {
                    runs.takeWhile { it.first < shownRows }.forEach { run ->
                        if (grid != null) TiedRows(run, run.flatMap { grid[it] }, widths, noteMark,
                            band = { row -> Box(Modifier.reportRow(row)) },
                            cell = { cell ->
                                val sentences = sentencesOf(cell.row)
                                Box(
                                    Modifier.lineUnder(if (cell.row + cell.down - 1 < run.last) lineBelow(cell.row + cell.down - 1) else null)
                                        .then(fillOf(cell.row, cell.column)?.let { Modifier.background(it) } ?: Modifier)
                                        .then(if (lined && cell.column + cell.across < widths.size) Modifier.lineAfter(gridColor) else Modifier)
                                        .then(if (hasHeader && !ownHeader && cell.row == 0) Modifier.background(colors.header) else Modifier)
                                        .rowMarks(cell.row, sentences)
                                        .then(if (table.rows[cell.row].getOrNull(cell.column).isNullOrBlank()) Modifier.clearAndSetSemantics { } else Modifier)
                                        .combinedClickable(
                                            onClick = { onSentenceClick(sentences.first) },
                                            onDoubleClick = { onSentenceDoubleTap(sentences.first) },
                                            onLongClickLabel = menuString(R.string.ui_more),
                                            onLongClick = { menuCell = cell.row to cell.column }
                                        ),
                                    contentAlignment = when (looks[cell.row to cell.column]?.place) { 'c' -> Alignment.CenterStart; 'b' -> Alignment.BottomStart; else -> Alignment.TopStart }
                                ) { CellWords(cell.row, cell.column, cell.across, letters) }
                            },
                            note = { row ->
                                val sentences = sentencesOf(row)
                                Box(Modifier.lineUnder(if (row < run.last) lineBelow(row) else null)
                                    .then(if (hasHeader && !ownHeader && row == 0) Modifier.background(colors.header) else Modifier).rowMarks(row, sentences), contentAlignment = Alignment.CenterStart) {
                                    NoteMark(sentences, marks, paperAccent, onNote)
                                }
                            }
                        ) else {
                        val rowIndex = run.first
                        val isHeaderRow = hasHeader && rowIndex == 0
                        val sentences = sentencesOf(rowIndex)
                        val pressedAt = remember { FloatArray(1) }
                        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        Row(
                            Modifier
                                .reportRow(rowIndex)
                                .then(if (isHeaderRow) Modifier.background(colors.header) else Modifier)
                                .rowMarks(rowIndex, sentences)
                                .pointerInput(Unit) {
                                    awaitEachGesture { pressedAt[0] = awaitFirstDown(false, PointerEventPass.Initial).position.x.let { if (rtl) size.width - it else it } }
                                }
                                .combinedClickable(
                                    onClick = { onSentenceClick(sentences.first) },
                                    onDoubleClick = { onSentenceDoubleTap(sentences.first) },
                                    onLongClickLabel = menuString(R.string.ui_more),
                                    onLongClick = {
                                        var edge = 0f
                                        val column = widths.indexOfFirst { width -> edge += with(density) { width.toPx() }; pressedAt[0] < edge }
                                        menuCell = rowIndex to if (column < 0) widths.lastIndex else column
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            widths.forEachIndexed { column, width -> CellWords(rowIndex, column, 1, letters, Modifier.width(width)) }
                            if (noteMark > 0.dp) Box(Modifier.width(noteMark)) { NoteMark(sentences, marks, paperAccent, onNote) }
                        }
                        }
                        if (run.last < table.rows.lastIndex) HorizontalDivider(
                            Modifier.width(widths.fold(noteMark) { sum, width -> sum + width }), color = lineBelow(run.last)
                        )
                    }
                }
            } else {
                val headers = if (hasHeader) table.rows.first() else emptyList()
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    table.rows.take(shownRows).forEachIndexed { rowIndex, row ->
                        if (hasHeader && rowIndex == 0) return@forEachIndexed
                        val sentences = sentencesOf(rowIndex)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.card,
                            border = if (rowIndex == activeRow) BorderStroke(1.dp, paperAccent.copy(alpha = 0.6f)) else null,
                            modifier = Modifier.fillMaxWidth().reportRow(rowIndex)
                        ) {
                            Row(Modifier.rowMarks(rowIndex, sentences).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    row.forEachIndexed { column, text ->
                                        if (text.isBlank()) return@forEachIndexed
                                        val spoken = rowIndex == activeRow && column == activeColumn
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .background(if (spoken) scheme.primary.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(6.dp))
                                                .combinedClickable(
                                                    onClick = { onSentenceClick(sentences.first) },
                                                    onDoubleClick = { onSentenceDoubleTap(sentences.first) },
                                                    onLongClickLabel = menuString(R.string.ui_more),
                                                    onLongClick = { menuCell = rowIndex to column }
                                                )
                                                .padding(horizontal = 6.dp, vertical = 5.dp)
                                        ) {
                                            headers.getOrNull(column)?.takeIf { it.isNotBlank() }?.let {
                                                Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = paperAccent)
                                            }
                                            Text(cellText(text, sentences), style = cellStyle, color = rowTextColor)
                                        }
                                    }
                                }
                                NoteMark(sentences, marks, paperAccent, onNote)
                            }
                        }
                    }
                }
            }
        }
    }

    DropdownMenu(menuCell != null, { menuCell = null }) {
        // Kept while the sheet slides away, after menuCell is already empty.
        val (row, column) = remember { menuCell } ?: return@DropdownMenu
        val sentences = sentencesOf(row)
        val cell = table.rows[row].getOrNull(column).orEmpty()
        val actions = listOfNotNull<Pair<Int, () -> Unit>>(
            (R.string.reader_copy_cell to { onCopy(cell) }).takeIf { cell.isNotBlank() },
            R.string.reader_copy_table to { onCopy(table.rows.joinToString("\n") { it.joinToString("\t") }) },
            (R.string.translate_title to { onTranslate(cell, sentences) }).takeIf { cell.isNotBlank() },
            R.string.reader_highlight_row to { onHighlight(sentences) },
            R.string.reader_note_on_row to { onNote(sentences) }
        )
        for ((label, action) in actions) DropdownMenuItem({ Text(menuString(label)) }, { menuCell = null; action() })
    }
}

private val CellPadding = 8.dp

/** The colour of a cell on the paper of the reader. In the dark a light colour changes places with its dark counterpart. */
internal fun readerCellFill(fill: Color, paper: Color, ink: Color): Color = when {
    paper.luminance() >= .4f -> Color(fill.red * paper.red, fill.green * paper.green, fill.blue * paper.blue)
    fill.luminance() < .12f -> fill
    else -> DarkPage.matrix(paper.toArgb(), ink.toArgb()).let { m ->
        fun part(row: Int) = ((m[row * 5] * fill.red + m[row * 5 + 1] * fill.green + m[row * 5 + 2] * fill.blue) + m[row * 5 + 4] / 255f).coerceIn(0f, 1f)
        Color(part(0), part(1), part(2))
    }
}

private fun Modifier.lineAfter(color: Color) = drawBehind {
    val line = 1.dp.roundToPx().toFloat()
    drawRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - line, 0f), Size(line, size.height + line))
}

private fun Modifier.lineUnder(color: Color?) = if (color == null) this else drawBehind { drawRect(color, Offset(0f, size.height), Size(size.width, 1.dp.roundToPx().toFloat())) }

/** Rows that share a merged cell, with every cell as tall as its rows. [band] marks where a row stands and draws nothing. */
@Composable
private fun TiedRows(run: IntRange, cells: List<TableSpan>, widths: List<Dp>, noteMark: Dp,
    band: @Composable (Int) -> Unit, cell: @Composable (TableSpan) -> Unit, note: @Composable (Int) -> Unit) {
    val rows = run.toList()
    Layout({
        rows.forEach { band(it) }
        cells.forEach { cell(it) }
        if (noteMark > 0.dp) rows.forEach { note(it) }
    }) { parts, _ ->
        val line = 1.dp.roundToPx()
        val columns = widths.map { it.roundToPx() }
        val left = columns.runningFold(0) { sum, width -> sum + width }
        val boxes = parts.subList(rows.size, rows.size + cells.size)
        val notes = parts.drop(rows.size + cells.size)
        fun width(cell: TableSpan) = left[cell.column + cell.across] - left[cell.column]
        val heights = ReaderTableRules.rowHeights(run, cells.mapIndexed { index, cell -> cell to boxes[index].maxIntrinsicHeight(width(cell)) } +
            notes.mapIndexed { index, part -> TableSpan(rows[index], 0, 1, 1) to part.maxIntrinsicHeight(noteMark.roundToPx()) }, line)
        val top = heights.runningFold(0) { sum, height -> sum + height + line }
        val all = left.last() + noteMark.roundToPx()
        fun Measurable.fixed(width: Int, first: Int, count: Int = 1) = measure(Constraints.fixed(width, top[first + count] - top[first] - line))
        val placed = parts.take(rows.size).mapIndexed { index, part -> Triple(part.fixed(all, index), 0, top[index]) } +
            cells.mapIndexed { index, cell -> Triple(boxes[index].fixed(width(cell), cell.row - run.first, cell.down), left[cell.column], top[cell.row - run.first]) } +
            notes.mapIndexed { index, part -> Triple(part.fixed(noteMark.roundToPx(), index), left.last(), top[index]) }
        layout(all, top.last() - line) { for ((part, x, y) in placed) part.placeRelative(x, y) }
    }
}

@Composable
private fun NoteMark(sentences: IntRange, marks: ReaderCellMarks, color: Color, onNote: (IntRange) -> Unit) {
    if (sentences.any { it in marks.noted }) IconButton(onClick = { onNote(sentences) }, Modifier.size(36.dp)) {
        Icon(Icons.Outlined.EditNote, menuString(R.string.ui_note), Modifier.size(20.dp), tint = color)
    }
}

/** How many rows, how to show them, the original, and the way past the table. Wraps where one line is too narrow. */
@Composable
private fun TableTopRow(rows: Int, cards: Boolean, onCards: (Boolean) -> Unit, colors: ReaderTableColors, onSkip: () -> Unit, onSeeOriginal: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(menuString(R.string.l10n_dynamic_152, localizedUiValue(rows)), style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold, color = colors.accent)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = colors.switch) {
                Row(Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    for ((label, isCards) in listOf(R.string.ui_table_view_grid to false, R.string.ui_table_view_cards to true)) {
                        val on = cards == isCards
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (on) scheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                            modifier = Modifier.clickable { onCards(isCards) }
                        ) {
                            Text(menuString(label), Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) colors.shownView else colors.otherView)
                        }
                    }
                }
            }
            if (onSeeOriginal != null) TableChip(R.string.ui_open_original, colors.accent, menuString(R.string.picture_open_original), onSeeOriginal)
            TableChip(R.string.ui_skip_table, colors.accent, null, onSkip)
        }
    }
}

@Composable
private fun TableChip(label: Int, accent: Color, action: String?, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        modifier = Modifier.clickable(onClickLabel = action, role = Role.Button, onClick = onClick)) {
        Text(menuString(label), Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = accent)
    }
}
