# Text Extraction: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The text Vern stores is the document's real text, complete and in the right order, and older books can be refreshed without losing a note.

**Architecture:** Word, PPTX, PPT, EPUB and CSV readers each produce the same list of blocks (`DocBlock`), and one writer turns that list into the stored text used today. PDF and TXT keep their line-by-line path, which already ends in that format, and get better facts about each line. Refresh text runs the same import in the background, matches old sentences to new ones, and saves only after the owner agrees.

**Tech Stack:** Kotlin, JUnit 4, pdfbox-android 2.0.27.0, ML Kit text recognition, WorkManager. One new library: jsoup 1.24.1 (MIT), for EPUB.

**Spec:** `docs/original-view-and-extraction-design.md`, section 5 (steps 2 to 7 of section 10)

## Global Constraints

- Everything runs on the phone, offline, on Android 9 (API 28) and later, within the memory of a 4 GB phone.
- Stored books keep their format: one text with `[[VERITAS_PAGE:n]]` markers, and notes tied to sentence numbers. No existing book changes unless its owner uses Refresh text.
- Size limits stay: 64 MB a file, 16 MB a part. They apply only to parts that are read.
- Shape names and automatic picture descriptions are never added to the text.
- Vern is Apache-2.0. A new library's licence goes in `app/src/main/assets/licenses`.
- Text shown to the user goes in `strings` for all ten languages (`AppLocalizationResourcesTest` checks this).
- The owner's files are private: never in the project, never sent anywhere. Fixtures are made in test code.
- In regular expressions write `[\p{L}\p{N}_]`, never `\w` or `\b`.
- `T A B` runs the named test classes; `BUILD` is `:app:assembleDebug -PdebugApplicationIdSuffix=.checks` with the same settings:
  ```bash
  JAVA_HOME="C:\Program Files\Android\Android Studio1\jbr" ./gradlew "-Dorg.gradle.jvmargs=-Xmx3g -XX:+UseSerialGC -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --no-parallel --max-workers=2 :app:testDebugUnitTest --tests "com.veritas.reader.A" --tests "com.veritas.reader.B"
  ```
- Commit by path at the end of each task, so the uncommitted desktop work stays out. No co-author line.
- **Compare after every task from Task 2 on:** run the owner's sample files on the PC with `.artifacts/extraction-check/` (Task 1) and read the differences. Nothing that was right may get worse.

**Release note.** The simple Original View numbers its pages with the same Word and EPUB readers. After Tasks 4, 5 and 8, an older Word or EPUB book can show a page number that is off until it is refreshed. Tasks 1 to 3 can be released alone; release Tasks 4 to 14 together. In an EPUB chapter that mixes ordinary pictures with SVG-wrapped ones, an older book can show a picture one place off until it is refreshed (Task 8).

**Works with the Read page plan.** That plan's Tasks 1 and 2 come before Task 11 here, because CSV files need the better table. Its Tasks 4 to 7 come after Task 7 here.

## Review Focus

1. Two notes that land on the same sentence after a refresh: both must survive. Today one is dropped, because notes are keyed by sentence and type. (Task 13)
2. A PDF imported as pages 50 to 80: Refresh text must read those pages only, not the whole book. (Task 14)
3. A Word list that restarts, or continues after an ordinary paragraph: the numbers must match Word. (Task 5)
4. A PDF heading in capitals that wraps onto two lines: it stays one heading. (Task 9)
5. A CSV cell with a comma, a quote or a line break inside quotes: it stays one cell. (Task 11)
6. A document with a picture Vern cannot draw between two it can: the pictures after it must not move up one place. (Task 6A)

## Files

| File (in `app/src/main/java/com/veritas/reader/`) | Job |
|---|---|
| `DocumentBlocks.kt` (new) | The shared structure and its writer |
| `WordNumbering.kt`, `WordEquations.kt` (new) | List numbers; simple equations |
| `PptxPlacements.kt`, `PptxGraphics.kt` (new) | Where things stand on a slide; SmartArt and charts |
| `SlideBuildUps.kt` (new) | Finding a slide that was exported several times while it built up |
| `PictureText.kt` (new) | Merging recognised lines with typed text; drawing the picture page |
| `EpubChapterReader.kt` (new) | One EPUB chapter to blocks, with jsoup |
| `PdfLineStyles.kt`, `PdfFileScan.kt` (new) | Size, weight and spacing of lines; facts from the whole file |
| `PlainTextLayout.kt` (new) | Wrapped-line test and CSV |
| `OleCompoundFile.kt` (new) | Streams inside an old Office file |
| `SentenceMatch.kt`, `TextRefresh.kt`, `TextRefreshWorker.kt` (new) | Refresh text |
| `DocumentExtractor.kt`, `MathText.kt`, the parsers, `PdfTextCleaner.kt`, `DocumentImportWorker.kt`, `DocumentRepository.kt` | Changed as each task says |

---

## Step 2 of the design: failed imports and changed names

### Task 1: Names keep their letters, powers keep their numbers

**Files:** Modify `MathText.kt`. Test `MathTextTest.kt`. Create `.artifacts/extraction-check/` (git-ignored).

**Interfaces:** Produces `MathText.raised(digits: String): String?` and `MathText.lowered(digits: String): String?`, which return Unicode for a signed whole number and `null` for anything else.

- [ ] **Step 1: Save today's results.** Copy the PC harness from the scratchpad folder `k` into `.artifacts/extraction-check/`, with a script that extracts every sample file to `<name>.txt` in a folder given as an argument. Run it once into `before/`. Without this copy the comparison is lost when the scratchpad is cleared.
- [ ] **Step 2: Write the failing tests**

```kotlin
    @Test fun ordinaryNamesKeepTheirUnderscores() {
        for (name in listOf("temp_ambient", "cold_last_error", "APM_630", "CH_930_Analyzer", "file_1.pdf", "a_1.png",
            "https://x.com/a_2", "IMG_2023", "5_11", "T_ambient", "user_n@mail.com", "P_1_final", "docs/v_2/x", "my_x",
            "C_9_final", "MAX_9", "I_9_form", "WhatsApp_1")) assertEquals(name, MathText.beautify(name))
    }
    @Test fun mathsAndFormulasStillConvert() {
        for ((source, shown) in mapOf("H_2O" to "H₂O", "CO_2" to "CO₂", "H_2SO_4" to "H₂SO₄", "C_6H_12O_6" to "C₆H₁₂O₆",
            "x_1" to "x₁", "x_10" to "x₁₀", "x_12" to "x₁₂", "T_a" to "Tₐ", "x_i" to "x_i", "μ_0" to "μ₀",
            "v_0 = 3" to "v₀ = 3", "(a_1 + a_2)" to "(a₁ + a₂)", "x_n." to "xₙ.")) assertEquals(shown, MathText.beautify(source))
    }
    @Test fun powersTakeTheWholeNumber() {
        for ((source, shown) in mapOf("2^10" to "2¹⁰", "10^-3" to "10⁻³", "5^2+3" to "5²+3", "x^2y" to "x²y"))
            assertEquals(shown, MathText.beautify(source))
        assertEquals("⁻³", MathText.raised("-3")); assertNull(MathText.raised("th"))
    }
```

