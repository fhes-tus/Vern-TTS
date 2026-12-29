# The Read Page: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On the Read page you can select past the screen, tables and pictures are as usable as the text around them, and writing inside pictures can be read, heard and found.

**Architecture:** The page stays what it is: one column of prose, tables and pictures (`PageContentSegment`). Tables and pictures move out of `ReaderPageItemView.kt` (1,721 lines) into files of their own, with their rules in plain functions that tests can call. Words found in pictures are stored beside the book by page and picture number. The voice says them as extra parts of the sentence they follow, so sentence numbers never change.

**Tech Stack:** Kotlin, Jetpack Compose, `ui/kit`, JUnit 4, ML Kit text recognition, PDFBox-Android. No new library.

**Spec:** `docs/original-view-and-extraction-design.md`, sections 14.4 and 14.5

## Global Constraints

- Sentence numbers, notes, reading position and page numbers of existing books never change.
- Everything runs on the phone, offline, on Android 9 (API 28) and later, within the memory of a 4 GB phone.
- Build UI from `com.veritas.reader.ui.kit`, never from Material 3 directly (`VernKitTest` checks this). No emoji. Borders only show state.
- Text shown to the user goes in `strings` for all ten languages (`AppLocalizationResourcesTest` checks this).
- Every screen change below has a sketch. The sketches are approved with this plan, or changed first.
- In regular expressions write `[\p{L}\p{N}_]`, never `\w` or `\b`.
- `T A B` runs the named test classes; `BUILD` is `:app:assembleDebug -PdebugApplicationIdSuffix=.checks` with the same settings:
  ```bash
  JAVA_HOME="C:\Program Files\Android\Android Studio1\jbr" ./gradlew "-Dorg.gradle.jvmargs=-Xmx3g -XX:+UseSerialGC -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --no-parallel --max-workers=2 :app:testDebugUnitTest --tests "com.veritas.reader.A" --tests "com.veritas.reader.B"
  ```
- Commit by path at the end of each task, so the uncommitted desktop work stays out. No co-author line.

**Order.** Tasks 1 to 3 need nothing else and can be released first. Task 2 must come before extraction Task 11 (CSV). Tasks 4 to 7 come after extraction Task 7.

## Review Focus

1. Selecting while the voice is reading: the page must not jump back to the spoken sentence. (Task 1)
2. A table whose cell holds two sentences: both halves belong to one row, for the voice and for highlights. (Task 2)
3. "Part of me wanted to stay." and "Book now to save 20%." are sentences, not titles. (Task 3)
4. A photo from a phone, 4,000 × 3,000 pixels, on a phone with little memory: it opens large without closing the app. (Task 4)
5. The screen is off and the voice reaches a page nobody has opened: the words in its pictures are still read. (Task 7)

## Files

| File (in `app/src/main/java/com/veritas/reader/`) | Job |
|---|---|
| `SentenceSpan.kt` (new) | Turning a first and last sentence into a selection |
| `ui/screens/ReaderSelectableText.kt` (new) | The text view that reports a moving selection, and the edge-scroll rule |
| `ReaderTableRules.kt`, `ui/screens/ReaderTableCard.kt` (new) | Table rules; drawing the table |
| `ReaderLineKinds.kt` (new) | Which line is a title, a list item or holds a link |
| `ui/screens/ReaderPictures.kt` (new) | Picture frames, the full-screen viewer, the picture-text strip |
| `PdfDrawnFigures.kt` (new) | Finding charts that are drawn, not stored as pictures |
| `PictureWords.kt` (new) | What kind of picture it is, its words, storage and background scan |
| `DocumentPageImageLoader.kt`, `PdfIllustrationExtractor.kt`, `PlaybackService.kt`, `ui/ReaderViewModelSearchAndEditor.kt`, `ui/screens/ReaderPageItemView.kt`, `ui/screens/ReaderScreen.kt` | Changed as each task says |

---

