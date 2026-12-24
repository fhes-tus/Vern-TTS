# The New Original View: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Slides, Word files, EPUB books and text files look like the real document in Original View, with highlight, tap, select, paper tones and page following as good as on PDF pages.

**Architecture:** Slides and Word pages are drawn by a bundled web renderer in a small WebView behind the screen. It hands each finished page to the app as a picture, with the place of every word. The app then shows it with what PDF pages already use: `OriginalPages` (turning, curl, scrolling), the tone filter, zoom, and `PdfSentenceLocator`. EPUB and text files are shown live in the same WebView, in a locked frame. Today's simple view stays as the fallback, unchanged.

**Tech Stack:** Kotlin, Jetpack Compose, Android System WebView, `@silurus/ooxml` 0.91.2 and `@silurus/ooxml-legacy-office` (MIT), JUnit 4, Node 20 for building the bundled files. No new Android library.

**Spec:** `docs/original-view-and-extraction-design.md`, sections 7 and 9 (steps 8 to 13 of section 10)

## Global Constraints

- PDF and image files keep today's viewer and code.
- The page in the WebView has no network and no access to other files. Scripts inside a book never run. Links ask before the browser opens.
- A half-drawn page is never shown. If a sentence cannot be found on the page, nothing is highlighted.
- Only the current page and its neighbours are kept in memory; everything is released on closing.
- Works on Android 9 (API 28) and later. If the WebView is missing, too old or fails, the simple view opens with a line saying why.
- The simple view (`DocumentCanvasUi.kt` and its loaders) is frozen: only faults are fixed.
- The renderer is pinned to one version and kept in the project. Its licences and those of the fonts go in `app/src/main/assets/licenses`.
- Text shown to the user goes in `strings` for all ten languages. UI comes from `ui/kit`.
- The owner's files are private: never in the project, never sent anywhere.
- `T A B` runs the named test classes; `BUILD` is `:app:assembleDebug -PdebugApplicationIdSuffix=.checks` with the same settings:
  ```bash
  JAVA_HOME="C:\Program Files\Android\Android Studio1\jbr" ./gradlew "-Dorg.gradle.jvmargs=-Xmx3g -XX:+UseSerialGC -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --no-parallel --max-workers=2 :app:testDebugUnitTest --tests "com.veritas.reader.A" --tests "com.veritas.reader.B"
  ```
- Commit by path at the end of each task. No co-author line.

**Comes after** the extraction plan (at least Tasks 4 to 8) and the reading-aloud plan: highlighting matches the stored text with the real page.

**Release.** The new view for each format is switched on by its own task (`OriginalRendererSupport.READY`), so EPUB can be released before slides, and slides before Word.

**App size.** About 6 MB more to download: 2.5 for slides and Word, 0.6 for old PowerPoint, 3.1 for fonts.

## Review Focus

1. The same sentence twice on one page ("Thank you."): the one after the last spoken place lights up. (Task 4)
2. Turning Word pages by hand while the voice reads: the page stays where it was put until the voice reaches a new page. (Task 9)
3. The app goes to the background and Android closes the WebView: coming back shows the same page, not a blank one. (Task 3)
4. An EPUB with a dark or coloured design of its own, on Dark paper: the text is readable. (Task 5)
5. A slide 4:3 in landscape, and a tall Word page in portrait: the whole page fits, sharp when zoomed. (Task 6)

## Files

| File | Job |
|---|---|
| `tools/original-view/` (new): `package.json`, `build.mjs`, `test/` | The pinned renderer; copies what is needed into the app; tests for the page's script |
| `app/src/main/assets/original/` (new): `page.html`, `page.js`, `chapter.js`, `renderer/`, `fonts/` | What runs in the WebView |
| `OriginalPageServer.kt` (new) | Answers every request the page makes, and refuses all others |
| `OriginalRenderer.kt` (new) | Owns the WebView: start, messages, crash, release |
| `OriginalRendererSupport.kt` (new) | New view or simple view, and why |
| `OriginalPageIndex.kt` (new) | Which sentence is on which real page |
| `OriginalPicturePage.kt` (new) | Drawing a page picture with highlight, tap and selection |
| `OriginalChapterPage.kt`, `PlainPageHtml.kt` (new) | EPUB chapters; text, CSV and HTML files as a page |
| `SlideFinalState.kt` (new) | Slide parts that end hidden |
| `ActualDocumentView.kt`, `PdfSentenceLocator.kt` | Changed as each task says |

