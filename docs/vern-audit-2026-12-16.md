# Vern Android audit

*Night of 15–16 December 2026, on `reader-redesign` at commit df1ec0f (3.1.0, build 56).*

## How this was done, and what it covers

The app is 450 Kotlin files and about 111,000 lines. I did not read every line by eye in one night. I worked in three layers:

1. **Whole-codebase scans** of every file for known problem shapes: work on the main thread, unowned coroutines, blocking calls, swallowed cancellation, hard-coded English, emoji, colours outside the theme, components that bypass the UI kit, unused functions and strings, unbounded caches, and network clients.
2. **Reading the risky paths end to end:** startup, the playback service, the repository and settings storage, backup restore, sharing, the PDF and original viewers, the reader page, the AI requests, the voice engines, the manifest, the backup rules, the R8 rules and the build.
3. **Measuring the 3.1.0 release itself:** what is inside the APK, and Android lint across the whole app (summary at the end).

Every finding below names its file. Nothing in this report was changed in code tonight. The 3.1.0 release that was sent was built before the audit.

## Fix first

These are the findings with real consequences beyond code quality.

### 1. A copyrighted book ships inside the app

`app/src/main/assets/books/who_moved_my_cheese.txt` is the full text of *Who Moved My Cheese?* (Spencer Johnson, 1998), 8,305 words including Kenneth Blanchard's foreword, with the published cover (`assets/covers/who_moved_my_cheese.jpg`). Since v2.0.0 (commit 2c2ad3a, 19 August) it has been added to every new library as a sample book, and a repair loop rewrites its cover at each start (`ui/ReaderViewModel.kt` 198–215 and 287+, `ui/ReaderViewModelOnboardingAndQuests.kt` 181–191, `ui/screens/ReaderPageItemView.kt` 469).

The book is still under copyright. On Google Play this is an intellectual-property policy violation, and it could get the listing removed.

**Suggestion:** replace it with a public-domain sample (Vern already offers *As a Man Thinketh* and Aesop) and remove the title special cases.