### Task 1: Selecting past the screen

**Files:** Create `SentenceSpan.kt`, `ui/screens/ReaderSelectableText.kt`. Modify `ReaderPageItemView.kt` (`ReaderProseBlock`), `ReaderScreen.kt`, `ReaderTextFormattingHelper.kt` (selection menu), strings. Test `SentenceSpanTest.kt`, `SelectionEdgeTest.kt`, androidTest `ReaderSelectionScrollTest.kt`.

**Interfaces:** Produces

```kotlin
internal object SelectionEdge {
    /** Pixels to scroll (negative is up) when the end being moved is on a line within 1.5 lines of an edge; 0 otherwise. */
    fun scrollBy(lineTop: Float, lineBottom: Float, viewTop: Float, viewBottom: Float): Float
}
internal class ReaderSelectableText(context: Context) : TextView(context) { var onSelectionMoved: ((movedOffset: Int) -> Unit)? }
internal object SentenceSpan { fun select(model: ReaderTextModel, first: Int, last: Int): ReaderTextSelection }
```

**What the owner will see.** Dragging a handle to the edge scrolls by itself. The selection menu gets one new entry, "Select to here":

```
  …and the results were clear.            tap "Select to here"      ┌────────────────────────────────────┐
  [ Copy ] [ Highlight ] [ Select to       ───────────────────▶     │ Go to the last sentence and tap it │
            here ]  ⋮                                               │                          Cancel    │
                                                                    └────────────────────────────────────┘
  You scroll or turn pages freely. After the tap, everything between is highlighted:

  ┌───────────────────────────────────────────────────────────┐
  │ 14 sentences, pages 3–4                              ✕    │
  │ [ Copy ] [ Highlight ] [ Note ] [ Listen ] [ More ]       │
  └───────────────────────────────────────────────────────────┘
```

- [ ] **Step 1: Write the failing tests**

```kotlin
class SelectionEdgeTest {   // a screen from 100 to 1100, lines 40 high
    @Test fun theMiddleOfTheScreenDoesNotScroll() = assertEquals(0f, SelectionEdge.scrollBy(500f, 540f, 100f, 1100f))
    @Test fun theLastLineAndAHalfScrollsThreeLinesDown() = assertEquals(120f, SelectionEdge.scrollBy(1010f, 1050f, 100f, 1100f))
    @Test fun theFirstLineAndAHalfScrollsThreeLinesUp() = assertEquals(-120f, SelectionEdge.scrollBy(110f, 150f, 100f, 1100f))
}
class SentenceSpanTest {
    private val model = ReaderTextIndex.build("[[VERITAS_PAGE:1]]\nOne. Two.\n\n[[VERITAS_IMAGE:0]]\n\n[[VERITAS_PAGE:2]]\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\nThree.")
    @Test fun crossesPicturesTablesAndPages() {
        val all = SentenceSpan.select(model, 0, model.sentences.lastIndex)
        assertEquals("One. Two.\n\nA\tB\n1\t2\n\nThree.", all.text)      // no markers, no table lines
        assertEquals(model.sentences.indices.toList(), all.sentenceIndexes)
    }
    @Test fun aTapAboveTheStartWorksToo() = assertEquals(SentenceSpan.select(model, 0, 1), SentenceSpan.select(model, 1, 0))
}
```

  On a device (`ReaderSelectionScrollTest`): with a selection open in Scrolling layout, scrolling so that the page number changes keeps the selection; a drag that starts while text is selected scrolls the page; while text is selected and the voice moves on, the page does not move.