- [ ] **Step 3: Run** `T MathTextTest`. Expected: FAIL on `temp_ambient`, `x_10` and `2^10`; the older tests pass.
- [ ] **Step 4: Implement** in `beautify`. `supCharRegex` becomes `\^([+\-]?\d+|[A-Za-z0-9+\-=()])`. Outside `$…$`, the one-character underscore rule is replaced by these two; inside `$…$` and braces it stays. `EL` is one of these element symbols, longest first. The full list in `ReadingSymbols` would turn names such as `No_2` and `In_3` into formulas: `He Li Be Ne Na Mg Al Si Cl Ar Ca Cr Mn Fe Co Ni Cu Zn Br Ag Sn Ba Pt Au Hg Pb H B C N O F P S K I U V W`.

```
formula : (?<![\p{L}\p{N}_./\\@:-])(?=[A-Z])(?:EL(?:_\d{1,2}|\d{1,2})?|[()](?:_\d{1,2})?)*EL_\d{1,2}(?:EL(?:_\d{1,2})?)*(?![\p{L}\p{N}_/@\\])
variable: (?<![\p{L}\p{N}_./\\@:])([A-Za-zΑ-Ωα-ω])_([A-Za-z]|\d{1,2})(?![\p{L}\p{N}_/@\\]|\.[\p{L}\p{N}_])
```
- [ ] **Step 5: Run** `T MathTextTest ReadingSymbolsTest`. Expected: PASS.
- [ ] **Step 6: Commit** `Keep underscores in names and whole numbers in powers`.

### Task 2: One bad part no longer stops an import

**Files:** Modify `DocumentExtractor.kt`, `OriginalArchiveEntries.kt`, `DocxDocumentParser.kt`, `EpubDocumentParser.kt`, `DocumentImportWorker.kt`, `ui/ReaderViewModelImports.kt`, `ui/ReaderViewModelBatchImports.kt`, `ClassicBookDownloadWorker.kt`, strings. Test `ArchiveImportTest.kt` (new).

**Interfaces:** Produces
- `DocumentExtractor.extractDocx(file: File): ExtractionBody`, `extractEpub(file: File): ExtractionBody`; the `ByteArray` versions write a temporary file and call these
- `DocxDocument.readable: Boolean`, `EpubBook.readable: Boolean`: false when the parser could only give its placeholder sentence
- `class DamagedDocumentException(message: String) : IllegalArgumentException`
- Import output data `"skippedParts": String?`

- [ ] **Step 1: Write the failing tests** in `ArchiveImportTest`, with `zipOf` moved from `PageSentenceSyncTest` to a shared test file `TestArchives.kt`:

```kotlin
    @Test fun aLargeVideoBesideTheTextIsNeverRead()   // 17 MB of zeros at word/media/film.mp4; text is "Hello."
    @Test fun aPictureWithADamagedChecksumIsIgnored() // flip one byte of a STORED word/media/a.png; text is "Hello."
    @Test fun aDamagedMainPartIsAClearError() {
        val error = assertThrows(DamagedDocumentException::class.java) { DocumentExtractor.extractDocx(withoutMainPart) }
        assertEquals("This Word file is damaged: its main text could not be read.", error.message)
    }
    @Test fun aDocumentWithoutTextGivesNoText() {
        assertEquals("", DocumentExtractor.extractDocx(emptyBodyFile).text)
        assertEquals("", DocumentExtractor.extractEpub(epubWithoutChapters).text)
    }
```

- [ ] **Step 2: Run** `T ArchiveImportTest`. Expected: FAIL, the first with "Document archive resource is too large."
- [ ] **Step 3: Implement.**
  - `extract` copies the source once to a temporary file in `cacheDir` with `ResourceLimits.copy(…, DOCUMENT_INPUT_BYTES)`, deletes it in `finally`, and passes the file to the Word, PPTX and EPUB readers. They already have `File` overloads built on `OriginalArchiveEntries`.
  - The placeholder sentences stay for the simple Original View and never reach stored text.
  - A picture that cannot be read is skipped and counted. A missing or damaged main part throws `DamagedDocumentException`, with "Word", "PowerPoint" or "EPUB" in the message.
  - The import worker sends the skipped parts in its output beside `originalCopyWarning`, and both view models show them the same way: "%1$s was added. %2$d pictures could not be read." When a Word, PPTX, PPT, EPUB or PDF file opens but holds no text, the book is saved with an empty text and the message is "No text was found in %1$s. You can look at it in Original View, but Vern cannot read it aloud." The reader already handles a book without sentences; check that page and Listen on the phone. An empty text file and a damaged main part are refused, as today.
- [ ] **Step 4: Run** `T ArchiveImportTest DocxDocumentParserTest EpubDocumentParserTest PptxExtractorTest PageSentenceSyncTest ClassicEpubDownloadTest AppLocalizationResourcesTest`. Expected: PASS.
- [ ] **Step 5: Compare.** Two files that fail today, `pptx68` and `docx66`, and `docx50` now give text. `docx48` gives a clear message until Task 4.
- [ ] **Step 6: Commit** `Import documents that hold an oversized or damaged part`.

---

## Step 3: the shared structure, with Word on it

### Task 3: Blocks and one writer

**Files:** Create `DocumentBlocks.kt`. Modify `DocumentExtractor.kt` (`extractDocx`, `docxBlockToText`). Test `DocumentBlocksTest.kt`.

**Interfaces:** Produces

```kotlin
internal sealed interface DocBlock {
    data class Title(val text: String) : DocBlock                 // slide title: a plain line, as stored today
    data class Heading(val level: Int, val text: String) : DocBlock
    data class Paragraph(val text: String) : DocBlock             // may hold line breaks (poems, code)
    data class ListItem(val level: Int, val marker: String, val text: String) : DocBlock // "•", "◦", "3."
    data class Table(val rows: List<List<String>>) : DocBlock
    data class Note(val label: String, val text: String) : DocBlock
    data class Image(val path: String) : DocBlock                // written as [[VERITAS_IMAGE:n]], n counted from 0 on each page
    data class Code(val text: String) : DocBlock                 // each line is stored between backticks
}
internal data class DocumentPage(val number: Int, val blocks: List<DocBlock>, val tight: Boolean = false) // tight: slide lines, one line apart
internal object DocumentTextWriter { fun write(pages: List<DocumentPage>): String }
internal object ListMarkers { fun clean(marker: String): String }   // private-use and symbol bullets become "•"
```