Kotlin files are in `app/src/main/java/com/veritas/reader/`.

---

## Step 8 of the design: prove it inside Vern

### Task 1: The renderer inside the app, measured

This task decides how the rest is built. **Stop after it and tell the owner the numbers.**

**Files:** Create `tools/original-view/package.json`, `build.mjs`, `test/page.test.mjs`; `assets/original/page.html`, `page.js`, `renderer/`, `fonts/`; `OriginalPageServer.kt`; licences. Test `OriginalPageServerTest.kt`, androidTest `OriginalRendererProofTest.kt`.

**Interfaces:** Produces

```kotlin
internal class PageAnswer(val mimeType: String, val body: InputStream?, val status: Int, val headers: Map<String, String>)
internal class OriginalPageServer(private val asset: (String) -> InputStream?, private val book: BookFiles) {
    fun answer(url: String): PageAnswer            // https://original.vern/app/… , /book , /part/<path>; 403 for everything else
}
internal interface BookFiles { fun whole(): InputStream; fun part(path: String): InputStream? }
```

`page.js`, called from the app, answers through one bridge object `Vern.say(json)`:

| Call | Answer |
|---|---|
| `open({kind: "slides" or "word" or "oldSlides"})` | `{at:"opened", pages, final}`; for Word again when the count grows, and `final:true` at the end |
| `draw(page, widthPx)` | `{at:"page", page, width, height, jpeg, words:[[text,x,y,w,h]…], links:[[address,x,y,w,h]…], notes, hidden}` with x, y, w and h as parts of the page, 0 to 1 |
| `words(page)` | `{at:"words", page, words}` without a picture |
| `close()` | nothing |
| any failure | `{at:"failed", what, page, message}` |

- [ ] **Step 1: Write the failing tests**
  - `OriginalPageServerTest`: `/app/page.html` is `text/html`, `.mjs` is `text/javascript`, `.wasm` is `application/wasm`; `/part/../../databases/x`, `https://example.com/a.png`, `http://original.vern/app/page.html` and `file:///sdcard/x` are 403 without a body; every HTML answer carries `Content-Security-Policy: default-src 'none'; script-src 'self' 'wasm-unsafe-eval' blob:; worker-src 'self' blob:; connect-src 'self' blob: data:; img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'; frame-src 'self'`.
  - `page.test.mjs` (`node --test tools/original-view`): `splitWords(run, measure)` turns "Hello big world", 150 wide, into three words with their own places; a run turned by 90° gives its outer box; a tab or an object gives nothing.
- [ ] **Step 2: Run** `T OriginalPageServerTest` and the Node test. Expected: FAIL.
- [ ] **Step 3: Implement.** `build.mjs` copies the module files that `pptx.mjs` and `docx.mjs` reach (117 files), the wasm files and the fonts (Tinos, Arimo, Carlito, Caladea, Material Icons), and writes `renderer/versions.json` with version and SHA-256 of each. It is run by hand, not by Gradle, and its result is committed. The page uses an import map for the module's own companion file, loads with `progressiveLayout: true` and `mode: 'worker'`, `fontFiles` with the substitutions tried on 24 December 2026, and turns bitmaps into JPEG at quality 0.92 with `OffscreenCanvas.convertToBlob`. The WebView settings: JavaScript on, file and content access off, no database, no mixed content.
- [ ] **Step 4: Measure on the Galaxy A17** with `OriginalRendererProofTest`, on files pushed to the test app's own folder with `adb` and removed afterwards: two decks, the 104-page and the 6-page Word file, and one EPUB chapter in a frame with `sandbox="allow-same-origin"`.

| Measured | Good enough |
|---|---|
| Page asked for → picture in the app, 1,080 wide | under 400 ms for a slide or an open Word page |
| Memory of the app and its WebView together, 104-page file open and read aloud | under 600 MB; no page lost while turning 30 pages |
| The WebView draws while it is one pixel large behind the screen | yes, also after 5 minutes of reading |
| A tap inside the locked frame reaches Vern's script; a script inside the book does not run | both |
| Workers and wasm load through `OriginalPageServer` | yes |