- [ ] **Step 2: Run** `T SelectionEdgeTest SentenceSpanTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - `ReaderSelectableText.onSelectionChanged` compares with the last start and end, and reports the one that moved. The page works out that line's place and calls `animateScrollBy` with the result of `scrollBy`, 150 ms, on `pageScrollState`, or on `continuousState` in Scrolling layout. One change at the edge gives one step; the finger is then over new text, which gives the next change. Nothing has to know whether the finger is still down.
  - The visible area ends at the dock when the dock is showing.
  - The touch listener calls `requestDisallowInterceptTouchEvent(true)` only when the selection began in the same touch. Today it does so whenever something is selected, which is why the page cannot be scrolled.
  - `ReaderProseBlock` no longer clears a selection because `isVisiblePage` became false. In paged layout a page turn still clears it, except during "Select to here".
  - "Select to here" keeps the first sentence number in `ReaderScreen`, allows page turns, and takes the next tap on a sentence, table row or picture as the end. Back or Cancel leaves it. The bar is one `ui/kit` card at the place of the dock. Its actions call the same functions as the selection menu, which already work on `sentenceIndexes`.
  - A span over 500 sentences can be copied but not highlighted; the bar says so.
- [ ] **Step 4: Run** `T SelectionEdgeTest SentenceSpanTest ReaderScreenWiringTest VernKitTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone:** drag a handle from the middle of a page to its end and back, in both layouts, with small and large text; copy ten sentences across two pages; highlight across a table. Compare the copied text with the page.
- [ ] **Step 6: Commit** `Let a selection run past the screen`.

### Task 2: Tables

**Files:** Create `ReaderTableRules.kt`, `ui/screens/ReaderTableCard.kt`. Modify `ReaderPageItemView.kt` (move `ReaderComposeTableCard` out; `parseTableContentSegments`), `ui/screens/AudioModeScreen.kt` (`ListenTableRowCard`), strings. Test `ReaderTableRulesTest.kt`, `TableExtractionAndCardTest.kt`.

**Interfaces:** Produces

```kotlin
internal object ReaderTableRules {
    fun hasHeader(rows: List<List<String>>): Boolean
    /** One width a column, in the unit [measure] returns; stretched to [available] when the table is narrower. */
    fun columnWidths(rows: List<List<String>>, available: Float, min: Float, max: Float, measure: (String) -> Float): List<Float>
}
// PageContentSegment.Table: rowSentenceIndices becomes rowSentences: List<IntRange>
internal data class ReaderCellMarks(val highlights: Map<Int, String>, val noted: Set<Int>, val matches: Set<Int>, val currentMatch: Int?, val query: String)
```

**What the owner will see.** Columns line up in every row, cells use the reader's own font and size, and highlights, notes and search matches show in the row. A long press on a cell opens a small menu:

```
  Crop          Yield 2024    Yield 2025                    long press on a cell
  ─────────────────────────────────────────                 ┌───────────────┐
  Maize         1.9 t/ha      2.4 t/ha                      │ Copy cell     │
  Rice          2.8 t/ha      3.1 t/ha   ▣ note             │ Copy table    │
  ░Cassava░░░░░░14.0 t/ha░░░░░15.2 t/ha░░  being read       │ Translate     │
                                                            │ Highlight row │
                                                            │ Note on row   │
                                                            └───────────────┘
```

- [ ] **Step 1: Write the failing tests**

| Test | Rows | Expected |
|---|---|---|
| `aFirstRowOfWordsIsAHeader` | `Crop, Yield` / `Maize, 2.4` | header |
| `yearsMayBeAHeader` | `Crop, 2024, 2025` / `Maize, 1.9, 2.4` | header |
| `aFirstRowOfDataIsNot` | `Maize, 2.4` / `Rice, 3.1` | none |
| `aFirstRowWithAnEmptyCellIsNot` | `Name:, ` / `Date:, ` | none; an empty *first* cell is allowed |
| `aLongFirstRowIsNot` | a first cell of 80 letters | none |
| `aTableOfOneRowAlwaysShows` | one row | no header; Cards view shows one card |
| `columnsShareOneWidth` | cells of 30, 400 and 90 with min 60, max 240, available 300 | `60, 240, 90` |
| `narrowTablesFillThePage` | 100 and 100, available 300 | `150, 150` |

  In `TableExtractionAndCardTest`: the row `| He came. She left. | 2 |` is one row whose `rowSentences` holds every sentence index of that line; rows with different numbers of cells keep their cells.

