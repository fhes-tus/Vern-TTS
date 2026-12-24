# Original View and text extraction: design

*24 December 2026. Android app only. Status: sections 1 to 13 approved; 14.1 to 14.3 built; the rest of section 14 to be planned.*

## 1. What we want and why

A document opened in Vern should look like the real document, and the text Vern reads aloud should be the document's real text, complete and in the right order.

Today neither is true for anything except PDF:

- **Original View** redraws Word, PowerPoint and EPUB files with Vern's own simple cards. In a test on 9 of the owner's decks, 118 of 199 slides lost their design.
- **Text extraction** drops, reorders or damages text in most formats. Section 5 lists each fault.

The two belong together. Highlighting, tap-to-read and page following all work by finding the spoken sentence on the page, so they are only as good as the extracted text.

**It has succeeded when**

1. Slides, Word pages and EPUB chapters are recognisable as the same document side by side with PowerPoint, Word or a good EPUB reader.
2. The spoken sentence is highlighted on the real page. Tapping a sentence reads from it.
3. Paper tones and page following work in every format as they do for PDF.
4. The voice reads words and meaningful signs only, never bullets, icons or decoration.
5. No book is saved with the text "Empty document.", and one bad or oversized part no longer stops an import.

## 2. Scope

**In:** PPTX, PPT, DOCX, EPUB, TXT, Markdown, CSV and HTML in Original View; text extraction for those and for PDF; what the voices read aloud; the offline dictionary and keeping libraries current.

**Out**

- How PDF pages are drawn. That already works.
- Editing documents, playing slide animations or embedded videos.
- Opening `.doc` files. The chosen library drew the one we tried, so it could be added later.
- The desktop app.

**This would be a failure even if it works:** existing notes or reading positions move without the owner asking; a document's content leaves the phone; the app becomes slow on a 4 GB phone.

## 3. Constraints

- Everything runs on the phone, offline. No document is sent anywhere.
- Android 9 (API 28) and later. The test phone is a Galaxy A17 with under 4 GB of memory.
- Vern is Apache-2.0. New parts must allow that, and their licences go in `assets/licenses`.
- Stored books keep their format: one text with page markers, and notes tied to sentence numbers.
- "Eyes don't move the voice": turning pages while Vern is reading never moves playback.

## 4. Approaches considered

### Drawing the pages

| Approach | For | Against |
|---|---|---|
| **A. Bundled web renderer in a WebView (chosen by the owner)** | Drew all 199 test slides; reports where every piece of text is; reads old `.ppt` too | About 8 MB more download, plus an equations part |
| B. Convert to PDF first | One viewer for everything | No good free converter runs on Android. In a test deck the PDF's text lost table rows, whole paragraphs and speaker notes |
| C. Improve Vern's own cards | No new library | A very large job to match Word and PowerPoint |

The library is `@silurus/ooxml` 0.91.2 (MIT) with its companion for old Office files. EPUB needs no library, because a WebView already displays web pages.

### Getting the text

| Approach | For | Against |
|---|---|---|
| **A. Repair Vern's own extractors around one shared structure (recommended)** | Imports keep running in the background; full control of reading order | We maintain it |
| B. Take the text from the web renderer | One reader for text and picture | Needs a hidden WebView for every import, and gives placed fragments, not paragraphs |
| C. Add Apache POI | Mature | Large, awkward on Android, does nothing for EPUB or PDF |

## 5. Part one: text extraction

### 5.1 One shared structure

Each extractor produces the same list of blocks: heading (with level), paragraph, list item (with its number or bullet), table (rows and cells), note, image and page break. Inside a block, text carries superscript and subscript marks.

One writer turns that list into the stored text Vern uses today, so storage, search, notes and the voice do not change. Each fix below is then made in one place.

### 5.2 Changed names: the maths cleanup

**What goes wrong.** To make equations readable, `MathText` treats *every* single underscore as "make the next character a subscript". It never checks what stands before or after. The same shortcut splits powers. Output of the current code:

| In the file | Today | After the fix |
|---|---|---|
| `temp_ambient` | tempₐmbient | temp_ambient |
| `file_name` | fileₙame | file_name |
| `IMG_2023` | IMG₂023 | IMG_2023 |
| `x_12` | x₁2 | x₁₂ |
| `2^10` | 2¹0 | 2¹⁰ |
| `10^-3` | 10⁻3 | 10⁻³ |
| `H_2O`, `x_1`, `v_{0}` | H₂O, x₁, v₀ | the same |