- [ ] **Step 1: Write the failing tests**

```kotlin
    @Test fun writesTheStoredFormat() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Heading(1, "Methods"), DocBlock.Paragraph("We tested it."),
            DocBlock.ListItem(0, "1.", "Weigh"), DocBlock.Table(listOf(listOf("A", "B|C"), listOf("1\n2")))))))
        assertEquals("[[VERITAS_PAGE:1]]\n# Methods\n\nWe tested it.\n\n1. Weigh\n\n| A | B/C |\n| --- | --- |\n| 1; 2 |  |", text)
    }
    @Test fun notesComeAtTheEndOfTheirPage() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(2, listOf(DocBlock.Paragraph("One."), DocBlock.Note("1", "A source."), DocBlock.Paragraph("Two.")))))
        assertEquals("[[VERITAS_PAGE:2]]\nOne.\n\nTwo.\n\nNotes:\n\n1. A source.", text)
    }
    @Test fun symbolBulletsBecomeOneBullet() {
        for (marker in listOf("\uF0B7", "\uF0A7", "➤", "§", "o")) assertEquals("•", ListMarkers.clean(marker))
        assertEquals("a)", ListMarkers.clean("a)"))
    }
    @Test fun aPageWithoutTextIsLeftOut() { assertEquals("", DocumentTextWriter.write(listOf(DocumentPage(1, emptyList())))) }
    @Test fun picturesKeepTheirPlaceAndStartAgainOnEachPage() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Paragraph("One."), DocBlock.Image("a.png"), DocBlock.Image("b.emf"))),
            DocumentPage(2, listOf(DocBlock.Image("c.png")))))
        assertEquals("[[VERITAS_PAGE:1]]\nOne.\n\n[[VERITAS_IMAGE:0]]\n\n[[VERITAS_IMAGE:1]]\n\n[[VERITAS_PAGE:2]]\n[[VERITAS_IMAGE:0]]", text)
        assertFalse(ReaderTextIndex.hasText("[[VERITAS_PAGE:2]]\n[[VERITAS_IMAGE:0]]"))
    }
    @Test fun codeLinesAreMarked() = assertEquals("[[VERITAS_PAGE:1]]\n`a = 1`\n`  b = 2`",
        DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Code("a = 1\n  b = 2"))))))
```