- [ ] **Step 2: Run** `T ReaderTableRulesTest TableExtractionAndCardTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The first row is a header unless it looks like data: a number in a column whose other cells are numbers too (years 1900 to 2099 do not count), an empty cell after the first, more than 60 letters in a cell, or no second row. This replaces the design's "only when the file marks one": the stored text has no place for such a mark, and only 49 of the 164 sample tables carry one.
  - Widths are measured with the reader's typeface at 0.9 of its size, minimum 4 and maximum 18 letters "m"; longer cells wrap. Above 200 rows, the first 200 are measured.
  - A row is active, highlighted, noted or matched when any of its sentences is. Search words are marked inside the cell. Notes show a small mark at the row's end that opens the note.
  - Rows are added 20 a frame, as long prose already is. CSV files arrive in pages of 40 rows (extraction Task 11), so no page holds thousands.
  - Following: the active row's own top is reported instead of the table's, and the sideways scroll moves to the active column.
  - The table's own "Skip table" button stays. Double tap on a row reads from there, as in prose.
  - Listen: no card for a row whose cells are all empty; "TABLE HEADER" becomes a string resource.
- [ ] **Step 4: Run** `T ReaderTableRulesTest TableExtractionAndCardTest ReaderFollowupRegressionTest VernKitTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone:** a wide table read aloud (both directions follow), a table on each paper tone, large text, highlight and note on a row and the same row in Book notes, one-row and 200-row tables.
- [ ] **Step 6: Commit** `Make tables part of the page`.

### Task 3: Titles, lists, links, footnotes and code

**Files:** Create `ReaderLineKinds.kt`. Modify `ReaderTextFormattingHelper.kt` (`applyMarkdownLine`, `isReaderHeadingLine`, `readerListPrefix`; remove the unused picture and table span code), `ReaderOutlineHelper.kt` (same title rule), `ReaderPageItemView.kt`, strings. Test `ReaderLineKindsTest.kt`, `OutlineRegressionTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class ListPrefix(val indent: Int, val marker: String, val contentStart: Int)
internal data class PageLink(val range: IntRange, val address: String)
internal object ReaderLineKinds {
    fun isTitle(line: String): Boolean
    fun listPrefix(line: String): ListPrefix?
    fun links(text: String): List<PageLink>
    /** The start of note [label] on this page, when the raised digits at [offset] are a note's number; else null. */
    fun noteFor(pageText: String, offset: Int): Int?
}
```

**What the owner will see.** Web addresses are underlined. A tap asks first:

```
  ┌───────────────────────────────────┐        A tap on a raised number, as in "result²",
  │ Open this link in the browser?    │        shows that note in a small card at the bottom,
  │ who.int/data/maize                │        with "Go to note".
  │              Cancel   [ Open ]    │
  └───────────────────────────────────┘
```

- [ ] **Step 1: Write the failing tests**