**The fix has two parts.**

*Part 1: guess only when it really looks like maths.* An underscore becomes a subscript only in these cases:

1. The text is marked as maths: inside `$…$`, or written with braces as in `v_{0}`.
2. The base is a single letter and what follows is one letter or a one- or two-digit number, with nothing word-like after it: `x_1`, `T_a`. Letters that have no subscript form stay as typed (`x_i`).
3. The whole word is a chemical formula made of real element symbols: `H_2O`, `CO_2`, `H_2SO_4`. `SpokenText` already has the list of elements to check against.

Everything else keeps its underscore: names, file names, web and email addresses, code. A caret takes the whole number after it, including a minus sign.

*Part 2: use what the file already says.* Word, PowerPoint and EPUB files mark real superscripts and subscripts. Vern ignores the marks, which changes numbers: "1.5 × 10⁸ CFU/mL" in one of the owner's Word files imports as "1.5× 108 CFU/mL" and is read as one hundred and eight. Numeric superscripts and subscripts will be written as ⁸ or ₂. `SpokenText` already reads 10⁸ as "10 to the power of 8"; it has no rule for the minus sign in 10⁻³, so that is added. Letter superscripts, as in "26TH", stay ordinary letters.

**Checked.** A trial of the underscore rule kept 21 out of 21 ordinary names and gave the right result on 13 out of 13 maths examples. The current rule changes 29 words in the test files; the new rule changes none of them. The caret rule is designed but not tried. Of 793 raised or lowered pieces in the Word files, 64 are numbers, in 3 files.

The rule lives in `MathText`, so flashcards and notes get the same fix. Books already imported keep the damaged words until their text is refreshed (section 5.10).

### 5.3 All zip formats (Word, PowerPoint, EPUB)

- Open the file by its index and read only the parts needed, as Original View already does (`OriginalArchiveEntries`). Videos and unused pictures are never read.
- Keep the size limits, but apply them only to parts being read. An oversized or damaged picture is skipped; damaged main text stops the import with a clear message.
- If no text is found, say so and offer Original View. Never store "Empty document."
- The import note lists what was skipped, in plain words.

This fixes the defence deck (stopped by an 18 MB video) and two Word files that fail today.

### 5.4 Word

| Fault today | Fix |
|---|---|
| Text boxes ignored: one whole letter imports as "Empty document." | Read them at the point where they are anchored |
| Contents pages, cover pages and form fields dropped | Read inside content controls |
| Paragraphs in one cell joined ("2026DATEPROGRAMME") | Keep a break between them |
| Nested tables repeated | Read each cell once |
| Some heading levels wrong (13 of 75 files) | Use the style's name and outline level, not its internal id |
| List numbers lost | Work them out from the file's numbering rules |
| Footnotes and endnotes missing | Add them as notes (section 5.9) |
| Two copies of one drawing in the file | Read the preferred copy only |
| Deleted or moved-away text | Leave out |
| Equations flattened | Write simple ones inline; mark the rest "[equation]" |

**Page numbers.** Vern invents these today. Word sometimes saves its own page breaks, but in the test files they agreed with Word's page count in only 8 of 32 multi-page files. Use them when they agree; otherwise split as now. Original View shows the real pages and follows the voice by text, not by these numbers.

### 5.5 PowerPoint (PPTX)

- Slides made of pictures get their own treatment: section 5.11.
- Leave out slide numbers, dates and footers. Today they are read as bullets on 31 of 41 slides in one deck.
- Order: title first, then top to bottom and left to right by position, keeping grouped shapes together.
- Add SmartArt text, and chart titles with their values as a table.
- Keep paragraphs in table cells apart.
- Hidden slides are not read aloud. Original View still shows them, labelled "Hidden slide".

### 5.6 Old PowerPoint (PPT)

Replace the current reader. It scans raw bytes, so it reads out "Click to edit Master title style" and "___PPT10", and it numbered the slides wrongly in 8 of the 9 samples we tried.

The new one opens the file's internal streams, follows the presentation's own slide list for order, and takes text and notes only from slides. Password-protected files get a clear message.

### 5.7 EPUB

- Parse chapters with a real HTML parser instead of text patterns.
- Inline tags add no spaces, which fixes "j u s t" and "O nce upon a time".
- Decode every symbol code (`&#8217;`, `&mdash;`), once.
- Leave out the page title, the navigation page and items the book marks as not part of the reading order.
- Take note numbers out of sentences. Keep line breaks in poems and code.

