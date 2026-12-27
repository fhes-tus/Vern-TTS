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

## Trying it in the real window

`VERN_PROFILE_DIR=<full path of an empty folder>` starts Vern with a library of its own, so your books are not touched.
`WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS=--remote-debugging-port=9333` lets a Playwright script drive that window.
Browser tests did not show that the app stopped at start-up; only this did.