```kotlin
    @Test fun titlesNeedANumberOrAShortLine() {
        for (line in listOf("Chapter 1", "CHAPTER ONE", "Part II", "Part Two: The River", "Book 3", "Introduction", "Prologue", "METHODS AND MATERIALS", "# Results"))
            assertTrue(line, ReaderLineKinds.isTitle(line))
        for (line in listOf("Part of me wanted to stay.", "Book now to save 20%.", "Introduction to the topic was given by the dean.",
            "Chapter by chapter we moved on", "Preface it with a joke, she said.", "NASA.")) assertFalse(line, ReaderLineKinds.isTitle(line))
    }
    @Test fun everyMarkerIsAList() {
        for ((line, marker) in listOf("• a" to "•", "1. a" to "1.", "a) b" to "a)", "(iv) b" to "(iv)", "iv. b" to "iv.", "2.1 Soil" to "2.1", "◦ b" to "◦"))
            assertEquals(line, marker, ReaderLineKinds.listPrefix(line)?.marker)
        assertEquals(1, ReaderLineKinds.listPrefix("  • a")?.indent)
        for (line in listOf("I. Asimov wrote it", "3.5 kg of rice", "2.1 million people", "a man came", "2024 was wet")) assertNull(line, ReaderLineKinds.listPrefix(line))
    }
    @Test fun linksStopBeforeTheFullStop() = assertEquals(listOf("https://who.int/a_(b)", "https://www.fao.org", "mailto:info@who.int"),
        ReaderLineKinds.links("See https://who.int/a_(b). Or www.fao.org, info@who.int; not e.g.this").map { it.address })
    @Test fun aNoteNumberFindsItsNote() {
        val page = "The result² was clear. 10² units.\n\nNotes:\n\n1. First.\n\n2. A source."
        assertEquals(page.indexOf("2. A source."), ReaderLineKinds.noteFor(page, page.indexOf("²")))
        assertNull(ReaderLineKinds.noteFor(page, page.indexOf("10²") + 2))
    }
```

- [ ] **Step 2: Run** `T ReaderLineKindsTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Title words (chapter, part, book, section) need a number after them, as digits, a Roman numeral or a word up to "twenty"; or the line is the word alone. "Introduction", "Preface", "Prologue", "Epilogue" are titles alone or before a colon. Lines in capitals keep today's rule, without a closing full stop. A single capital letter and a full stop is a list only for a) or (a) forms, because it is usually an initial. "2.1" is a list marker only before a capital letter. Each level indents by 16 dp. Links are found in the text shown, and a tap is checked in `onSingleTapConfirmed` before the bars are toggled. Only `https`, `http` and `mailto` open. Lists of pages in Contents use the same `isTitle`, so the outline of an existing book can lose a false entry; notes and positions do not move.
- [ ] **Step 4: Run** `T ReaderLineKindsTest OutlineRegressionTest OutlineHierarchyTest SmartOutlineSynthesisTest ReaderUiTest EpubHeadingsTest ReaderNavigationTest ReaderFollowupRegressionTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** with a thesis, a novel and a Markdown file. Read Contents of each before and after.
- [ ] **Step 6: Commit** `Recognise titles, lists, links and notes on the page`.

### Task 4: Picture frames and the full picture

**Files:** Create `ui/screens/ReaderPictures.kt`. Modify `DocumentPageImageLoader.kt`, `ReaderPageItemView.kt` (move `ReaderInlineIllustration` and `ReaderImageViewerDialog` out; draw unplaced pictures with the same frame), strings. Test `PictureFrameTest.kt`, androidTest `InlineIllustrationInstrumentedTest.kt`.

**Interfaces:** Consumes `pageSources` (extraction Task 6A). Produces

```kotlin
internal enum class PictureProblem { NOT_DRAWABLE, DAMAGED }                  // EMF, WMF and SVG files; anything that fails to decode
internal data class PagePicture(val bitmap: Bitmap?, val width: Int, val height: Int, val description: String, val problem: PictureProblem? = null)
// DocumentPageMedia becomes DocumentPageMedia(val pictures: List<PagePicture>, val followingTexts: List<String?> = emptyList())
suspend fun DocumentPageImageLoader.loadFullPicture(context: Context, repository: DocumentRepository, documentId: String, pageNumber: Int, index: Int, maxPixels: Long): Bitmap?
internal object PictureFrame { fun size(width: Int, height: Int, pageWidthDp: Float, screenHeightDp: Float): Pair<Float, Float> }
```

**What the owner will see.** The frame takes the picture's shape instead of a fixed box, and one tap opens the full picture. Double tap zooms in and back.