### 5.8 PDF, TXT and CSV

**PDF.** Books are already good: 21 of 16,546 words missing in *Atomic Habits*. Academic files are not.

| Fault today | Fix |
|---|---|
| Whole paragraphs become headings | Decide by letter size and weight as well as words, and never for a long line or one that runs on |
| Paragraph breaks lost | Use the gap between lines and the first-line indent |
| Sentences cut at page ends | A sentence belongs to the page where it starts; the highlight continues on the next page |
| Header and footer removal differs between batches | Look at lines from across the whole file first, then import |
| "well-known" becomes "wellknown" at a line end | Keep the hyphen when the document uses the hyphenated form elsewhere |
| Raised numbers flattened | Detect small raised digits and keep them as powers |
| Scanned pages all prepared at once | Prepare a page only when its turn comes, to protect memory |

**TXT.** Join lines only when the file is clearly wrapped at a fixed width. Otherwise keep the lines, for poems, lists and code.
**CSV.** Import as a table.

### 5.9 Notes

Footnotes and endnotes go at the end of their page or chapter under "Notes", so they never interrupt a sentence.

### 5.10 Books already in the library

Nothing changes by itself. But importing the same file again only opens the existing book, so older books would never get the better text.

**Agreed by the owner:** a "Refresh text" action on a book. It extracts the text again from the stored original, moves notes, highlights and reading position by matching their sentences, and shows how many could not be placed before anything is saved. Unplaced notes are kept at the nearest position, never deleted. Text the owner edited by hand is flagged first.

### 5.11 Slides that are only pictures

Some decks are saved with every slide as a picture of its text. Vern already runs text recognition (Google ML Kit, on the phone) on slide pictures, but it scans each picture *file* by itself. That causes these faults, all seen in the code:

| Fault today | Effect |
|---|---|
| Any picture under 200 pixels on one side is skipped | A slide cut into strips loses whole lines |
| Text is added in file order, after the slide's typed text | Wrong reading order when a slide has several pictures |
| Blocks sorted by top edge, then left | Two-column slides get mixed |
| Cropping is ignored | Hidden parts of a picture are read |
| Stops after 80 pictures | Long picture decks are cut short, with no message |
| No title is found | The slide has no heading |
| Backgrounds stored in the slide's layout are never scanned | Their text is lost |

**The fix: scan the slide, not the files.**

1. Vern places the slide's pictures on one blank page, at their real position, size and crop. The positions are already read by `PptxSlideLayoutParser`. This happens during import and needs no WebView.
2. That page is scanned once. Every line comes back with its position.
3. Recognised lines and typed text are merged by position. A line that repeats typed text is dropped.
4. Order and columns use the same column finder as PDF. The largest line near the top becomes the title. Lines starting with a bullet or number become list items.
5. Text in the same place on most slides, such as a logo or a university name, is dropped after its first appearance.
6. A few stray words inside a photograph are dropped when the recogniser is unsure of them.

There is no 80-picture limit. Work goes slide by slide in the background, shows its progress, and carries on from where it stopped. The import note says how many slides were read from pictures. If a slide gives nothing, the note names it.

**Highlighting.** A picture has no text to highlight, so Original View scans the slide being shown and uses those line positions for highlight and tap.

Word files and EPUB pages that contain only pictures use the same step.

**Limits.** Recognition covers Latin letters only. Handwriting, very small text and equations will have mistakes. None of the owner's six sample decks is picture-only (one has 5 such slides out of 26), so this still needs a real example.

## 6. Part two: reading aloud without the decoration

### 6.1 What happens today

Vern already keeps a list of symbols to silence: common bullets, arrows, lines, stars. Anything not on the list goes to the voice. We ran 47 decorated lines through the app's own speech code to see what the voice receives:

| In the file | Sent to the voice |
|---|---|
| Word and PowerPoint symbol bullets (Wingdings) | the unknown symbol |
| ☑ ☐ ⚠ ☎ ⭐ ⬛ and emoji | the symbols |
| `~~~~ Chapter One ~~~~`, `<<< Introduction >>>`, `/// Overview` | all of the marks |
| `====================` | sent to the phone's voice; silent with Vern's voices |
| `Name: ______ Date: __/__/__` | all of the lines |
| "o First sub point", "§ Next", "¶ Paragraph" | "o", §, ¶ |
| `A => B` | "A equals greater than B" |
| † ‡ ™ ® © and a trailing * | the marks |
| 𝐁𝐨𝐥𝐝 (bold letters made of special symbols) | letters some voices cannot say |
| 10⁻³ | not turned into words |