- [ ] **Step 5: Find the oldest version that works.** Run `page.html` with the same files in Chromium 91, 98, 105 and 113 on the PC (`playwright-core`, `executablePath`), then set `OriginalRendererSupport.MIN_VERSION`. Expected from the features used: 98.
- [ ] **Step 6: Decide.** If a picture takes longer than 400 ms or memory is over the limit, the page is shown directly in the WebView for the current page, and only its neighbours are pictures. Tasks 6 and 9 then change: the highlight and the tone are drawn by the page, as in Task 5. Everything else stays.
- [ ] **Step 7: Record** the table with its results in `progress.md` and in design section 7.4. Commit `Bundle the page renderer and measure it inside Vern`.

### Task 2: New view or simple view

**Files:** Create `OriginalRendererSupport.kt`. Modify `ActualDocumentView.kt`, strings. Test `OriginalRendererSupportTest.kt`, androidTest `OriginalCanvasInstrumentedTest.kt`.

**Interfaces:** Produces

```kotlin
internal enum class SimpleViewReason { WEBVIEW_MISSING, WEBVIEW_OLD, PAGE_FAILED, FILE_FAILED }
internal object OriginalRendererSupport {
    const val MIN_VERSION = 98                                   // from Task 1
    val READY: Set<OriginalKind>                                 // empty now; later tasks add their kind
    fun major(versionName: String?): Int?
    fun reason(installed: Int?, crashes: Int, fileFailed: Boolean): SimpleViewReason?
    fun installedVersion(): Int?                                 // WebView.getCurrentWebViewPackage()
}
```

**What the owner will see**, above the page, only when the simple view stands in for the real one:

```
 ┌──────────────────────────────────────────────────────┐
 │ Simple view. Update Android System WebView to see     │
 │ the real pages.                          [ Update ] ✕ │
 └──────────────────────────────────────────────────────┘
   missing:      "Simple view. Android System WebView is switched off or missing."   [ Open Play Store ]
   page failed:  "Simple view. The real pages stopped working for this book."        [ Try again ]
   file failed:  "Simple view. This file cannot be shown as real pages."
```

- [ ] **Step 1: Write the failing tests**: `major("104.0.5112.69")` is 104, `major(null)` and `major("")` are null; `reason(null, 0, false)` is `WEBVIEW_MISSING`, `reason(97, …)` is `WEBVIEW_OLD`, `reason(98, 1, false)` is null, `reason(120, 2, false)` is `PAGE_FAILED`, `reason(120, 0, true)` is `FILE_FAILED`; missing wins over the others.
- [ ] **Step 2: Run** `T OriginalRendererSupportTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The check runs each time a book is opened. Crashes are counted per book while the app runs. "Update" opens `market://details?id=` with the package that provides the WebView, or its web address when there is no Play Store. Closing the line hides it for this visit. The simple view is today's code, called unchanged.
- [ ] **Step 4: Run** `T OriginalRendererSupportTest VernKitTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check** on the phone with Android System WebView switched off (Settings → Apps), then on again: the line appears, then goes away. Chrome may take over on some phones; note what happens.
- [ ] **Step 6: Commit** `Choose the simple view when the real pages cannot be shown`.

### Task 3: One WebView, kept in order

**Files:** Create `OriginalRenderer.kt`. Test `OriginalRendererMessagesTest.kt`, androidTest `OriginalRendererProofTest.kt`.

**Interfaces:** Consumes Task 1's calls. Produces

```kotlin
internal data class RenderedOriginalPage(val page: Int, val bitmap: Bitmap, val words: List<PdfPageChar>, val links: List<PageArea>, val notes: String?, val hidden: Boolean)
internal data class PageArea(val address: String, val left: Float, val top: Float, val right: Float, val bottom: Float)
internal class OriginalRenderer(context: Context, book: BookFiles, kind: OriginalKind) : AutoCloseable {
    val pages: StateFlow<Int>; val counting: StateFlow<Boolean>; val failure: StateFlow<SimpleViewReason?>
    val view: WebView                                                        // attached behind the page, or shown for chapters
    suspend fun page(index: Int, widthPx: Int): RenderedOriginalPage?       // from the cache, or drawn
    suspend fun words(index: Int): List<PdfPageChar>?
    override fun close()
}
internal object OriginalMessages { fun parse(json: String): OriginalMessage }   // sealed: Opened, Page, Words, Failed
```

- [ ] **Step 1: Write the failing tests** for `OriginalMessages.parse`: each answer of Task 1's table; places are turned into page points on a page 1,000 wide; a cut-off or unknown message gives `Failed`, never an exception. On a device: page 3 asked for twice is drawn once; asking for 5, 6, 7 quickly draws 7 first; after `onRenderProcessGone` the next request starts a new WebView; `close` leaves no WebView (`dumpsys meminfo` shows 0 after a collection).
- [ ] **Step 2: Run** `T OriginalRendererMessagesTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** One request at a time; a newer request for the visible page goes first. The cache holds three pictures, or two when `AppMemory.lowRam`. `onRenderProcessGone` returns true, counts one crash, throws the WebView away and draws again; the second crash sets `PAGE_FAILED`. A request without an answer for 20 seconds counts as a crash. On `ON_STOP` the pictures stay and the WebView is paused. The renderer's priority is `RENDERER_PRIORITY_BOUND`, so Android closes it before the voice. `proguard-rules.pro` keeps methods marked `@JavascriptInterface`; without that the release app gets no answers.
- [ ] **Step 4: Run** `T OriginalRendererMessagesTest`, then `BUILD`, then the proof test on the phone. Expected: PASS.
- [ ] **Step 5: Commit** `Run the page renderer safely`.