```
  today: always 280 high                 after: the picture's own shape
  ┌──────────────────────────┐           ┌──────────────────────────┐
  │        ┌──────┐          │           │  a wide chart            │
  │ empty  │ icon │  empty   │           └──────────────────────────┘
  │        └──────┘          │                  ┌──────┐
  └──────────────────────────┘                  │ icon │   small ones stay small
                                                └──────┘
  This picture cannot be shown here.     for EMF, WMF and SVG drawings
  [ Open Original View ]
```

- [ ] **Step 1: Write the failing tests** for `PictureFrame.size` (page 340 dp wide, screen 800 dp high): 1,200 × 600 gives 340 × 170; 90 × 90 gives 90 × 90; 600 × 3,000 gives 107 × 533, two thirds of the screen; 0 × 0 gives a 340 × 120 message frame.

  On a device: a PNG with a clear background on Dark paper has a light backing; a 4,000 × 3,000 JPEG opens in the viewer with at least 2,000 pixels across; an EMF shows the message; the text of a page without pictures is on screen in the first frame.

- [ ] **Step 2: Run** `T PictureFrameTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The page picture is decoded to the page's width in pixels, not to 720. `loadFullPicture` allows 8 million pixels, or 4 million when `AppMemory.lowRam`, and is released when the viewer closes.
  - The viewer allows zoom up to two screen pixels for each picture pixel, at least 3 times, and keeps the picture on screen. Its frame shows the page picture until the full one is ready.
  - Only a page with a picture marker, or a PDF page, waits for its pictures, at most 300 ms as today. All others show at once.
  - Light backing: `Color(0xFFF4F1EA)` behind a picture with an alpha channel when the paper is dark.
  - `description` is the file's own (`alt`, `wp:docPr descr`), then the caption line that follows, then "Picture %1$d of %2$d". Descriptions Office makes by itself ("A picture containing…", "Description automatically generated") are not used.
  - SVG drawings get the message instead of a new library. Original View shows them. An SVG that only wraps a photograph already comes through as that photograph.
- [ ] **Step 4: Run** `T PictureFrameTest VernKitTest AppLocalizationResourcesTest ReaderFollowupRegressionTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** the Word thesis, two decks and an EPUB with pictures, in portrait, landscape and Scrolling. Watch memory with `adb shell dumpsys meminfo` while opening ten full pictures.
- [ ] **Step 6: Commit** `Give pictures their own shape and full size`.

### Task 5: Pictures and drawn charts in PDFs

**Files:** Create `PdfDrawnFigures.kt`. Modify `PdfIllustrationExtractor.kt`, `DocumentPageImageLoader.kt`. Test `PdfDrawnFiguresTest.kt`, androidTest `PdfIllustrationInstrumentedTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class InkBox(val left: Float, val top: Float, val right: Float, val bottom: Float, val ruled: Boolean) // one drawn path; ruled: only level and upright lines
internal object PdfDrawnFigures {
    fun find(ink: List<InkBox>, words: List<PdfLineBox>, pageWidth: Float, pageHeight: Float): List<PdfLineBox>
}
```

- [ ] **Step 1: Write the failing tests** for `find`: 60 small paths in one area of a third of the page are one figure, with the words touching it included; a table made of ruled lines is none; a line under a page header is none; a frame around the whole page is none; two groups 100 points apart are two; 60 paths scattered among body text are none.

  On a device: a page with five pictures gives five; a 6,000 × 4,000 photo is included; a chart drawn with lines gives one picture of its part of the page.