What each voice then says for these was not listened to. The owner's own files contain many of them: at least 72 symbol bullets, 60 "‼" marks, 18 broken characters, and emoji.

### 6.2 The change: list what to say, not what to silence

New decorations will always appear, so a list of things to silence is never finished. Vern will send the voice only:

- letters, accents and digits of any language;
- punctuation that shapes a sentence;
- symbols with a meaning in their place: money, %, °, &, @, and maths signs between numbers or variables.

Everything else is silent, with a short pause where it separated two things. On top of that:

| Case | Rule |
|---|---|
| Three or more of the same mark | Silent |
| Bullets, including a lone "o" or "§" at the start of a list line | Silent, with a pause between items |
| Blank inside a sentence ("The capital is ____.") | Say "blank" once |
| Blank lines on a form ("Name: ______") | Silent |
| Emoji and icons | Silent |
| =>, ->, → between words | A short pause; "goes to" only in maths, as now |
| Styled letters such as 𝐁𝐨𝐥𝐝 | Read as normal letters |
| Footnote marks († ‡ *) | Silent |
| 10⁻³ | "10 to the power of minus 3" |
| A line with no letters or digits | Skipped, for every voice |

The page still shows everything. `SpokenText` already keeps the link between spoken and written text, so highlighting is not affected. The owner's own pronunciation rules still run first and win.

### 6.3 Where each part belongs

- **At import:** symbol bullets become a normal "•", so the text page does not show empty boxes. Slide numbers, footers and dividers are left out (sections 5.5 and 5.8). Shape names and automatic picture descriptions are never added.
- **When reading:** the rules in 6.2. These work at once for every book already in the library, without Refresh text.

## 7. Part three: the new Original View

### 7.1 How it is put together

```
Original View screen (bars, tones, dialogs: unchanged)
 └─ Document page (one WebView, one local web page)
     ├─ Slides and Word: the bundled renderer draws each page as a picture
     ├─ EPUB: the book's own page and styles, in a locked frame
     └─ TXT, CSV, HTML: simple readable page
```

- PDF and image files keep today's viewer.
- The screen's existing actions stay the same: read from this sentence, selection menu, page changed, bookmarks, notes. Only what draws the page changes.
- Today's simple Word, slide and EPUB view stays in the app as the fallback (section 7.6).

### 7.2 What the owner sees

| Feature | Behaviour |
|---|---|
| **Highlight** | The whole spoken sentence, on the real page, moving with the voice. If a sentence can't be found on the page, nothing is highlighted rather than the wrong thing |
| **Tap and select** | As on PDF pages today: read from here, note, highlight, look up |
| **Page following** | The page turns with the voice. Turning pages by hand never moves the voice |
| **Paper tones** | All five current tones, treated as on PDF pages, so pictures and slide colours stay recognisable |
| **Zoom, page turn, go to page** | As now |
| **Fonts** | Close matches for Calibri, Cambria, Times New Roman and Arial are bundled, plus the common icon font, so lines break where they should |
| **Speaker notes** | Still available on slides |
| **Loading** | The previous page or a plain "loading" page is shown until the new one is complete. A half-drawn page is never shown |

Finding the sentence reuses `PdfSentenceLocator`, which already matches on letters and digits only, so line breaks, hyphens and spacing do not matter. The renderer supplies the position of each piece of text in the same way a PDF page does. When the same sentence appears twice, the one following the last position is used.

### 7.3 Layered slides

| Case | Rule |
|---|---|
| Parts appear on click | Show the finished slide once. Our test slide already did |
| One part replaces another | Show only what is visible after the last click. The renderer drew both on top of each other, so Vern removes the parts that end hidden. Their text is still read, before the final text |
| A slide exported several times, building up | Show the last one as a single page, with a small "3 steps" control for the earlier ones. Read it once |

Slides are merged only when they are next to each other, every earlier part is still in the same place with the same text, and the next slide only adds. Matching titles are never enough: that test would have wrongly merged two of the owner's slides. Slide numbers and footers are ignored in the comparison. Slides keep their original numbers.

### 7.4 Speed and memory

Measured on the Galaxy A17, in Chrome:

| | Result |
|---|---|
| Deck ready | 0.5 to 1.7 s |
| One slide | about 0.1 s |
| Word, first page | 2 to 6 s |
| Word, all of a 104-page file | 33 s |
| EPUB chapter | 0.1 to 0.6 s |

A long Word file therefore opens on page 1 and keeps counting pages behind it. Going to a page not yet counted shows progress. Only the current page and its neighbours are kept in memory, and everything is released on closing.

### 7.5 Safety

- No network access from the page, and no access to other files on the phone.
- Scripts inside a book never run. Only Vern's bundled code does.
- Links ask before opening the browser.
- If the new page cannot be shown, the simple view takes over (section 7.6).

### 7.6 Fallback: the simple view

**Asked for by the owner.** The new view depends on Android System WebView, which some phones lack or rarely update. Today's simple view stays, and is used when:

1. WebView is missing or switched off;
2. its version is older than the new view needs;
3. the page does not start, or crashes twice on the same book;
4. the renderer cannot open that particular file.

A small line says why, for example "Simple view: update Android System WebView to see the real pages", with a button to its Play Store page. The check runs each time a book is opened, so the real pages come back by themselves after an update.

The simple view gets the improved text from part one, because it uses the same extractors. It keeps the features it has today and gets no new ones. If it also fails, "Open in another app" and the text reader remain.

**Which version is needed.** The library does not state one. From the browser features it uses, slides and Word appear to need about version 98 (2022), and the planned EPUB highlighting about version 105 (2022). The real minimum will be found by testing old versions in the first step of the new view, before any format is built.

## 8. Part four: dictionary and libraries

These are separate from the reading work and can be released on their own.

### 8.1 Dictionary

Vern's offline dictionary is Open English WordNet 2025. A **2026 edition** came out on 11 December 2026.

| | 2025 (now) | 2026 |
|---|---|---|
| Headwords | 127,311 | 127,365 |
| Meanings | 107,519 | 107,535 |
| Meanings with an example | 34,096 | 34,524 |

So the newer edition alone changes little. The real gaps are elsewhere. Of 4,917 different words used three or more times in the owner's books and papers, 135 are missing in *both* editions. Most are everyday grammar words that WordNet leaves out on purpose: "whom", "whether", "upon", "among", "toward", "whose".

**Plan**

1. Move to the 2026 edition, using its JSON download (9.4 MB, about the same size). It also carries pronunciations for 27,938 headwords. Vern shows none offline today.
2. Add a small built-in list for the grammar words, with short meanings written for Vern, so they work offline.
3. Keep the online lookup (Wiktionary) for everything else.
4. Keep the installed dictionary working until the new one is fully in place. The current code looks for one exact edition, so a plain version change would make today's installed copy disappear.

**Considered and not chosen.** An offline Wiktionary would know far more words, slang and science included. The prepared English data is a 3.4 GB download, so Vern would have to build, host and update its own smaller pack. That is worth its own discussion later.

### 8.2 Libraries

**Nothing in the project watches for updates today.** Versions are typed into the build files by hand. An installed app also cannot swap its own libraries: a new version reaches people only through a new Vern release. The exceptions are Android System WebView and the text recognition model, which Google updates on the phone.

Checked on 24 December 2026: 22 of the 30 parts checked have a newer version.

