# Vern PC: what it is and how it is built

Vern PC is Vern Android made for a desk: the same identity, features and wording, with a side rail, panes side by
side, a mouse and a keyboard. It lives in `desktop/` (Tauri 2, Rust, SQLite, React). Android's source is the
reference for how a feature looks and behaves; this file only says how the PC version is put together.

## Why this stack

More than half of Android's Kotlin is written against Android itself (WebView, TextToSpeech, WorkManager, PdfRenderer),
so a Compose desktop build would need that half written again and would have no web view for the original pages.
The Rust backend already did voices, dictionary, backup, Android restore and OCR. What was wrong was the interface and
the text model, so those were replaced.

## Parts

| Folder | What it holds |
| --- | --- |
| `desktop/src/theme` | Android's colour engine: palettes, the four packs, fonts. Everything ends as CSS variables. |
| `desktop/src/kit` | Buttons, cards, sheets, rows, covers, icons. Pages never draw their own. |
| `desktop/src/app` | The store, the shell (rail, menu, player) and routes. |
| `desktop/src/text` | Files to text: blocks (headings, paragraphs, lists, tables, pictures) over numbered sentences. |
| `desktop/src/reader` | Text, Original and Listen views and their tools. |
| `desktop/src/pages` | Home, Library, Study, Notes, Insights, Settings. |
| `desktop/src-tauri` | Storage, voices, speech, backup, network. The only owner of saved data. |

## Rules

- A sentence number is the address of everything: place, bookmarks, highlights, notes, speech. A layout lies over the
  sentences and never changes their numbers. A book saved without a layout gets one from its original file.
- `list_books` returns no text. `get_book_text` fetches one book.
- `/original` is copied from Android's assets by `scripts/assets.mjs`; do not edit the copy.
- Book markup is never inserted as HTML. EPUB chapters are shown as designed only in a frame without scripts.
- Colours come from the theme variables. Accent is for the main action, progress and the current choice.
- Left out on purpose: widgets, notifications and lock-screen controls, battery and storage permissions, launcher icons,
  orientation, shake gestures, haptics.

## Book sites (Discover)

`src-tauri/src/book_sites.rs` shows five sites in a web view of their own under Vern's bar (`src/pages/site.tsx`). A site
is treated as hostile:

- Tauri commands belong to the web view named `main` only (`capabilities/main.json`). Any command from a site is refused.
- The page may go only to its own https address. Other addresses, pop-ups, other programs, permissions, dialogs, saved
  passwords, extensions and developer tools are refused. The browser profile is private and is deleted afterwards.
- A download waits as `<random>.part` in `site-files`. Its content, not its name, must be an EPUB, a PDF or plain text of
  at most 64 MB. Nothing is added to the library before the reader says so, and nothing is ever started.
- A new site needs an entry in `SITES` there and one in `bookSites` in `site.tsx`.

Tauri's `unstable` feature is on for this: it puts two web views in one window. Test resizing in the real window.

## Contents, classics and voices

- `src/text/outline.ts` decides the contents list: the list inside the file first, then marked headings, then lines that
  name themselves ("Chapter 3", "2.1 Methods"). `OUTLINE` in `model.ts` is its version; raise it and older books get a new
  list when they are opened.
- Classics come as Gutenberg's EPUB with its cover, and as plain text when there is no EPUB. Large files go to the
  backend in pieces of 1 MB, because one large message stops the web view.
- `src/text/speech.ts` turns written text into spoken words (dates, money, Roman numbers, formulas, Bible verses) before
  any voice gets it. The backend adds the pauses. Do not change words in Rust as well.
- Voices are pinned by size and SHA-256 in `voices.rs`. A publisher that replaces its file breaks that download until the
  entry is updated. `cargo run --release --example verify-voices -- <voices folder> <output folder>` speaks with each one.

## Pictures and dark originals

- `src/text/pdf-pictures.ts` finds the pictures and drawn charts of a PDF page. A layout holds only their address
  (`pdf:page:l,t,r,b`); `src/reader/pdf-picture.tsx` draws that part of the page when it comes into view. Nothing is copied
  into the library.
- `src/reader/dark-page.ts` decides how a page of the Original view goes dark: turned, with its pictures laid over it in
  their own colours, or only dimmed when the page is a photo.

## Study pages, lines and sync

- `src/pages/practice.tsx` shows cards and quizzes, `paste.tsx` and `src/study-import.ts` read pasted ones,
  `study-pdf.tsx` prints through the web view's own print window (page rules in `study.css`), `src/reader/quote.tsx`
  draws lines from Listen as a picture. How cards look is a setting (`ui.cards`); a card has no gradient of its own.
- Sync with the phone: rules, items and the line are in `vern-sync.md`.

## Trying it in the real window

`VERN_PROFILE_DIR=<full path of an empty folder>` starts Vern with a library of its own, so your books are not touched.
`WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS=--remote-debugging-port=9333` lets a Playwright script drive that window.
With port 0 the main page and the book site each write their own port to `EBWebView/DevToolsActivePort` in their folder.
Browser tests did not show that the app stopped at start-up; only this did.