- [ ] **Step 2: Run** `T DocumentBlocksTest`. Expected: FAIL, unresolved reference.
- [ ] **Step 3: Implement**, moving the table code out of `docxBlockToText`. Breaks inside a cell become `; `, and `|` inside a cell becomes `/`, because both would break the stored row. In a tight page, list items and paragraphs are one line apart, sub-items keep their two-space indent, and `Title` is followed by an empty line. `extractDocx` maps each `DocxBlock` to a `DocBlock`. A code line that holds a backtick itself is stored plain. `ReaderTextIndex.hasText(text: String): Boolean` is new: false when only page and picture markers remain. Every place that asks whether an import gave text uses it (`DocumentImportWorker` twice, and Task 2's message).
- [ ] **Step 4: Run** `T DocumentBlocksTest PageSentenceSyncTest TableExtractionAndCardTest`. Expected: PASS. The Word comparison shows no difference.
- [ ] **Step 5: Commit** `Write every document through one shared structure`.

### Task 4: Word: text that is lost or repeated

**Files:** Modify `DocxDocumentParser.kt`. Test `DocxDocumentParserTest.kt`.

**Interfaces:** No new names. Text boxes, content controls and cells come out as ordinary `DocxBlock`s in reading order, so the simple Original View gains them too.

- [ ] **Step 1: Write the failing tests**, one each, with a helper `texts(bodyXml: String): List<String>`:

| Test | Body holds | Expected |
|---|---|---|
| `textBoxesAreReadWhereTheyAreAnchored` | "Before", a run with `mc:AlternateContent` (Choice `wps:txbx` "Boxed", Fallback `v:textbox` "Boxed"), "After" | `Before, Boxed, After` |
| `contentControlsAreRead` | `w:sdt` around a paragraph, and an inline `w:sdt` in a paragraph | both texts, once |
| `cellParagraphsStayApart` | a cell with "2026", "DATE", "PROGRAMME" | cell `2026\nDATE\nPROGRAMME` |
| `nestedTablesAreReadOnce` | a table in a cell, inner cell "Inner" | "Inner" appears once |
| `deletedAndMovedTextIsLeftOut` | `w:del`, `w:moveFrom`, `w:ins` | only the inserted text |
| `tabsAndBreaksSeparateWords` | `w:tab`, `w:br`, `w:noBreakHyphen` | `A B`, `A\nB`, `A-B` |

- [ ] **Step 2: Run** `T DocxDocumentParserTest`. Expected: FAIL on the new tests.
- [ ] **Step 3: Implement.** Replace `getElementsByTagName` with a walk over child nodes that follows `w:sdtContent`, `w:ins`, `w:hyperlink`, `w:smartTag`, `mc:Choice` (or `mc:Fallback` when there is no Choice), and skips `w:del` and `w:moveFrom`. A text box's paragraphs come right after the paragraph it is anchored in. The body scanner in `parseXmlBlocks` also captures `p` and `tbl` inside body-level `w:sdt`.
- [ ] **Step 4: Run** `T DocxDocumentParserTest DocxSourceFormattingTest PageSentenceSyncTest OriginalArchiveEntriesTest`. Expected: PASS. In the comparison `docx48` now holds its whole letter.
- [ ] **Step 5: Commit** `Read Word text boxes, content controls and cells completely`.

### Task 5: Word: headings, list numbers, notes, powers and equations

**Files:** Create `WordNumbering.kt`, `WordEquations.kt`. Modify `DocxDocumentParser.kt`, `DocxSourceFormatting.kt`, `DocumentExtractor.kt`. Test `WordNumberingTest.kt`, `DocxDocumentParserTest.kt`.

**Interfaces:** Produces
- `internal class WordNumbering(numberingXml: String) { fun next(numId: String, level: Int): String }`, which counts as it is called and returns "1.", "a)", "2.1", "•"
- `internal object WordEquations { fun text(math: org.w3c.dom.Element): String }`
- `DocxStyleResolver.headingLevel(styleId: String?): Int?`
- `DocxBlock.Bullet.marker: String = "•"`, `DocxPage.notes: List<Pair<String, String>> = emptyList()`

- [ ] **Step 1: Write the failing tests**

```kotlin
    @Test fun numbersFollowTheRulesOfTheFile() {
        val list = WordNumbering(numberingXml) // numId 1: level 0 decimal "%1.", level 1 lowerLetter "%2)"; numId 2: same, startOverride 1; numId 3: "%1.%2"
        assertEquals(listOf("1.", "a)", "b)", "2.", "a)"), listOf(0, 1, 1, 0, 1).map { list.next("1", it) })
        assertEquals("1.", list.next("2", 0))          // restarts
        assertEquals("3.", list.next("1", 0))          // continues after another list
        assertEquals("•", list.next("missing", 0))
    }
```

  In `DocxDocumentParserTest`: style id "1" named "Normal Indent" is a paragraph, and style id "Titre2" named "heading 2" is `Heading(2)`; `w:outlineLvl w:val="0"` on a paragraph is `Heading(1)`; `10` + superscript `8` is `10⁸`; `26` + superscript `TH` is `26TH`; "The word" with footnote 2 gives page note `("2", "A source.")` and the sentence `The word²`; the same footnote after a digit ("in 1990") leaves no mark; `a/b` with a raised 2 gives `(a)/(b)²`; a matrix gives `[equation]`; `numId` 0 is not a list.

- [ ] **Step 2: Run** `T WordNumberingTest DocxDocumentParserTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - Heading level: the paragraph's own outline level, then the style chain's outline level, then a style *name* of "heading n" or "title". Never the style id.
  - Numbers: `w:abstractNum`, `w:lvlOverride`, `w:start`, `w:lvlText`; formats decimal, lower and upper letter, lower and upper Roman, bullet. A deeper level restarts when a higher one moves on. A level without text gives "•". Numbering set on a style counts too.
  - Notes: read `word/footnotes.xml` and `word/endnotes.xml`, skip the separator entries, attach each to the page of its mark, and map to `DocBlock.Note`. The mark stays in the sentence as raised digits (`MathText.raised`) after a letter or a closing mark. After a digit it is left out, because `1990²` would be read as a power. The voice skips these marks (reading-aloud plan, Task 3), and Original View can match the whole sentence because the real page prints the number too.
  - `w:vertAlign` superscript and subscript use `MathText.raised` and `lowered`; when those return `null` the letters stay plain.
  - Equations: runs, fractions, powers and roots are written inline. Anything else, or more than 80 characters, is `[equation]`.
  - Pages: use `w:lastRenderedPageBreak` and manual breaks when their count plus one equals `Pages` in `docProps/app.xml`; otherwise split as now.
- [ ] **Step 4: Run** `T WordNumberingTest DocxDocumentParserTest DocxSourceFormattingTest PageSentenceSyncTest`. Expected: PASS. In the comparison, 13 files change heading levels and 3 gain powers.
- [ ] **Step 5: Commit** `Read Word headings, list numbers, notes, powers and equations`.

---

## Step 4: slides and EPUB

### Task 6: PowerPoint: the right text in the right order

**Files:** Create `PptxPlacements.kt`, `PptxGraphics.kt`, `SlideBuildUps.kt`. Modify `PptxExtractor.kt`, `DocumentExtractor.kt`. Test `PptxExtractorTest.kt`, `PptxPlacementsTest.kt`, `SlideBuildUpsTest.kt`.

**Interfaces:** Produces

```kotlin
/** Fractions of the slide, 0..1. [order] is the place in the file. */
internal data class SlideBox(val left: Float, val top: Float, val right: Float, val bottom: Float)
internal data class PlacedPicture(val path: String, val box: SlideBox, val crop: SlideBox)     // crop: the visible part of the picture
internal data class PlacedText(val role: String, val box: SlideBox?, val blocks: List<DocBlock>, val order: Int)
internal data class SlidePlacement(val texts: List<PlacedText>, val pictures: List<PlacedPicture>, val hidden: Boolean)
internal object PptxPlacements {
    fun read(slideXml: String, slideRels: String, layoutXml: String, layoutRels: String, masterXml: String, masterRels: String, presentationXml: String): SlidePlacement
    fun inReadingOrder(texts: List<PlacedText>): List<PlacedText>
}
internal object PptxGraphics { fun smartArt(dataXml: String): List<DocBlock>; fun chart(chartXml: String): List<DocBlock> }
internal data class SlidePart(val box: SlideBox, val content: String)          // content: the text, or the picture's path
internal object SlideBuildUps {
    /** Runs of slides that are one slide building up. Every slide is in exactly one run; most runs hold one. */
    fun runs(slides: List<List<SlidePart>>): List<IntRange>
}
```

  `PptxSlideContent` gains `placement: SlidePlacement?`; its other fields and `renderDeckText` keep their meaning.

- [ ] **Step 1: Write the failing tests**
  - `PptxPlacementsTest`: a group at (10%, 10%), scaled by one half, with a picture inside gives the picture's real box; `a:srcRect l="25000"` gives `crop.left == 0.25f`; a placeholder without a position takes the layout's, then the master's; a layout background picture is in `pictures`, first; two boxes side by side read left then right; a box lower on the slide reads later whatever its place in the file; a grouped caption stays with its group.
  - `PptxExtractorTest`: placeholders `sldNum`, `dt` and `ftr` are left out; a slide with `show="0"` is left out while later slides keep their numbers and `pageCount` stays the full count; cell paragraphs give `2026; DATE`; `10` with `baseline="30000"` on `8` gives `10⁸`; SmartArt points "Plan" and "Build" are two bullets; a chart with title "Yield" gives `Yield` then `| Month | 2025 |` rows from its saved values; automatic numbering gives "1." and "2.".
  - `SlideBuildUpsTest`: slides {A}, {A, B}, {A, B, C} are one run; {A, B}, {A, C} are two, because B is gone; the same title with other content is two; a part moved by more than 1% of the slide is two; two equal slides are two, because nothing was added; slide numbers and footers are not parts; {A}, {X}, {A, B} are three, because only neighbours count.
  - `PptxExtractorTest`: a run of three slides stores text for the third slide only, under its own number, and `pageCount` stays the full count.
- [ ] **Step 2: Run** `T PptxPlacementsTest PptxExtractorTest SlideBuildUpsTest`. Expected: FAIL on the new tests.
- [ ] **Step 3: Implement.** Order: title first; then rows from top to bottom, where two shapes share a row when they overlap by half the height of the smaller; left to right in a row. A group counts as one shape and is ordered inside itself the same way. A shape without any position keeps its file order at the end. SmartArt comes from `ppt/diagrams/data*.xml`, following its parent links and leaving out connector points; charts from `ppt/charts/chart*.xml`. Slides are written as tight `DocumentPage`s. An empty slide is never the start of a run. In a run, notes of the earlier slides are kept and written before the last slide's notes. The Original View plan (Task 7) uses the same `SlideBuildUps`, so both sides agree.
- [ ] **Step 4: Run** `T PptxPlacementsTest PptxExtractorTest SlideBuildUpsTest PptxOriginalViewTest`. Expected: PASS. Existing expectations stay, except where one listed slide numbers as text.
- [ ] **Step 5: Commit** `Read slides in their visible order, with SmartArt and charts`.

### Task 6A: Pictures keep their places

Today no picture in the 13 sample Word files with pictures has a place in the text; all of them are shown at the end of the page. On 8 sample slides several pictures come out in the wrong order.

**Files:** Modify `DocumentExtractor.kt`, `DocxDocumentParser.kt`, `PptxExtractor.kt`, `DocumentPageImageLoader.kt`, `ReadingTextCleanup.kt`. Test `PicturePlacesTest.kt` (new), `ReadingTextCleanupTest.kt`.

**Interfaces:** Consumes `SlidePlacement`, `DocBlock.Image`. Produces
- `internal fun SlidePlacement.readerPictures(): List<PlacedPicture>`: the pictures a reader sees, in reading order
- `internal data class PageSource(val path: String, val crop: SlideBox? = null, val description: String = "", val load: () -> ByteArray)`
- `internal fun pageSources(document: DocxDocument, page: Int): List<PageSource>`, and the same for `EpubBook` and `PptxDeck`. The writer and `DocumentPageImageLoader` both use these lists, so marker n is always picture n.

- [ ] **Step 1: Write the failing tests** in `PicturePlacesTest`

| Test | Expected |
|---|---|
| Word: "Before", a picture, "After" | the marker stands between them |
| Word: a picture inside a paragraph, inside a cell, and in a text box | after that paragraph, table or box |
| Word: PNG, EMF, PNG | three markers; `pageSources` has three entries in that order |
| Slide: text at the top, picture in the middle, text below | the marker is between the two texts |
| Slide: two pictures stored right one first | left picture is 0, right is 1 |
| Slide 4 of a deck whose slide 2 is hidden | `pageSources(deck, 4)` gives slide 4's pictures |
| A logo of 2% of the slide; the same picture in the same place on 4 of 5 slides; the slide background | no marker |
| `pageSources` for every page of each made-up file | as many entries as the page has markers |

  In `ReadingTextCleanupTest`: `forDisplay("[[VERITAS_IMAGE:0]]")` is empty, so Listen shows no marker as text.

- [ ] **Step 2: Run** `T PicturePlacesTest ReadingTextCleanupTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Word: the parser always emits `DocxBlock.Image` (its bytes are already loaded only when asked), at the paragraph that holds `a:blip` or `v:imagedata`. Slides: `readerPictures` leaves out pictures under 3% of the slide, layout and master pictures, and one that stands in the same place on at least 60% of the slides and at least 4. Text and pictures are ordered together with `inReadingOrder`. The loader finds a slide by `number`, not by its position in the list, and draws only `crop`. A picture that cannot be decoded stays in the list as `null`. Books imported before this keep showing their pictures at the end of the page.
- [ ] **Step 4: Run** `T PicturePlacesTest ReadingTextCleanupTest ReaderFollowupRegressionTest PageSentenceSyncTest`, then `BUILD`. Expected: PASS. In the comparison the Word files now hold 99 markers.
- [ ] **Step 5: Commit** `Keep every picture at its place in the text`.

### Task 7: Slides that are only pictures

**Files:** Create `PictureText.kt`. Modify `DocumentExtractor.kt` (`extractPptx`, `extractDocx`), `DocumentImportWorker.kt`, strings. Test `PictureTextTest.kt`.

**Interfaces:** Consumes `SlidePlacement`, `PlacedText`. Produces

```kotlin
internal data class SeenLine(val text: String, val box: SlideBox, val confidence: Float)
internal object PictureText {
    fun worthScanning(pictures: List<PlacedPicture>): Boolean
    fun merge(typed: List<PlacedText>, seen: List<SeenLine>): List<DocBlock>
    fun withoutRepeats(slides: List<List<SeenLine>>): List<List<SeenLine>>
    suspend fun seen(bitmap: Bitmap): List<SeenLine>          // one recognition; also used by the Read page and Original View plans
    suspend fun scan(pictures: List<PlacedPicture>, aspectRatio: Float, load: (String) -> ByteArray?): List<SeenLine> // draws, calls seen, recycles
}
```

- [ ] **Step 1: Write the failing tests** for the first three functions

| Test | Expected |
|---|---|
| Twelve strips, each full width and 6% high | worth scanning; one logo of 3% × 3% is not |
| Two columns of three lines each | left column first, then the right |
| Largest line, in the top quarter, no typed title | becomes `Title` |
| Lines "• Heat", "2. Pump" | list items with markers "•" and "2." |
| A seen line that repeats typed text, apart from case and spaces | dropped |
| "University of Ghana" in the same place on 4 of 5 slides | kept on the first, dropped after |
| One word at confidence 0.3 beside a clear paragraph | dropped; the paragraph stays |

- [ ] **Step 2: Run** `T PictureTextTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** `scan` draws all pictures of one slide on one white bitmap 1,600 pixels wide, decoded no larger than needed, one picture in memory at a time; then runs the existing recogniser once. Worth scanning: the pictures cover at least 5% of the slide. Columns come from `PdfColumnDetector.detect`, fed with the line boxes on a page 1,000 units wide: it refuses a page of width 1. Same place: within 3% of the slide, on at least 60% of the scanned slides and at least 4. Unsure: confidence under 0.4 and fewer than three words. These numbers are constants in one place, to tune against a real picture deck.

  Remove `MAX_PPTX_OCR_IMAGES` and `MIN_PPTX_OCR_IMAGE_DIMENSION`. Keep each finished slide's lines in a cache file, as `extractPdfOcr` does with `page_n.txt`, so a stopped import continues where it was. Progress goes through the worker's `setProgress` with the PDF keys. The import message adds "%1$d slides were read from pictures." and names slides that gave nothing. A Word page without text that has pictures uses `scan` with one full-page box each.
- [ ] **Step 4: Run** `T PictureTextTest PptxExtractorTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** with a deck made from pictures of an owner's deck (slides exported as images): compare the text with the original deck's. Stop the import halfway and see it continue. Watch memory with `adb shell dumpsys meminfo`.
- [ ] **Step 6: Commit** `Read picture slides as whole pages`.

### Task 8: EPUB with a real HTML parser

**Files:** Create `EpubChapterReader.kt`, `app/src/main/assets/licenses/jsoup-LICENSE.txt`. Modify `app/build.gradle.kts` (`implementation("org.jsoup:jsoup:1.24.1")`), `EpubDocumentParser.kt`, `DocumentExtractor.kt`. Test `EpubChapterReaderTest.kt`, `EpubDocumentParserTest.kt`.

**Interfaces:** Produces `internal object EpubChapterReader { fun read(html: String, chapterPath: String): List<DocBlock> }` and `EpubChapter.blocks: List<DocBlock>`. `EpubChapter.paragraphs` is made from the blocks, so the simple Original View keeps working.

- [ ] **Step 1: Write the failing tests**, comparing with `DocumentTextWriter` output:

| HTML | Expected |
|---|---|
| `<p><i>j</i><i>u</i><i>s</i><i>t</i> now</p>` | `just now` |
| `<p><span>O</span>nce upon a time</p>` | `Once upon a time` |
| `it&#8217;s &mdash; &amp;lt;` | `it’s — &lt;` |
| `<title>Ch 1</title>` with `<h2>One</h2>` | `## One`, and no "Ch 1" |
| `word<a epub:type="noteref" href="#n1">1</a>.` | `word¹.` |
| `word<sup><a href="#n1">1</a></sup>`, `word<sup><a href="#n1">*</a></sup>` | `word¹`, `word` |
| `<aside epub:type="footnote" id="n1">A source.</aside>` | `Note("1", "A source.")` |
| `10<sup>8</sup>`, `26<sup>th</sup>` | `10⁸`, `26th` |
| `<p>Line one<br/>Line two</p>` | line break kept |
| `<pre>a = 1</pre>` | `Code("a = 1")` |
| `<img src="a.png"/>`, `<svg><image xlink:href="b.jpg"/></svg>`, `<img src="c.svg"/>` | three `Image` blocks, in order |
| `<ol start="3"><li>…`, nested `<ul>` | "3.", then level 1 "•" |
| `<td><p>A</p><p>B</p></td>` | `A; B` |

  In `EpubDocumentParserTest`: a spine item with `linear="no"` and the item with `properties="nav"` are left out; a chapter without a heading takes its name from the book's contents list; two spine files stay two chapters.
- [ ] **Step 2: Run** `T EpubChapterReaderTest EpubDocumentParserTest`. Expected: FAIL.
- [ ] **Step 3: Implement** with `Jsoup.parse(html, "", Parser.xmlParser())` when the file starts as XHTML, otherwise the HTML parser. Block elements start a new block; every other tag adds no space. When a chapter has no heading but the contents list names it, that name is written as its heading, so Contents in the reader still lists the chapter. A chapter of pictures only uses `PictureText.scan`.
- [ ] **Step 4: Run** `T EpubChapterReaderTest EpubDocumentParserTest EpubHeadingsTest PageSentenceSyncTest ClassicEpubDownloadTest`, then `BUILD`. Expected: PASS. `epubExtractionChapterCount…` keeps passing.
- [ ] **Step 5: Commit** `Read EPUB chapters with an HTML parser`.

---

## Step 5: PDF, TXT and CSV

### Task 9: PDF: headings, paragraphs and raised numbers

**Files:** Create `PdfLineStyles.kt`. Modify `PdfColumnExtractor.kt`, `PdfTextCleaner.kt`, `DocumentExtractor.kt` (`smartFormatPdfContent`). Test `PdfTextCleanerTest.kt`, `PdfLineStylesTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class PdfLineStyle(val text: String, val size: Float, val bold: Boolean, val gapBefore: Float, val indent: Float) // gap and indent in units of size
internal data class PdfPageText(val text: String, val styles: List<PdfLineStyle>)
internal data class PdfPageContext(val styles: List<List<PdfLineStyle>> = emptyList(), val bodySize: Float = 0f)
// PdfPageTextExtractor:
fun readPage(document: PDDocument, pageNumber: Int): PdfPageText      // extractPage returns readPage(…).text
// PdfTextCleaner, beside the existing cleanPages:
internal fun cleanPages(pageTexts: List<String>, pageNumbers: List<Int>, options: PdfImportOptions, context: PdfPageContext): PdfCleanupResult
// PdfLineStyles.kt:
internal fun raisedDigits(text: String, sizes: FloatArray, baselines: FloatArray): String
```

- [ ] **Step 1: Write the failing tests**, body size 10:
  - "The Results Of The Study" at size 10, not bold, normal gap, followed by "Were Clear In All Cases." stays in its paragraph. The same line at size 14 is `# …`.
  - A 120-letter line at size 14 is not a heading. "1 In this study we measured the yield of maize and" followed by a small-letter line is not a heading, before and after `smartFormatPdfContent`.
  - "CHAPTER TWO" at size 10 is still a heading.
  - Two lines at size 16, "EFFECTS OF RAINFALL ON" and "MAIZE YIELD", give one heading: `# EFFECTS OF RAINFALL ON MAIZE YIELD`.
  - `gapBefore = 1.8f` where the page's usual gap is 1.2 starts a paragraph; so does `indent = 1.5f` after a line without indent. A whole page indented the same way starts none.
  - `raisedDigits("108", sizes 10,10,6, last baseline raised by 4)` is `10⁸`; the same with "word1" is `word¹`, which the voice skips; equal sizes stay `108`.
  - A line starting with U+F0B7 or U+F0A7 starts with `• ` instead.
- [ ] **Step 2: Run** `T PdfTextCleanerTest PdfLineStylesTest`. Expected: FAIL on the new tests.
- [ ] **Step 3: Implement.** Collect size, weight (from the font's name or descriptor) and position in `PdfLayoutProbeStripper`; styles are matched to lines by their text without spaces. With a style, a line is a heading when it is at most 90 letters, does not run on, and: is a structural chapter heading, or is at least 1.3 times the body size, or matches today's word rules and is bold or at least 1.05 times the body size. Without styles, today's rules stand, so the existing tests keep their meaning. A paragraph starts at 1.35 times the usual gap, or at an indent of one letter size after an unindented line. Raised: at most 0.75 of its neighbour's size and at least 0.2 of it higher; digits only. Give `smartFormatPdfContent` the same 90-letter and run-on limits.
- [ ] **Step 4: Run** `T PdfTextCleanerTest PdfLineStylesTest PdfColumnExtractorTest TableExtractionAndCardTest`. Expected: PASS.
- [ ] **Step 5: Compare**, reading the academic PDFs' headings by eye. *Atomic Habits* must not lose words (21 missing today).
- [ ] **Step 6: Commit** `Find PDF headings and paragraphs by their look`.

### Task 10: PDF: the whole file, not one batch

**Files:** Create `PdfFileScan.kt`. Modify `PdfTextCleaner.kt`, `DocumentExtractor.kt` (`extractPdfChunk`, `extractPdf`, `extractPdfOcr`), `DocumentImportWorker.kt`. Test `PdfTextCleanerTest.kt`, `PdfFileScanTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class PdfFileScan(val runningLines: Set<String>, val hyphenated: Set<String>, val bodySize: Float)
internal object PdfFileScanner {
    fun scan(document: PDDocument, pages: IntRange): PdfFileScan                                  // at most 40 pages, spread evenly
    fun summarize(pages: List<PdfPageText>): PdfFileScan
}
// PdfPageContext gains: val scan: PdfFileScan? = null, val before: String? = null, val after: String? = null
// extractPdfChunk gains the last parameter: scan: PdfFileScan? = null
```

- [ ] **Step 1: Write the failing tests**
  - `summarize`: "Rainfall and Maize 12", "… 13", "… 14" at the top of 10 of 40 pages is a running line; a line on 3 of 40 is not; "well-known" inside a line is in `hyphenated`.
  - `cleanPages`: "well-" / "known" gives `well-known` when `hyphenated` holds it, "obser-" / "vation" gives `observation`.
  - Pages "… the ones with the best initial" and "ideas but the ones who changed. Then more." give page 1 ending in `changed.` and page 2 starting with `Then more.`.
  - The same two pages in separate batches, using `after` for the first and `before` for the second, give the same text as in one batch.
  - A next page that starts with a heading, a table or a capital letter is not joined.
- [ ] **Step 2: Run** `T PdfTextCleanerTest PdfFileScanTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Running line: one of the first or last three lines, on at least 4 scanned pages and 25% of them; add these to the batch's own findings. Page join: when a page ends without a sentence end, move the next page's text up to its first sentence end; both batches work it out from the same two pages, so nothing has to be kept between them. The worker scans once and passes the same scan to every batch. In `extractPdfOcr`, render a page inside the semaphore, not before it.
- [ ] **Step 4: Run** `T PdfTextCleanerTest PdfFileScanTest PdfSentenceLocatorTest PageSentenceSyncTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone:** a sentence across two pages is highlighted on both, a 60-page scanned PDF imports without the app being closed, and the first pages of a long book still open within a few seconds.
- [ ] **Step 6: Commit** `Clean PDF pages with facts from the whole file`.

### Task 11: Text files and CSV

**Files:** Create `PlainTextLayout.kt`. Modify `DocumentExtractor.kt` (`extractPlainText`, `normalizePlainTextParagraphs`), `ImportTextCleanup.kt`. Test `PlainTextLayoutTest.kt`.

**Interfaces:** Produces `internal object PlainTextLayout { fun isWrapped(text: String): Boolean; fun table(text: String): DocBlock.Table?; fun pages(table: DocBlock.Table, rows: Int = 40): List<DocumentPage> }`

- [ ] **Step 1: Write the failing tests.** Ten lines of 68 to 72 letters: wrapped. A poem of 16 short lines, a shopping list, and code: not wrapped, and their lines are kept. `name,note\nKofi,"Accra, Ghana"\nAma,"said ""hi""\nand left"` gives three rows, with the cells `Accra, Ghana` and `said "hi"\nand left`. `a;b\n1,5;2` splits at `;`. A tab file splits at tabs. One column gives `null` and stays plain text. `pages` of a heading and 90 rows gives three pages, each starting with the heading row. In `ImportTextCleanupTest`: a Markdown fence is stored as code lines between backticks, `> Quoted` keeps its `> `, and a line of `---` becomes `* * *`.
- [ ] **Step 2: Run** `T PlainTextLayoutTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Wrapped: at least 8 lines, the 90th percentile of their length is 50 to 100 letters, and 70% of the lines not ending a paragraph are within 15 letters of it. Only then are lines joined as today. `.csv` and `.tsv` use `table`; the separator is the one of comma, semicolon and tab that gives the most rows of equal width. The table goes through `pages` and `DocumentTextWriter`, so a long file never puts thousands of rows on one page. The reader already draws `> ` as a quotation and backticks as code.
- [ ] **Step 4: Run** `T PlainTextLayoutTest ImportTextCleanupTest TextImportDecoderTest`. Expected: PASS.
- [ ] **Step 5: Commit** `Keep the lines of poems and code, and import CSV as a table`.

---

## Step 6: old PowerPoint

### Task 12: Read PPT by its structure

**Files:** Create `OleCompoundFile.kt`. Rewrite `PptLegacyExtractor.kt`. Modify `DocumentExtractor.kt`. Test `OleCompoundFileTest.kt`, `PptLegacyExtractorTest.kt`.

**Interfaces:** Produces `internal class OleCompoundFile(bytes: ByteArray) { fun stream(name: String): ByteArray? }` and `PptLegacyExtractor.slides(bytes: ByteArray): List<DocumentPage>`. `isPptFile` and `extract(bytes): ExtractionBody` keep their signatures; the simple Original View also calls `extract`.

- [ ] **Step 1: Write the failing tests**, with a test helper that builds a small compound file (512-byte sectors, one allocation sector, one directory sector, streams padded past 4,096 bytes) and one small stream in the mini area:
  - `stream("PowerPoint Document")` returns the bytes, a small stream returns its bytes, an unknown name `null`; a chain that loops, or a sector past the end, throws `DamagedDocumentException`, not an endless loop.
  - Slides stored second-first but listed first-second come out in list order, numbered 1 and 2.
  - Master text "Click to edit Master title style" and the name "___PPT10" never appear.
  - A title, a body with three paragraphs and a text box give `Title`, three list items and a paragraph; notes give `Paragraph("Notes: …")` at the end of the slide, as PPTX does today.
  - A protected file gives "This presentation is password-protected. Remove the password, then import it again."
  - The old test with a bare header and no directory is replaced: such a file is damaged.
- [ ] **Step 2: Run** `T OleCompoundFileTest PptLegacyExtractorTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The way to a slide's text:
  1. "Current User" stream → offset of the last UserEditAtom (0x0FF5) → its chain of PersistDirectoryAtoms (0x1772), newest first → offset of each object.
  2. Document (0x03E8) → the SlideListWithText (0x0FF0) of instance 0 gives the slides in order (SlidePersistAtom, 0x03F3); instance 1 is masters and is ignored.
  3. In each Slide (0x03EE), every shape's text comes from its own TextChars (0x0FA0) or TextBytes (0x0FA8), or from the list by OutlineTextRefAtom (0x0F9E). TextHeader (0x0F9F) types 0 and 6 are titles. Order the rest by the shape's anchor (0xF010), as in Task 6.
  4. Leave out placeholder types for date, slide number and footer (OEPlaceholderAtom, 0x0BC3), and slides hidden in the slide-show atom (0x03F9).
  5. Notes (0x03F0): text of type 2 only.
  6. Protected: the Current User token is 0xF3D1C4DF, or the UserEditAtom carries an encryption reference.

  0x0D ends a paragraph and 0x0B is a line break. Without a readable edit chain, use the Document and Slide records in file order.
- [ ] **Step 4: Run** the same tests. Expected: PASS. Then run the 9 public samples in the scratchpad: slide counts match, and no master text is read. The samples stay out of the project.
- [ ] **Step 5: Commit** `Read old PowerPoint files by their own slide list`.

---

## Step 7: Refresh text

### Task 13: Match old sentences to new ones and save

**Files:** Create `SentenceMatch.kt`, `TextRefresh.kt`. Modify `DocumentRepository.kt`. Test `SentenceMatchTest.kt`, `TextRefreshTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class PlacedSentence(val index: Int, val sure: Boolean)
internal object SentenceMatch { fun place(old: List<String>, new: List<String>): List<PlacedSentence> }      // one entry for each old sentence
internal data class TextRefreshPreview(val documentId: String, val previousText: String, val newText: String, val pageCount: Int,
    val matched: Int, val unmatched: Int, val mayHoldEdits: Boolean)
internal fun moveAnnotations(annotations: List<ReaderAnnotation>, places: List<PlacedSentence>, newSize: Int): List<ReaderAnnotation>
// DocumentRepository:
internal fun previewRefresh(document: SavedDocument, newText: String, pageCount: Int): TextRefreshPreview
internal fun saveRefreshedText(preview: TextRefreshPreview): SavedDocument?      // null when the book changed meanwhile
```

- [ ] **Step 1: Write the failing tests**

```kotlin
    @Test fun repairedSentencesAreFound() {
        val old = listOf("The tempₐmbient value was 108 units.", "O nce upon a time.", "Next.", "Slide 4", "Next.")
        val new = listOf("Contents", "The temp_ambient value was 10⁸ units.", "Once upon a time.", "Next.", "A new line here.", "Next.")
        val places = SentenceMatch.place(old, new)
        assertEquals(listOf(1, 2, 3, 5), listOf(0, 1, 2, 4).map { places[it].index })
        assertTrue(places[0].sure); assertFalse(places[3].sure)          // "Slide 4" is gone: nearest place, not sure
    }
    @Test fun aSentenceJoinedAcrossPagesIsFound()   // old "the best initial" + "ideas changed.", new one sentence: both sure, same index
    @Test fun aHeadingThatSwallowedAParagraphIsFound() // old one long sentence, new three: sure, at the first of them
    @Test fun nothingIsLostWhenTwoNotesMeet() {
        // two NOTE annotations on old sentences 3 and 4, which are now one sentence
        assertEquals("first\n\nsecond", moveAnnotations(notes, places, newSize = 5).single().note)
    }
    @Test fun aLongBookIsMatchedQuickly()           // 20,000 sentences in under 5 seconds
```

- [ ] **Step 2: Run** `T SentenceMatchTest TextRefreshTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Compare only letters and digits, after NFKC and lower case; this makes ₐ equal a, ⁸ equal 8, and hides added spaces.
  1. Join each side into one string, remembering where every sentence starts.
  2. Fixed points: compared sentences of 12 letters or more that occur once on each side, kept only while their order rises.
  3. Between two fixed points, look for the old sentence's letters inside the new text; then its first 24 letters; then its last 24. Several hits: the one nearest the expected place.
  Picture markers are left out on both sides before matching.
  4. Shorter than 12 letters: the same neighbour before or after must also match.
  5. Otherwise: the place in proportion between the fixed points, `sure = false`.

  `moveAnnotations`: move each annotation to its place, then call `mergeOnSameSentence` (in `ExtractedTextEditing.kt`, already built): notes that meet on one sentence are joined with every text and recording.

  `saveRefreshedText` shares one private function with `saveEditedDocumentText`: new file, notes and row change together in one transaction. It names the body `fresh-<uuid>.txt`, sets the new page count, and moves the reading position with `place`. `mayHoldEdits` is true when the body is neither `<id>.txt` nor `fresh-…`: the text editor already saves under another name, so earlier edits are recognised too. A restored backup also has another name, which is why the message says "may".
- [ ] **Step 4: Run** `T SentenceMatchTest TextRefreshTest ExtractedTextEditingTest`. Expected: PASS.
- [ ] **Step 5: Commit** `Match notes and place to freshly extracted text`.

### Task 14: The Refresh text action

**Files:** Create `TextRefreshWorker.kt`, `ui/ReaderViewModelRefresh.kt`, `RefreshTextUi.kt`. Modify `MainDialogsAndImportUi.kt` (book details content), `DocumentExtractor.kt`, strings in ten languages. Test `TextRefreshTest.kt`.

**Interfaces:** Consumes `previewRefresh`, `saveRefreshedText`, `PdfFileScanner.scan`. Produces `DocumentExtractor.extractAgain(context: Context, original: Uri, document: SavedDocument, previousText: String, onProgress: suspend (Int, Int) -> Unit): ExtractedImport` and `internal fun importedPages(previousText: String): IntRange?`

What the owner will see in a book's details, under the overview. **This sketch is approved together with the plan, or changed first:**

```
  Refresh text                                  ┌──────────────────────────────────┐
  Reads this book again from its        tap →   │ Use the new text?                │
  original file, with Vern's                    │                                  │
  latest improvements.                          │ 39 of 41 notes and highlights    │
                                                │ were matched. The other 2 stay   │
  While it works:                               │ at the nearest place.            │
  Reading the text again… page 40 of 213        │                                  │
                                                │ You may have edited this text by │
                                                │ hand. Those edits will be        │
                                                │ replaced.                        │
                                                │                                  │
                                                │  Keep the old text   [ Use it ]  │
                                                └──────────────────────────────────┘
```

- [ ] **Step 1: Write the failing tests** for the parts without a screen: `importedPages` of a text with markers 50 to 80 is `50..80`, and `null` without markers; a new text equal to the old gives "The text is already up to date." and saves nothing; blank new text is refused; a book edited between preview and save returns `null` and keeps everything.
- [ ] **Step 2: Run** `T TextRefreshTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The worker is unique per book (`refresh-text-<id>`), runs in the foreground like an import, and writes its result to `cacheDir/refresh/<id>.txt`, so closing the app does not lose it. It extracts a PDF in the same batches as an import, over `importedPages` only. The dialog appears when the book's details are open and a result is waiting. Saving stops playback of that book first and clears the saved place inside a sentence, as the text editor does. The action is not shown while the book is still importing, for web articles and pasted text, or when the original is missing; for a missing file show the existing "Find the file". Build the screen parts from `ui/kit`.

  Strings: `refresh_text`, `refresh_text_about`, `refresh_text_working`, `refresh_text_ask`, `refresh_text_matched` ("%1$d of %2$d notes and highlights were matched."), `refresh_text_unmatched` ("Not matched: %1$d. They stay at the nearest place."), `refresh_text_edited`, `refresh_text_use`, `refresh_text_keep`, `refresh_text_same`, `refresh_text_failed`. The two number messages avoid plural forms on purpose; the sketch's wording follows them.
- [ ] **Step 4: Run** `T TextRefreshTest AppLocalizationResourcesTest VernKitTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** in the `.checks` app: import a Word file and a PDF with the released code's text, add notes, highlights and a bookmark, then refresh. Every note must exist afterwards, on its sentence or the nearest one. Repeat with "Keep the old text": nothing changes. Close the app during a refresh and open it again.
- [ ] **Step 6: Record** in `progress.md` the commands run, failures seen, what was checked and what was not.
- [ ] **Step 7: Commit** `Add Refresh text to a book's details`.