| Group | Parts (ours → newest stable) |
|---|---|
| Small, low risk | re2j 1.8 → 1.9, Commons Compress 1.26.1 → 1.28.0, Commons Lang 3.18.0 → 3.22.0, Bouncy Castle 1.84 → 1.87, window 1.5.0 → 1.5.1, activity 1.13.0 → 1.13.1, backdrop 2.0.1 → 2.0.2, ML Kit common 18.11.0 → 18.11.1, text recognition 19.0.0 → 19.0.2, palette 1.0.0 → 1.1.0 |
| Need a proper check on the phone | OkHttp 5.1.0 → 5.5.1, media3 1.10.1 → 1.11.2, WorkManager 2.11.2 → 2.12.0, lifecycle 2.10.0 → 2.11.1, core 1.18.0 → 1.20.0, appcompat 1.7.1 → 1.8.0, Glance 1.1.1 → 1.2.0, PDF viewer alpha18 → beta01 (no stable version yet) |
| Large, one at a time | Compose 2026.05.00 → 2026.12.00, Kotlin 2.4.0 → 2.5.0, Android build plugin 9.2.1 → 9.5.3, Gradle 9.4.1 → 9.9.4 |
| Already newest | Sherpa-ONNX 1.13.8 (Vern's voices), PDFBox-Android 2.0.27.0, translate, language ID, shapes, Play delivery, Play app update, the ML Kit feature bridge |

PDFBox-Android is "newest" only because its last release was in January 2023. It reads every PDF in Vern, so it is the part to watch most closely.

**Plan**

1. Turn on GitHub's Dependabot for the build files, once a month and grouped as above. It opens a proposal; it never changes the app by itself. The page renderer is covered too if it is listed as an npm package.
2. Keep one short list of the parts Dependabot cannot see: Sherpa-ONNX, the dictionary, the bundled fonts. Check it before each release.
3. Every accepted update is built and tried on the phone first. Parts held back on purpose keep the reason beside them, as the build file already does.

## 9. Checking the work

- **Extraction:** small made-up files, one for each fault in section 5, with their expected text, kept with the project's tests. The owner's own files are private and are never added to the project.
- **Real files:** after each step, run the owner's sample files on the PC and compare with the results from this audit. Nothing that was right may get worse.
- **Original View:** on the Galaxy A17, side by side with the PDF or Word version, and a full pass of highlight, tap, tones and page following for each format.
- **Memory:** open the largest deck and the 104-page Word file inside the app while reading aloud.

## 10. Order of work

Four projects, each with its own plan. Every step can be released by itself.

**Reading aloud** (first, because it helps every book already in the library)

1. The new speaking rules (section 6).

**Extraction**

2. Failed and empty imports; the maths cleanup and lost powers.
3. The shared structure, with Word on it.
4. PPTX, then picture-only slides, then EPUB.
5. PDF, TXT and CSV.
6. The new PPT reader.
7. Refresh text.

**Original View**

8. Prove the page inside Vern, find the oldest WebView that works, and connect the fallback.
9. EPUB: highlight, tap, tones and page following done properly once.
10. PPTX, with layered slides.
11. Word.
12. TXT, CSV and HTML.
13. PPT.

**Dictionary and libraries** (any time, never in the same release as a large step above)

14. Dependabot and the low-risk updates.
15. The 2026 dictionary, pronunciations and grammar words.
16. The larger updates, one at a time.

## 11. Risks

| Risk | What we do |
|---|---|
| The renderer has only been tested in Chrome, not inside Vern | Step 8 proves it inside the app before anything is built on it |
| The library is young and mostly one person's work | Pin the version and keep a copy in the project |
| Old `.ppt` support is experimental: 9 public samples drew, one came out blank | It comes last, and the simple view takes over if it fails |
| Better text shifts sentence numbers | Only Refresh text changes an existing book |
| Someone's phone cannot run the new view | The simple view stays as the fallback |
| Two views to look after | The simple view is frozen: only faults are fixed |
| Some documents will still differ slightly from Word | Accepted. "Open in another app" stays |

**Not tested yet:** the renderer's memory use inside Vern; `.ppt` files of the owner's own; right-to-left documents; TalkBack on the new page; how often PDFs lose raised numbers; picture-only decks; how each voice says the symbols in section 6.1; any library update.

## 12. Calls made here that the owner should check

1. Notes go to the end of the page or chapter and are read there.
2. Hidden slides are shown but not read.
3. Text that an animation removes is read but not shown.
4. Emoji and icons are never read, even when one stands in for a word.
5. A blank inside a sentence is read as "blank"; blanks on a form are silent.
6. The grammar-word meanings are written for Vern, not copied.

**Decided by the owner on 24 December 2026:** Refresh text is included (5.10), and the simple view stays as a fallback (7.6).

## 13. Left to the builder

File and class names, the exact message format between the app and the page, cache sizes, the HTML parser, how sure the text recogniser must be before a word is kept, and how hidden parts are removed before drawing.

## 14. Added later on 24 December 2026

Sections 1 to 13 are approved. Sections 14.1 to 14.3 are built (see `progress.md`); the rest waits for its plan. This section covers the Read page, text inside pictures, years and times, and the dictionary's sound.

### 14.1 Years, dates and times

**Why it goes wrong.** Vern turns a year into words only when no full stop follows it. The rule that protects decimals (1990.5) also stops "1990." at the end of a sentence. These were run through the app's own speech code:

| Written | Sent to a Vern voice today |
|---|---|
| He was born in 1990 | nineteen ninety |
| He was born in 1990**.** | the bare digits |
| the 1990s, 2010s, 1066, 1492, 44 B.C. | the bare digits |
| 1990–95, 1990/91 | "nineteen ninety to" + digits; "nineteen ninety/" + digits |
| $1990, 1990 kg, 1984 people, page 1850 | read as years, which is wrong |
| 5:30 pm, 17:05 | the bare digits |

**The rule.** A number of four digits from 1000 to 2099, without a comma or decimals, is decided by the words beside it:

| Sign | Read as | Example |
|---|---|---|
| Money, a unit, or a counted noun follows ("people", "copies"); or "page", "room", "number", "No." comes before | Number | 1984 people: "one thousand nine hundred and eighty-four people" |
| "in", "since", "by", "until", "from", "circa", a month, a season, or BC/AD/BCE/CE beside it; brackets; a range of two years | Year | in 1066: "ten sixty-six" |
| A closing s | Decade | 1990s: "nineteen nineties"; '90s: "nineties" |
| A short second year | Year | 1990–95: "nineteen ninety to ninety-five"; 1990/91: "nineteen ninety, ninety-one" |
| No sign, 1500 to 2099 | Year, as today | |
| No sign, 1000 to 1499 | Number | |

**Why it sounded like nonsense.** Kitten swallows the start of any large number given as digits. A speech recogniser heard "1066" as "the sixty-six" and "3456" as "three fourteen fifty-six". Written as words, "ten sixty-six" was heard correctly. So every number, not only years, now goes to Vern's voices in words. "Thousand" is still weak in Kitten.

Years with one to three digits and BC, AD, BCE or CE are read as numbers, then the letters. A time needs an hour of 0 to 23, minutes of 00 to 59, and am/pm or a word such as "at", "by" or "until" beside it: 5:30 pm is "five thirty p m", 17:05 is "seventeen oh five", 7:00 a.m. is "seven a m". Bible references (John 3:16) and ratios (3:1) stay as they are. The phone's own voices get the digits, as today. English text only.

### 14.2 The pop after a word

**Why.** A dictionary word is sent without a full stop. Kitten voices then add a short burst of noise after the word. Five words were made with all eight Kitten voices, on the PC, from the same voice file the app downloads:

| | Loudness of the noise at the end (speech is about 100 to 250) |
|---|---|
| "house", "cat", "moon", "market" | up to 90, in every voice for at least one word |
| The same words with a full stop | 0 to 2 |

Piper (Lite) voices do not add noise, but they cut the word short: "house" lasts 0.17 seconds without a full stop and 0.34 with one.

**The fix.** Both voice engines add a full stop when the text has no closing mark, so every place is cured: reading, previews and saved audio. The noise also came after headings, list lines, parts of long sentences, and sentences that end with a mark inside a bracket, "(He left.)", where it was loudest (up to 168). There the mark is moved outside the bracket.

**Lite's pauses.** Kitten leaves about 480 ms of quiet around a sentence and Vern adds 340. Lite leaves about 110 and nothing was added. Lite now gets 600 after a sentence, also at the end of a page, and 150 after a clause.

### 14.3 Listening in the dictionary

The speaker beside the word still says only the word. A second button reads the whole entry.

```
 ┌──────────────────────────────────────┐
 │  ephemeral                   🔊   🔖 │   🔊  the word only
 │  /ɪˈfɛm(ə)rəl/ · adjective           │
 └──────────────────────────────────────┘
  [▶ Listen to all]  [Copy]  [Translate]      turns into [■ Stop]

  ADJECTIVE
  1   Lasting a very short time.               tap a meaning to hear it
      │ “the ephemeral joys of childhood”
```

It says: the word, its kind, "One.", the meaning, "For example:", the example, then "Similar words:" and the synonyms, then the next meaning. The meaning being read is highlighted. A book that is playing pauses first. Leaving the page stops the voice. It uses the voice chosen for reading.

### 14.4 Text inside pictures

A quarter of the 133 different pictures in the owner's sample files were looked at. They fall into five kinds, and one rule cannot serve them all:

| Kind | Example in the files | What happens to its text |
|---|---|---|
| The picture is the page | A slide or page with no typed text | It becomes the page's text and is read (section 5.11) |
| A picture of writing | A chat or notes screenshot | Kept under the picture, folded, and read |
| Diagram or chart | A labelled robot hand, a graph with axes | The same, but labels are listed with a pause after each, never joined into false sentences |
| Equation | An integral saved as a picture | Not turned into text: recognition gets equations wrong. The picture is shown large |
| Photograph, logo, background | A group photo; the display of a machine | Nothing is kept |

```
   …the sentence before the picture.

   ┌──────────────────────────────┐
   │          [ picture ]         │
   └──────────────────────────────┘
   Figure 2. Cooling curve                      the document's own caption, read as normal
   ▸ Text in this picture (14 lines)            folded; open to read, copy, translate or listen

   The next sentence follows without a break.
```

- **The reading flow is not touched.** Picture text is stored beside the book, by picture, and not in the book's text. Sentence numbers, notes, reading time and page length stay the same.
- While reading aloud, Vern says "Text in picture" and reads it after the paragraph that holds the picture. There is no switch for now: the owner will listen first, then decide (24 December 2026).
- Search finds it and says "in a picture".
- Text that repeats typed text on the same page is dropped.
- Order and columns come from the same code as section 5.11. Each picture is scanned once, in the background, when its page is first opened. Books already in the library therefore get it without Refresh text.
- A choice under the picture, "Add to page", puts the text into the book for good, for a screenshot that really is part of the reading. It uses the text editor's own save, so notes keep their places.

Recognition covers Latin letters only and will make mistakes in small text and handwriting.

### 14.5 The Read page

**Selecting past the screen**

- When a handle comes within one and a half lines of the top or bottom, the page scrolls until the handle moves back.
- The selection stays while the page scrolls or the page number changes.
- "Select to here": select a sentence, scroll anywhere, tap the last sentence. This crosses pictures, tables and pages.

**Tables**

- One width for each column, from its widest cells, within limits.
- The reader's font and size are used. Highlights, note marks and search matches show in cells.
- A long press on a cell offers copy, translate, highlight and note.
- The row being read is kept in view, up and down and sideways.
- A header is a header only when the file marks one, or the first row clearly is one. A table of one row always shows.
- Rows load as they come into view.

**Pictures**

- Word and PowerPoint save each picture's place when imported, in the document's order. Slides are found by their own number, so hidden slides do not shift them.
- The frame follows the picture's shape, never larger than the picture itself or two thirds of the screen.
- The full picture is loaded for zooming; double tap zooms and resets.
- A transparent picture gets a light backing on dark paper.
- PDF: no limit of three a page; large photos are made smaller, not skipped. A drawn chart is shown as a picture of its part of the page.
- SVG pictures are shown. EMF and WMF pictures say "This picture cannot be shown here. Open Original View."
- A page without pictures is never held back while loading.
- Screen readers hear the document's own description, or the caption.

**Text**

- A line is a heading because the file says so. For PDF and TXT the guess needs a number or a short line without a closing full stop, so "Part of me wanted to stay." is a sentence.
- Lists show every marker (a), 2.1, iv.) and indent by level.
- Web links open after a question. A footnote number opens its note.
- Code uses a font of equal widths.

