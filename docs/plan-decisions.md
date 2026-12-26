  # What to approve before we build

24 December 2026. This page is all you need to read. The step-by-step plans behind it are for the building.

Say "yes to all", or name the numbers you want changed.

## The order

| Part | What you get | Plan |
|---|---|---|
| 0 | The finished fixes are saved: dates, the pop, Lite's pauses, Listen in the dictionary, notes kept when sentences join | done, not saved in Git yet |
| 1 | Reading aloud without symbols and decoration | [reading aloud](superpowers/plans/2026-12-24-reading-aloud-plan.md), 4 tasks |
| 2 | Read page: selecting past the screen, tables, lists, links | [Read page](superpowers/plans/2026-12-24-read-page-plan.md), tasks 1 to 3 |
| 3 | Better text from every file type, slides made of pictures, Refresh text | [text extraction](superpowers/plans/2026-12-24-text-extraction-plan.md), 15 tasks |
| 4 | Read page: pictures, charts, and the words inside pictures | Read page, tasks 4 to 7 |
| 5 | The new Original View | [Original View](superpowers/plans/2026-12-24-original-view-plan.md), 12 tasks |
| 6 | 2026 dictionary and library updates, between the other parts | [dictionary and libraries](superpowers/plans/2026-12-24-dictionary-and-libraries-plan.md), 7 tasks |

You get a test app after each part. I stop for you at one more place: the first task of part 5 measures the new view inside Vern. If it is too slow or uses too much memory, I show you the numbers and the other way to build it.

## Decisions

**Reading aloud**

1. Emoji and icons are never read, even when one stands in for a word.
2. A blank inside a sentence is read as "blank". Blanks on a form are silent.
3. A number from 1500 to 2099 with no hint beside it is read as a year.

**Text from files**

4. Footnotes go to the end of the page or chapter and are read there. The small number stays in the text, so you can tap it, but it is not read.
5. Hidden slides are shown but not read.
6. Text that an animation removes is read but not shown.
7. A slide saved several times while it builds up is read once.
8. A spreadsheet file (CSV) is split into pages of 40 rows, each with the heading row.
9. Books already in your library change only when you use Refresh text. Until then, page numbers in the old simple view can be slightly off for older Word and EPUB books.

**Read page**

10. The first row of a table is its heading, unless it looks like data. *Changed from the design: old text does not record which row is the heading.*
11. SVG, EMF and WMF drawings show a message with a button to Original View. *Changed from the design for SVG: showing them here needs another library.*
12. "Select to here" over more than 500 sentences offers only Copy.
13. Search finds words inside pictures only on pages you have opened or listened to. *Changed from the design: scanning every picture in a book at import would be slow and heavy on battery.*
14. Saved audio does not include the words inside pictures.

**Original View**

15. The app grows by about 6 MB: 3.1 fonts, 2.5 slides and Word, 0.6 old PowerPoint.
16. In EPUB books, zoom makes the text bigger and lines wrap again. Slides and Word pages zoom like a PDF.
17. In EPUB books, the paper tones change the paper and text colours but not the pictures. "Natural white" keeps the book's own colours.
18. Old `.ppt` comes last. If fewer than eight of nine test files look right, it stays on the simple view.
19. Animations, videos and sound on slides are not played.

**Dictionary and libraries**

20. The meanings of 88 grammar words are written for Vern. You read them before release.
21. The new dictionary is offered with an Update button and never downloads by itself.
22. GitHub checks for library updates once a month and only suggests them.

## What you will see

**A. Refresh text**, in a book's details (part 3)

```
  Refresh text                              ┌──────────────────────────────────┐
  Reads this book again from its     tap →  │ Use the new text?                │
  original file, with Vern's                │ 39 of 41 notes and highlights    │
  latest improvements.                      │ were matched. The other 2 stay   │
                                            │ at the nearest place.            │
                                            │ (If you edited the text by hand: │
                                            │  those edits will be replaced.)  │
                                            │  Keep the old text   [ Use it ]  │
                                            └──────────────────────────────────┘
```

**B. Select to here** (part 2). Dragging a handle to the edge also scrolls by itself now.

```
  [ Copy ] [ Highlight ] [ Select to here ] ⋮   →   Go to the last sentence and tap it   Cancel

  ┌───────────────────────────────────────────────────────────┐
  │ 14 sentences, pages 3–4                              ✕    │
  │ [ Copy ] [ Highlight ] [ Note ] [ Listen ] [ More ]       │
  └───────────────────────────────────────────────────────────┘
```

**C. Tables** (part 2): straight columns, your own font, and a menu on a long press.

```
  Crop          Yield 2024    Yield 2025          ┌───────────────┐
  ─────────────────────────────────────────       │ Copy cell     │
  Maize         1.9 t/ha      2.4 t/ha            │ Copy table    │
  Rice          2.8 t/ha      3.1 t/ha   ▣ note   │ Translate     │
  ░Cassava░░░░░░14.0 t/ha░░░░░15.2 t/ha░░         │ Highlight row │
                          being read              │ Note on row   │
                                                  └───────────────┘
```

**D. Links and footnotes** (part 2). A tap on a raised number shows the note in a small card with "Go to note".

```
  ┌───────────────────────────────────┐
  │ Open this link in the browser?    │
  │ who.int/data/maize                │
  │              Cancel   [ Open ]    │
  └───────────────────────────────────┘
```

**E. Pictures** (part 4): the frame takes the picture's shape. One tap opens it full screen. Its words are folded under it.

```
  ┌──────────────────────────────┐        ▾ Text in this picture (14 lines)
  │          [ picture ]         │          Kofi: Are we meeting at four?
  └──────────────────────────────┘          Ama: Yes, at the lab.
  ▸ Text in this picture (14 lines)         [ Copy ] [ Translate ] [ Listen ] [ Add to page ]
```

**F. Original View** (part 5): the real page, turning and zooming as a PDF does today. New around it:

```
  ‹  Step 3 of 3  ›        only on slides that build up
  Hidden slide             small label on hidden slides
  Page 12 of 40…           while a long Word file is still being counted
  Finding your place…      when a long Word file opens in the middle

  ┌──────────────────────────────────────────────────────┐
  │ Simple view. Update Android System WebView to see     │    only on phones that
  │ the real pages.                          [ Update ] ✕ │    cannot show real pages
  └──────────────────────────────────────────────────────┘
```

**G. Dictionary update** (part 6)

```
  ┌──────────────────────────────────────────────┐
  │ A newer edition is ready: 2026 · 9 MB         │
  │                                  [ Update ]   │
  └──────────────────────────────────────────────┘
```

## Not known yet

- How fast the new Original View is inside Vern, and how much memory it uses. It was only measured in Chrome.
- Which Android System WebView version it needs. Probably 98, from 2022.
- How well old `.ppt` files of your own come out. None were on the phone or PC.
- Right-to-left documents and the screen reader on the new pages.