---

## Step 9: finding sentences, then EPUB

### Task 4: Which sentence is on which page

**Files:** Create `OriginalPageIndex.kt`. Modify `PdfSentenceLocator.kt`. Test `OriginalPageIndexTest.kt`, `PdfSentenceLocatorTest.kt`.

**Interfaces:** Produces

```kotlin
// PdfSentenceLocator.find gains a third parameter: after: Int = 0, the letter to look from; when nothing follows, it looks from the start
internal class OriginalPageIndex(private val sentences: List<ReaderSentence>) {
    fun set(page: Int, words: List<PdfPageChar>)
    fun pageOf(sentence: Int, near: Int): Int?          // null when unknown yet or not found
    fun firstSentenceOn(page: Int): Int?
    fun storedPageFor(page: Int): Int                   // the page number Vern's text uses for this real page
}
```

- [ ] **Step 1: Write the failing tests**
  - `find(chars, "Thank you.", after)` gives the second one when `after` is behind the first, and the first when `after` is behind both.
  - Three real pages against five stored pages: every sentence is found on the page that prints it; a sentence that runs over the page end belongs to the page where it starts; one that is on no page gives null; `near` decides between two equal sentences.
  - `firstSentenceOn` of a page with only a picture gives the last sentence before it.
  - 104 pages and 6,000 sentences: each `pageOf` in under 5 ms on the PC.
- [ ] **Step 2: Run** `T OriginalPageIndexTest PdfSentenceLocatorTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Only the folded letters of each page are kept, about 3 KB a page. The search goes from `near` outwards: this page, the next, the one before. When a sentence is not found, its neighbours up to three away are tried, and their page is used without a highlight.
- [ ] **Step 4: Run** the same tests. Expected: PASS.
- [ ] **Step 5: Commit** `Find sentences on real pages`.

### Task 5: EPUB chapters

**Files:** Create `OriginalChapterPage.kt`, `assets/original/chapter.js`. Modify `ActualDocumentView.kt`, `OriginalRendererSupport.READY`. Test `tools/original-view/test/chapter.test.mjs`, androidTest `OriginalChapterUiTest.kt`.

**Interfaces:** Consumes `OriginalRenderer.view`, `OriginalPageServer` (`/part/<path>`), `EpubBook`. Produces

```kotlin
@Composable internal fun OriginalChapterPage(renderer: OriginalRenderer, chapterPath: String, sentence: String?, tone: PaperToneMode, zoom: Float,
    onTap: () -> Unit, onReadFrom: (String) -> Unit, onSelection: (ReaderSelectionAction, String) -> Unit, onLink: (String) -> Unit, modifier: Modifier = Modifier)