### 14.6 Order

| Step | With |
|---|---|
| Years and times; the pop; listening in the dictionary | The reading-aloud plan |
| Selecting past the screen | By itself |
| Tables | Before CSV (extraction plan, task 11) |
| Picture places, headings, lists | Extraction plan, tasks 3 to 6 |
| Picture frames, zoom, dark paper | After picture places |
| Text inside pictures | After picture slides (extraction plan, task 7) |

### 14.7 For the owner to decide

1. Decided: text in pictures is read, with no switch for now.
2. An unmarked number from 1500 to 2099 is still read as a year.
3. Decided: "Listen" reads synonyms too.

### 14.8 Changed while writing the plans

Waiting for the owner's approval in [plan-decisions.md](plan-decisions.md), which lists every open decision and sketch. Where these differ from the sections above, these count.

- **Tables (14.5):** the stored text does not record a header, so the first row is the header unless it looks like data.
- **SVG (14.5):** shows the same message as EMF and WMF. Drawing it on the Read page needs another library.
- **Footnote numbers (5.4, 14.5):** stay in the text as small raised digits, so a tap can open the note. They are not read aloud.
- **Search in pictures (14.4):** covers pages that were opened or listened to. Saved audio leaves picture text out.
- **Build-up slides (7.3):** are stored and read once, under the last slide's number.
- **Original View (7.1, 7.2):** slides and Word pages reach the app as pictures with the place of every word, so paging, tones and zoom are the PDF view's own. EPUB pages are shown live; there the tones change paper and text colours, and zoom changes the text size.
- **WebView version (7.6):** the highlight is drawn as boxes, so EPUB needs no newer version than slides do.