- [ ] **Step 2: Run** `T PdfDrawnFiguresTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The extractor's path methods, empty today, record each path's box. Boxes closer than 12 points join. A group is a figure when it has at least 20 paths that are not all ruled, covers 3 to 80% of the page, and body-text lines cover less than a third of it. The figure is drawn with `PdfPageSource` and cut out. Large pictures are read with `getImage(null, step)`, where step keeps the longer side at or under 2,000 pixels. At most 12 pictures a page.
- [ ] **Step 4: Run** `T PdfDrawnFiguresTest PdfColumnExtractorTest`, then `BUILD`, then `PdfIllustrationInstrumentedTest` on the phone. Expected: PASS.
- [ ] **Step 5: Check** ten academic PDFs from the samples by eye: every chart found, no table or header taken for one. Record the counts in `progress.md`.
- [ ] **Step 6: Commit** `Show all pictures and drawn charts of a PDF page`.

### Task 6: Words inside pictures

**Files:** Create `PictureWords.kt`. Modify `ReaderPictures.kt`, `ReaderPageItemView.kt`, `DocumentRepository.kt` (`deleteDocument`, `saveRefreshedText`), strings. Test `PictureWordsTest.kt`.

**Interfaces:** Consumes `PictureText.seen(bitmap)`, `SeenLine`, `loadFullPicture`. Produces

```kotlin
internal enum class PictureKind { WRITING, LABELS, NONE }
internal data class PictureWords(val picture: Int, val kind: PictureKind, val lines: List<String>, val added: Boolean = false)
internal object PictureWordsRules {
    fun read(picture: Int, seen: List<SeenLine>, typedOnPage: String): PictureWords
    fun spoken(words: PictureWords, opening: String): String
}
internal class PictureWordsStore(context: Context) {              // filesDir/picture_words/<document id>.json, not in backups
    fun page(documentId: String, page: Int): List<PictureWords>?  // null: not scanned yet
    fun save(documentId: String, page: Int, words: List<PictureWords>)
    fun all(documentId: String): Map<Int, List<PictureWords>>
    fun remove(documentId: String)
}
internal object PictureWordsScanner { suspend fun page(context: Context, repository: DocumentRepository, documentId: String, page: Int): List<PictureWords> }
```

**What the owner will see.** Under the picture, folded at first:

```
  ┌──────────────────────────────┐
  │          [ picture ]         │
  └──────────────────────────────┘
  ▸ Text in this picture (14 lines)

  ▾ Text in this picture (14 lines)
    Kofi: Are we meeting at four?
    Ama: Yes, at the lab.
    …
    [ Copy ] [ Translate ] [ Listen ] [ Add to page ]