```

  `chapter.js`: `show(path)`, `highlight(sentence)`, `tone({paper, ink, link, own})`, `zoom(percent)`, `selection()`.

- [ ] **Step 1: Write the failing tests** (`chapter.test.mjs`, with a small page in Chromium): a sentence split over `<b>` and a line break gets one box a line; the second "Thank you." is chosen after the first was read; a sentence not on the page gives no box; on Dark tone the text of a book with `color:#111` and a white box is light on dark, while its pictures are unchanged; `Natural white` keeps the book's own colours; a link to `chapter3.xhtml#n2` is reported as inside the book, `https://…` as outside.
- [ ] **Step 2: Run** the Node tests. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The chapter is served from the book with its own styles, pictures and fonts into `<iframe sandbox="allow-same-origin">`. Without `allow-scripts` the book's scripts cannot run; Vern's script, outside the frame, reads and marks it.
  - The highlight is made of boxes from `Range.getClientRects()`, laid over the frame, in the theme's sentence colour. It needs no new browser feature, so the minimum version stays the one of Task 1. The boxes are worked out again after a font, zoom or size change.
  - The chapter scrolls to the sentence when it leaves the middle two thirds of the screen, and not while the reader is touching it or for 3 seconds after.
  - Tones: `Natural white` leaves the book's colours. The other four set paper, ink and link colours from `readerPaperColors` on everything except pictures.
  - Zoom changes the size of the text, not of the picture of the page; long lines wrap again.
  - Double tap reads from that sentence. Long press uses Android's own selection with Vern's menu; the text goes through `handleOriginalSelection`.
  - The WebView shows the current chapter. While a chapter is loading and while a page is turning, the neighbour is a page in the paper's colour with the chapter's name.
  - Links inside the book go to their chapter. Links outside ask with the same question as the Read page.
- [ ] **Step 4: Run** the Node tests, `T PageSentenceSyncTest EpubDocumentParserTest`, `BUILD`, and `OriginalChapterUiTest` on the phone. Expected: PASS.
- [ ] **Step 5: Check on the phone** the owner's two EPUB books and one with a design of its own: every tone, page curl and Scrolling, highlight through one whole chapter, a note, a highlight and a lookup from the page, TalkBack reading a paragraph, airplane mode.
- [ ] **Step 6: Commit** `Show EPUB chapters as the book designed them`.

---

## Step 10: slides

### Task 6: A page as a picture, with its words

**Files:** Create `OriginalPicturePage.kt`. Modify `ActualDocumentView.kt`, `OriginalRendererSupport.READY`. Test `PagePictureSelectionTest.kt`, androidTest `OriginalPicturePageUiTest.kt`.

**Interfaces:** Consumes `RenderedOriginalPage`, `PdfSentenceLocator`, `PdfRenderWidth`, `OriginalPages`. Produces

```kotlin
internal data class WordSpan(val first: Int, val last: Int)
internal object PagePictureSelection {
    fun wordAt(words: List<PdfPageChar>, x: Float, y: Float): Int?          // nearest word within half a line, else null
    fun move(span: WordSpan, startHandle: Boolean, to: Int): WordSpan       // handles may cross
    fun text(words: List<PdfPageChar>, span: WordSpan): String              // spaces between words, a line break between lines
}
@Composable internal fun OriginalPicturePage(page: RenderedOriginalPage?, highlight: IntRange?, zoom: Float, colorFilter: ColorFilter?,
    onTap: () -> Unit, onReadFrom: (String) -> Unit, onSelection: (ReaderSelectionAction, String) -> Unit, onLink: (String) -> Unit, modifier: Modifier)
```

**What the owner will see:** the real slide, as sharp as a PDF page. A long press selects a word and shows two handles and the usual selection menu.