The Discover catalogue also lists modern copyrighted books (Benny Hinn's *Good Morning, Holy Spirit*, Andrew Wommack titles) with their published cover images in `assets/covers`. The text is not bundled; those entries open the book explorer instead. The covers are still other publishers' artwork. **This needs your decision.**

### 2. "All files access" permission

The manifest requests `MANAGE_EXTERNAL_STORAGE`, which Vern's own file browser uses to scan the phone for books (`ui/ReaderViewModel.kt` 372, `AppOverlayAndHealthUi.kt` 118). Play allows it only for apps whose core purpose needs it (file managers, backup apps), and only with an approved declaration. Unless Vern already has that approval, the next review may reject it. The usual alternative is to let the reader pick folders through the system picker (persisted folder access), which needs no special permission. `SCHEDULE_EXACT_ALARM` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` are also on Play's sensitive list.

### 3. Work on the main thread that can freeze the app

- **Starting playback from the notification, a widget or headphones** runs `PlaybackService.handlePlay → loadDocument` on the main thread (`PlaybackService.kt` 271–311, 417–478). A book that is not already open is read from disk and split into sentences there. For a long book that can freeze the phone for long enough to trigger "Vern isn't responding".
- **Voice engines block a thread while they wait** (`tts/KokoroGraphPool.kt` 44, 72; `tts/PiperEngine.kt` 50; `tts/KittenEngine.kt` 22). `isReady()` uses `runBlocking` behind the same lock that speech generation holds, and on first use it loads the whole model inside that check. It is called from coroutines (`VoiceManager.kt` 423, the exporters), so a thread sits blocked for the whole model load.
- **Settings and pictures read during drawing:** the original view reads reader settings three times while composing (`ActualDocumentView.kt` 110, 131, 161). The reader's first page decodes the full-size cover while drawing (`ReaderPageItemView.kt` 454–475). Book notes read voice memos while drawing (`ReaderNotesAndBookmarksDialogsUi.kt` 129). The adaptive-cover palette decodes the full cover just to pick colours (`VeritasThemeUi.kt` 345).

### 4. Storage that only ever grows

| Folder | Cleaned? |
|---|---|
| `cache/shares` (highlight and word cards, full-quality PNG, 1–3 MB each) | never; each share is also copied into `shared_exports` |
| `cache/note_shares`, `cache/study_guides`, `cache/VernExports` | never |
| `cache/ocr_<file>/page_N.txt` | never, even after the book is deleted |
| `cache/pdf_outline` | never; old copies stay after a book changes or is deleted |
| `cache/font-previews`, `cache/note-link-thumbnails`, `cache/book_downloads` | never |

There is no overall cache limit; "Clear cache" in Settings is manual only (`DocumentRepository.clearAppCache`). The voice-model download cleanup (`tts/VoiceModelManager.kt` 413–426) is the right pattern; the other folders need the same.

The library list is also **stored twice on every save**: `saveDocuments` writes all books to SQLite **and** writes the whole list as JSON into the settings file, plus a full backup copy (`DocumentRepository.kt` 1367–1373). Notes, trash, reading lists, the queue, history, AI history, pronunciation rules and the reading tracker also live in that one settings file, each with a full `__bak` copy. Android reads the whole file at the first access and rewrites the whole file on every change. Reading sessions were moved out on 15 December (8.3 MB down to 0.67 MB); notes, lists and history should follow, and the library mirror can go.

### 5. App size: 73 MB, of which most is avoidable

| Part | Size |
|---|---|
| Neural voice engine (onnxruntime + sherpa-onnx), two phone types in one file | 45.8 MB |
| Code (dex); 36 % of its classes are BouncyCastle, kept whole by `-keep class org.bouncycastle.** { *; }` in `proguard-rules.pro`, including post-quantum crypto Vern never uses | 17.6 MB |
| Resource table: all strings in 10 languages; 555 of 2,912 English strings are unused | 3.8 MB |

Details and remedies are in `docs/lastwave-study-2026-12-16.md` (per-phone-type APKs, an on-demand voice-engine module using the Play Feature Delivery already in the app, narrower R8 keep rules).

## Correctness and robustness

- **Playback status is English text, and the UI parses it.** `PlaybackStateStore.statusMessage` is set to English sentences in 10 places ("Preparing playback…", "Paused.", "Could not find this saved reading."). They are shown as-is in the player panel and mini player in every language, and `LivePlaybackFloater.kt` 56 decides whether to show the status by matching English prefixes ("Preparing", "Could not", "Error"…). A status code with a string resource would fix both.
- **Coroutines that nobody owns:** `ActualDocumentView.kt` 832–849 (settings saves fall back to `CoroutineScope(Dispatchers.IO)`), `NoteSharing.kt` 229 (`CoroutineScope(Dispatchers.Main).launch`). Their work outlives the screen and cannot be cancelled.
- **Cancellation swallowed** where `runCatching` wraps a suspend call: `NoteMediaCleanupUi.kt` 23 and 34, `ReadingSessionsDashboard.kt` 154. There are 478 `runCatching` blocks in total; most are fine, but this shape hides cancellation and turns it into a silent failure.
- **Per-sentence progress save** (`DocumentRepository.saveProgress`, 1174–1184) reads the document row again on every spoken sentence just to check for the last sentence. The service already knows the sentence count.
- **Title special cases:** *Pilgrim's Progress* is detected by title in `PlaybackService.kt` 441, and *Who Moved My Cheese* in four places. Catalogue IDs exist for this.
- **Big imports held in memory:** `PptxExtractor.kt` 140 keeps every slide picture as a byte array, and `DocumentExtractor.kt` 761 keeps all DOCX media at once, on top of the 64 MB whole-file read. A picture-heavy deck can need well over 100 MB.
- **Error text leaks to users:** toasts such as "Error sharing file: ${e.message}" (`AiPromptLauncher.kt` 248, `ReaderActions.kt` 862, `StudyGuidePdfExporter.kt` 749) show raw exception text.
- **Startup** reads about 20 stores one after another in a single coroutine (`ui/ReaderViewModel.kt` 168–200). All annotations are read twice there (`loadAllAnnotations`, then `loadAnnotationCount`, which reads them again).

## Networking

Thirteen files each open their own `HttpURLConnection` with their own timeouts (5 s for link previews up to 60 s for voices, 120 s for AI). Nothing is shared: no common client, no HTTP cache, no request log, and no IPv4-first fallback for mobile networks whose IPv6 fails. The AI client (`AiRequests.kt`) is well done: clear error classes, key in headers, and the connection is cancelled when the caller stops. Voice downloads resume and retry. A small shared client would give every other caller the same quality. See the LastWave report.

## Identity and consistency

What does not yet match the redesign rules in `design-refs/app-ui-spec.md` and your decisions:

- **Emoji still on screen** after the 15 December emoji-to-icon pass: 🔥 in the Insights calendar line (`l10n_dynamic_098`, `LibraryInsightsCalendarUi.kt` 182), "Mastered 🏆" (`LibraryQuizMetricsDialogUi.kt` 85, `LibraryStudyHistoryAndQuizUi.kt` 99), "⚠️ original document view is unavailable" (`ActualDocumentDialogsUi.kt` 235), "⚡ RSVP Speed Reader" (`RsvpSpeedReader.kt` 217), and the flashcard widget's "No flashcards yet 📚" (`FlashcardWidget.kt` 189). Another 24 emoji strings exist but are unused.
- **Old-style surfaces:** 11 files still draw divider lines (`HorizontalDivider`: ActualDocumentChromeUi, DocPlayerPanelUi, DocumentCanvasUi, FileBrowserUi, AboutAndHelpUi, NotesChecklistAndToolbarUi, OnboardingViews, ReaderMenusAndSearchUi, ReaderPageItemView, ReaderPlayerPanelUi, VoiceStudioUi; a twelfth, ReaderToolsSheet, is dead code). Material's own `TopAppBar` and `IconToggleButton` remain in the notes toolbar, `ListItem` in scan import, and `Tab` in the library top bar.
- **The PDF viewer's add-note dialog** is the old Android View dialog with English text ("Add note to sentence n", "Save", "Note saved.") in `VeritasPdfViewerSelectionHelper.kt` 117–160. Tonight's Book notes panel over the PDF uses it for "Add note".
- **The original view's page cards** (EPUB, Word, slides) still have their own page badge and ‹ › buttons, which repeat the new bars (`DocumentCanvasUi.kt`).
- **Colours outside the theme:** file-type colours in the file browser (`FileBrowserItemCardsUi.kt` 95–102) do not change with dark mode or High Contrast. Search highlights in the reader are fixed yellows (`ReaderPageItemView.kt` 245–246). The catalogue's cover gradients are artwork, so they are fine.
- **Title Case leftovers** against sentence case elsewhere: "Recognized %1$s Flashcards", "View Full Reading Insights", "Generated %1$s Flashcards".

## English left in a 10-language app

- 48 toasts with literal English (for example `AiPromptLauncher.kt`, `ReaderActions.kt`, `AppOverlayAndHealthUi.kt`, `SyncAndBatteryDialogsUi.kt`, and the voice preview's "Voice model not downloaded yet…").
- Notifications from background work: book download, dictionary download, import ("Vern is extracting text in the background..."), streak reminder ("Read or listen today to keep it going…").
- Every exported PDF (study guide, vocabulary guide, bookmarks, study notes): headings, "Generated on…", "Sentence #n • Page n", English plurals (`StudyGuidePdfExporter.kt`).
- Share cards: "Shared via Vern", "VERN VOCABULARY" (`ReaderActions.kt`).
- Small UI text: "Select a highlight color" and "Remove bookmark" (`OriginalSelectionActionHandler.kt` 111, 127), "Online" in the voice list (`ReaderDockUi.kt` 1349).

## Dead code

83 functions are referenced nowhere in the app or its tests. Several are whole screens left behind by the redesign:

- Old reader tools sheet: `ReaderToolsSheet`, `SettingsSubItem`.
- Old original-view bars: `ActualDocumentTopBar`, `ActualDocumentBottomBar`, `ActualDocumentZoomPill`.
- Old PDF viewer chrome: `showTopMenu`, `showPlaybackMenu`, `applyToolbarInsets`, `applyDeckInsets`, `iconButton`, `brandTile`, `toggleFullScreen`. The activity also keeps eight View fields (`playPauseControl`, `panelStatusLabel`…) that are never set, so the code updating them never runs.
- Old Insights cards: `InsightsGoalCard`, `InsightsStreakRestore`, `InsightsWeekBarsCard`.
- Unused onboarding screens: voice audition, AI selection, feature showcase.
- Others: `BouncyFilledButton`, `BouncyTextButton`, `StatTile`, `EmbeddedOnboardingBlock`, `QueueSection`, `SelectedTextToolbar`, `TutorialDialog`, and repository and view-model helpers such as `toggleAnnotation`, `refreshAnnotations`, `continuePdfExtractionInBackground` and `cancelClassicDownload`.

There are also 555 unused English strings, each existing in 10 languages. Removing all of this makes the code easier to change and the app smaller.

## Things that are done well (keep them)

- **The UI kit and its test:** `VernKitTest` stops screens from using Material components directly, including through wildcard imports. This is why the redesign could reach every screen.
- **Backup restore safety:** bounded sizes, entry limits, zip-slip guards, staged files and a recovery journal (`DocumentRepositoryBackup.kt`, `BackupRestoreSafety.kt`, `RestoreRecoveryJournal.kt`).
- **Secrets:** API keys sit in a separate settings file excluded from cloud backup and device transfer (`backup_rules.xml`, `data_extraction_rules.xml`), and are sent in headers, never in URLs.
- **Voice downloads:** resumable, retried, verified, and cleaned up when interrupted.
- **Covers:** `BookCoverLoader` decodes at the size needed and keeps a small memory cache. The places listed above should use it too.
- **PDF memory:** PDFBox uses part memory and part disk (a quarter of the heap, 32–128 MB) instead of loading huge PDFs whole.
- **State split:** the UI reads only the parts of state it needs (`ui/ReaderUi.kt`), so a sentence change doesn't redraw the whole app.

## Suggested order

1. Replace the copyrighted sample book; decide on the modern catalogue covers and on the All-files permission. *(Legal and store risk.)*
2. Move playback's book loading and the voice engines' readiness checks off the main thread and out of `runBlocking`. *(Freezes.)*
3. Cache hygiene: age limits for share and export folders, delete a book's derived files with the book, and one overall cache budget. *(Storage.)*
4. Narrow the R8 keep rules, starting with BouncyCastle. *(Size, low risk, measurable.)*
5. Status codes instead of English status text; then the toasts, notifications and PDF exports. *(Languages.)*
6. Remove the dead screens, functions and strings. *(Cleanup.)*
7. Move notes, lists and history from the settings file to the database, and stop mirroring the library there. *(Startup and storage.)*
8. Identity leftovers: the remaining emoji, dividers, the PDF add-note dialog, and the original view's duplicate page buttons.

## Android lint

`:app:lintDebug` (Windows, Android Studio JBR, 20 minutes): **66 errors, 1,304 warnings, 8 hints**. Full report: `app/build/reports/lint-results-debug.html` (not committed; regenerate with the same task). What matters in it:

- **54 "errors" are one pattern:** `reader_dock_page` ("Page %1$s of %2$s") receives numbers in `ActualDocumentView.kt` 734 and `PdfViewerChrome.kt` 50 and 72. It prints correctly, but the numbers skip the language's own digits (Arabic, Hindi). Pass them through `localizedUiValue` as the reader does. The other errors: 8 resource reads through `LocalContext` in composables (`DocumentViewerChrome.kt` 273, `ReaderDockUi.kt` 513, `LibraryApiKeyAndVocabDialogsUi.kt` 211 and 262, `MainCatalogAndToolsDialogsUi.kt` 97 and 209, `VernSettingsSharingUi.kt` 89), which don't update when the language changes; 2 locale reads that don't follow a language change (`InsightsMoreUi.kt` 191, `InsightsOverviewPage.kt` 105); 1 unused `BoxWithConstraints` scope (`ReaderTopAppBarUi.kt` 131); and 1 old-style custom TextView in the PDF viewer.
- **Redrawing every frame while dragging:** the reader and document player panels read the drag offset during composition (`ReaderPlayerPanelUi.kt` 173, `DocPlayerPanelUi.kt` 116), so the whole panel recomposes on each frame of a drag. In continuous reading, `ReaderScreen.kt` 487 reads the first visible row during composition, so the whole reader recomposes on every row change. Reading these inside `graphicsLayer {}` or `derivedStateOf` avoids it.
- **Play policy, as above:** `MANAGE_EXTERNAL_STORAGE` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (`SyncAndBatteryDialogsUi.kt` 53).
- **An all-trusting certificate check** lives in BouncyCastle's `bcpkix` jar, which the R8 rule keeps whole. Vern does not call it, but keeping the whole library ships it anyway. This is one more reason to narrow the keep rule.
- **A static field holds a context:** `VoiceManager.kt` 318 keeps the preview `KokoroGraphPool`, and with it a context, in a static field.
- **Plurals:** Spanish, French and Portuguese lack the `many` form in `reading_plurals.xml` and `library_catalog_strings.xml` (21 places).
- **Free-space checks** use `usableSpace` instead of `getAllocatableBytes` before downloads and exports (`VoiceArchiveDownload.kt` 126, `SecureDownloads.kt` 41, `OfflineDictionaryStore.kt` 134, `AudioExportControls.kt` 34), so a full cache can block a download that Android could make room for.
- **Accessibility:** touch listeners without `performClick` on the reader's text views (`ReaderPageItemView.kt` 1519) and the PDF view (`VeritasPdfViewerActivity.kt` 613), so TalkBack can't activate them as clicks.
- **WebView with JavaScript** in the translation dialog and the book-catalogue browser. Checked: the translation view only allows HTTPS pages on the translation host, with file and content access off and no JavaScript bridge, so it is fine as it is.
- **Bulk warnings:** 580 unused resources (strings, drawables, colours), 279 "..." instead of "…", 163 plain `SharedPreferences.edit()` calls that could use KTX, 64 overly long vector paths, and 17 outdated dependencies.

## Status after the release pass (16 December 2026)

Done on `reader-redesign` (commits fc982dc to 492148c). Points 1 and 2 were left as they are by the owner's decision: both passed Play review.

| Finding | What was done |
|---|---|
| 3. Main-thread work | Playback reads and splits a book off the main thread; progress saves run on a background writer; voice engines have a suspending readiness check; the original view, first-page cover, memos and cover colours no longer read files while drawing. |
| 4. Storage | Cache janitor with a limit in Settings → Storage, day-old share files and week-old OCR pages removed, contents lists removed with their book. Notes, lists, queue, history, AI history, study cards and the tracker moved into the database; the library and annotation copies in the settings file are retired. |
| 5. Size | R8 keeps only the Bouncy Castle classes PDFBox reaches; per-phone-type APKs with `-Pvern.abiSplit=true`; 678 unused strings and 30 images removed. Not measured yet: needs a release build. |
| Correctness | Status text is translated and the floater reads its kind; unowned coroutines tied to their screen; cancellation no longer swallowed; startup reads in parallel and annotations once; big slide decks OCR one picture at a time; error toasts no longer show exception text. |
| Networking | One OkHttp client for all callers, IPv4 first, secure-DNS fallback, no repeat of sends, short request log in crash reports. |
| Identity | Last emoji removed, decorative dividers replaced by spacing, Material top bar, list rows and toggle replaced, PDF add-note uses the reader's note screen, duplicate page buttons removed, theme-aware file and search colours. |
| English text | Toasts, notifications, PDF exports, share cards, sleep-timer labels and small labels translated in all ten languages; 257 garbled German and Russian strings cleaned. |
| Dead code | 101 functions, 8 files and the PDF viewer's dead view fields removed. |
| Lint | Page labels use local digits; resource reads moved off `LocalContext`; locale reads follow the language; missing plural forms added; free-space checks count clearable cache; TalkBack can activate the reader text. |

Not done: the 163 `SharedPreferences.edit()` KTX suggestions, the 64 long vector paths and the 17 outdated libraries (each upgrade is its own risk). The German and Russian translations still need a proper review; only their garbled leftovers were removed.