```

- [ ] **Step 1: Write the failing tests**

| Test | Seen lines | Expected |
|---|---|---|
| `aScreenshotIsWriting` | ten lines of three words or more, confidence 0.9 | `WRITING`, top to bottom |
| `aDiagramIsLabels` | "Wrist", "Thumb", "Servo motor", apart from each other | `LABELS` |
| `labelsGetAPause` | the same | spoken "Text in picture. Wrist. Thumb. Servo motor." |
| `writingKeepsItsSentences` | "Are we meeting", "at four?" | spoken "Text in picture. Are we meeting at four?" |
| `aPhotoIsNothing` | "7:42", "SAMSUNG" | `NONE` |
| `unsureWordsAreNothing` | four words at confidence 0.3 | `NONE` |
| `anEquationIsNothing` | "∫ x2 dx = 1/3 x3 + C" | `NONE` |
| `typedTextIsNotRepeated` | the lines of the caption, typed on the page | dropped |

  Store: what is saved is read back; a damaged file counts as not scanned; `remove` deletes only that book's file.

- [ ] **Step 2: Run** `T PictureWordsTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Kept lines: confidence of 0.5 or more and at least one word of two letters. `NONE` below four words in all, or when more than a third of the signs are mathematical. `WRITING` when half of the lines have three words or more; otherwise `LABELS`. Order and columns come from `PictureText.merge`. The scanner does one page at a time behind a mutex, on a picture of at most 1,600 pixels, and saves the result, also when it is empty. It runs when a page has been open for half a second, for that page only. Deleting a book removes its file. Refresh text removes it too, because pictures may get new numbers. The strip is drawn only for `WRITING` and `LABELS` that are not `added`.
- [ ] **Step 4: Run** `T PictureWordsTest VernKitTest AppLocalizationResourcesTest TextRefreshTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** with the owner's files: 20 pictures of all kinds. Write down the kind each was given and correct the limits above if more than two are wrong. Scrolling stays smooth while a page is scanned.
- [ ] **Step 6: Commit** `Keep the words found in pictures beside the book`.

### Task 7: Hearing, finding and adding picture text

**Files:** Modify `PictureWords.kt`, `PlaybackService.kt`, `ui/ReaderViewModelSearchAndEditor.kt`, `ui/ReaderUiState.kt`, `ui/screens/ReaderMenusAndSearchUi.kt` (`SearchPanel`), `ui/screens/ReaderPictures.kt`, `ui/screens/AudioModeScreen.kt`, strings. Test `PictureSpeechTest.kt`, `ExtractedTextEditingTest.kt`.

**Interfaces:** Consumes `PictureWordsRules.spoken`, `InlineIllustrationPlanner.anchors`. Produces

```kotlin
internal object PicturePlaces {
    /** For each picture of a page, the sentence it is read after: its marker, else the end of the paragraph before it, else the page's last sentence. */
    fun sentences(model: ReaderTextModel, page: Int, pictures: Int, followingTexts: List<String?>): Map<Int, Int>   // picture -> sentence index
}
internal fun ReaderTextIndex.addPictureText(rawText: String, storedPageCount: Int, sentence: Int, lines: List<String>): String
```

- [ ] **Step 1: Write the failing tests**
  - `PicturePlaces`: a marker gives its own sentence; a picture without a marker whose following text is found gives the last sentence of the paragraph before; a picture with neither gives the page's last sentence.
  - The spoken parts of a sentence followed by a picture are the sentence's parts, then the picture's, in the same voice, each with `sourceStart == sourceEnd == original.length`, so no word on the page lights up for them. A marker sentence, silent by itself, gives the picture's parts only.
  - `addPictureText` puts the lines after the sentence, one paragraph for `WRITING`, one line each for `LABELS`; sentences before it keep their numbers, and notes after it move with their sentences through `saveEditedDocumentText`.
  - Search for a word that is only in a picture returns the sentence the picture is read after, marked as "in a picture"; a word in both is listed once for each.
- [ ] **Step 2: Run** `T PictureSpeechTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - `PlaybackService.speakCurrent` adds the picture's segments to `parts`. `SpeechPartSequence` already plays several parts for one sentence and moves on once at the end, so pause, sleep timer and progress need no change. A marker sentence is skipped only when it has no picture parts. `maybePrequeueNext` and `runOnAfter` stop before a sentence that has a picture.
  - When a page starts, the service asks the scanner for this page and the next, so it also works with the screen off. Words not ready in time are passed over; the voice never waits.
  - While they are read, the strip opens and Listen shows the lines under the small title "Text in picture".
  - Cloud voices and the phone's voices say it too. Saved audio files do not include it for now.
  - Search covers pictures that have been scanned, which means pages already opened or heard. The panel says "in a picture" beside the count.
  - "Add to page" saves through `saveEditedDocumentText`, marks the picture `added`, and offers Undo.
- [ ] **Step 4: Run** `T PictureSpeechTest PictureWordsTest SpeechPartSequenceTest SpeechPartBoundariesTest ReliabilityLogicTest ExtractedTextEditingTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** with Kitten, Vern Lite and the phone's voice: a page with a screenshot, a page with a diagram, the same with the screen off, pausing in the middle of picture text, and skipping forwards and back over it. Add one screenshot's text to the page and see that notes after it stay on their sentences.
- [ ] **Step 6: Record** in `progress.md` the commands run, what was heard and seen, and what was not checked. Commit `Read, find and add the words in pictures`.

## Left out on purpose

- A switch for picture text: the owner listens first (design 14.4).
- Showing SVG drawings on the Read page, and picture text in saved audio.
- Merged table cells: the text is kept in the first cell of the merge.