- [ ] **Step 1: Write the failing tests**: `wordAt` between two words gives the nearer one and in an empty corner null; `move` past the other handle swaps them; `text` of words on two lines has one line break; two columns are not mixed, because words keep the order the renderer gave.
- [ ] **Step 2: Run** `T PagePictureSelectionTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The picture is drawn as `OriginalPdfPage` draws a PDF page: fitted, with the tone filter, and drawn again up to 2,160 wide when zoomed. Until it is ready the previous picture stays, or a page in the paper's colour. Highlight bands come from `lineBoxes`, drawn over the picture in the PDF viewer's yellow. The words of the page are its description for TalkBack. Links ask first.
- [ ] **Step 4: Run** `T PagePictureSelectionTest PdfRenderWidthTest`, then `BUILD`, then the device test. Expected: PASS.
- [ ] **Step 5: Commit** `Draw original pages as pictures with their words`.

### Task 7: Layered slides

**Files:** Create `SlideFinalState.kt`. Modify `ActualDocumentView.kt`, `OriginalPageServer.kt`, strings. Test `SlideFinalStateTest.kt`, `SlideStepsTest.kt`.

**Interfaces:** Consumes `SlideBuildUps.runs` and `SlidePart` (extraction Task 6). Produces

```kotlin
internal object SlideFinalState {
    fun hiddenAtTheEnd(slideXml: String): Set<String>                       // shape ids
    fun without(slideXml: String, shapeIds: Set<String>): String
}
internal class SlideSteps(runs: List<IntRange>) {                           // pages of the view <-> slides of the file
    val pageCount: Int
    fun pageOfSlide(slide: Int): Int; fun slides(page: Int): IntRange
}
```

**What the owner will see** on a slide that was saved three times while it built up:

```
  ┌──────────────────────────────────────┐
  │            the finished slide        │
  └──────────────────────────────────────┘
              ‹  Step 3 of 3  ›                only on such slides; Slide 7 · 5–7 in the page label
```

- [ ] **Step 1: Write the failing tests**: a shape with an exit effect after its entrance is hidden; one that enters after it left is not; an exit effect on one paragraph hides nothing; a picture replaced by another leaves only the second; `without` removes that shape and its timing, and nothing else, and the result is still valid XML; a group is removed with all its parts. `SlideSteps` for runs 1, 2–4, 5: three pages, `pageOfSlide(3)` is the second, and its slides are 2 to 4.
- [ ] **Step 2: Run** `T SlideFinalStateTest SlideStepsTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** Effects are read from `p:timing` in the order they play (`presetClass="exit"`, `"entr"`). The renderer gets a changed copy of the file, written once to the cache folder, only when a slide has something to remove. Page numbers shown, "Go to page" and bookmarks use the slide's own number.
- [ ] **Step 4: Run** the same tests with `PptxOriginalViewTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** the owner's deck with replaced parts, and a deck saved as build-up slides.
- [ ] **Step 6: Commit** `Show layered slides once, as they end`.

### Task 8: Slides made of pictures, notes and hidden slides

**Files:** Modify `ActualDocumentView.kt`, `OriginalPicturePage.kt`, strings. Test androidTest `OriginalPicturePageUiTest.kt`, `SeenWordsTest.kt`.

**Interfaces:** Consumes `PictureText.seen(bitmap): List<SeenLine>` (extraction Task 7). Produces `internal fun seenWords(lines: List<SeenLine>, pageWidth: Float, pageHeight: Float): List<PdfPageChar>`

- [ ] **Step 1: Write the failing test** `SeenWordsTest`: "Heat moves up" in a box 300 wide gives three words that share its width by their letters.
- [ ] **Step 2: Run** `T SeenWordsTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** When the spoken sentence is not among a page's typed words and the page holds a picture, its drawn picture is read once with `seen`, and those words join the typed ones for highlight, tap and selection. Speaker notes open in a card under the slide, from the same "More" entry as today, with the text the renderer gives. A hidden slide carries the small label "Hidden slide". Then add `PRESENTATION` for PPTX to `READY`.
- [ ] **Step 4: Run** `T SeenWordsTest VernKitTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** nine of the owner's decks beside their PDF versions: look, highlight, tap, tones, curl, Scrolling, notes, landscape. Open the largest deck while the voice reads and watch the memory.
- [ ] **Step 6: Check a release-type app** (`:app:assembleRelease`, unused code removed): one deck and one EPUB open, highlight and select.
- [ ] **Step 7: Commit** `Show real slides in Original View`.

---

## Step 11: Word

### Task 9: Word pages

**Files:** Modify `OriginalRenderer.kt`, `ActualDocumentView.kt`, `OriginalSelectionActionHandler.kt`, strings. Test `OriginalPageFollowingTest.kt`, androidTest `OriginalPicturePageUiTest.kt`.

**Interfaces:** Consumes `OriginalPageIndex`. Produces

```kotlin
internal class OriginalFollowing(private val index: OriginalPageIndex) {
    fun onSentence(sentence: Int, shownPage: Int): Int?      // the page to turn to, or null to stay
    fun onTurnedByHand(page: Int)
}
```

**What the owner will see** while a long file is still being laid out: "Page 12 of 40…" in the page label, then "Page 12 of 104".

- [ ] **Step 1: Write the failing tests**: the voice moving to a sentence on the next page turns the page once; after turning by hand to page 30 while page 12 is read, nothing turns until the voice reaches a new page; opening at sentence 900 goes to its page, or waits when that page is not laid out yet; with playback stopped, turning to page 30 moves the reading place to the first sentence on page 30.
- [ ] **Step 2: Run** `T OriginalPageFollowingTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The file opens on page 1, or on the reading place as soon as that page exists; until then the first page shows with "Finding your place…". While pages are being counted the renderer may move page ends, so after the count is final the visible pages are drawn again and the words of all pages are read in the background, ten at a time, nearest first. Slides use their own numbers and need no search. Selection, notes and bookmarks use `storedPageFor`, so they land on the right sentence although Word's page numbers differ from Vern's. "Go to page" beyond the counted pages shows progress and can be cancelled. Then add `DOCX` to `READY`.
- [ ] **Step 4: Run** `T OriginalPageFollowingTest OriginalPageIndexTest PdfSelectionRangeTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone**: the 80-page thesis beside its PDF, the 104-page file with the voice reading for ten minutes, a one-page letter, and a file with text boxes. Record page counts, times and memory.
- [ ] **Step 6: Commit** `Show real Word pages in Original View`.

---

## Step 12: text files

### Task 10: TXT, CSV and HTML

**Files:** Create `PlainPageHtml.kt`. Modify `ActualDocumentView.kt`. Test `PlainPageHtmlTest.kt`.

**Interfaces:** Consumes `PlainTextLayout.table`, `OriginalChapterPage`. Produces `internal object PlainPageHtml { fun text(source: String): String; fun table(rows: List<List<String>>): String }`

- [ ] **Step 1: Write the failing tests**: `<b>` and `&` in a text file appear as typed; a poem keeps its lines and a wrapped file its paragraphs; a CSV gives a table whose first row stays in view while scrolling; an HTML file is served as it is, in the locked frame.
- [ ] **Step 2: Run** `T PlainPageHtmlTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** One page that scrolls, with the reader's font. A text over 2 MB or a table over 5,000 rows shows its first part and says so. Pictures of an HTML file that live on the internet stay empty. Then add `TEXT` to `READY`.
- [ ] **Step 4: Run** `T PlainPageHtmlTest PlainTextLayoutTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Commit** `Show text, CSV and HTML files as pages`.

---

## Step 13: old PowerPoint

### Task 11: PPT slides

**Files:** Modify `tools/original-view/build.mjs`, `page.js`, `ActualDocumentDataLoader.kt`, `OriginalRendererSupport.kt`. Test androidTest `OriginalRendererProofTest.kt`.

- [ ] **Step 1: Add** the old-format module (`legacyPpt`) to the bundle, and load it only for `oldSlides`.
- [ ] **Step 2: Test on the phone** with the nine public samples of 24 December 2026, kept outside the project, and any `.ppt` the owner can give. A slide that comes out blank while the extracted text has words for it counts as `FILE_FAILED`, and the simple view opens.
- [ ] **Step 3: Decide with the owner.** If fewer than eight of the nine draw correctly, `.ppt` stays on the simple view and the module is removed again (0.6 MB).
- [ ] **Step 4: Run** `T PptLegacyExtractorTest OriginalRendererSupportTest`, then `BUILD`. Expected: PASS. Commit `Show old PowerPoint slides`.

### Task 12: The whole view once more

- [ ] **Step 1: Go through the table** on the Galaxy A17 with one file of each kind: highlight, tap to read, select, note, highlight colour, look up, five tones, zoom, four page effects, Scrolling, landscape, bookmarks, contents, go to page, open in another app, and leaving and coming back while the voice reads.
- [ ] **Step 2: Check** a right-to-left Word file and EPUB, TalkBack, airplane mode, and the WebView switched off.
- [ ] **Step 3: Compare the size** of the release app before and after, and note the difference.
- [ ] **Step 4: Record** all of it in `progress.md`, with what was not checked. Commit `Record the Original View check`.

## Left out on purpose

- Slide animations, videos and sound. The finished slide is shown.
- Old Word files (`.doc`): Vern cannot read them today, so there is no text to follow.
- Editing in Original View.
