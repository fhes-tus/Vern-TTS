# What Vern can learn from LastWave

*Night of 15–16 December 2026. Read from the source of the owner's fork (`design-refs/lastwave/`, commit 48ea1d5, 1,080 Kotlin files, about 286,000 lines) and compared with Vern's source and its 3.0.1 release APK. Nothing here was measured on a phone.*

LastWave is GPL-3.0 and Vern is Apache-2.0. Everything below describes **behaviour to re-create in Vern's own code**. No LastWave code may be copied.

## The short answer

LastWave is a much bigger app than Vern, yet it stays small and light for five reasons:

1. **It never ships a large engine it can fetch or avoid.** Its biggest native parts are small audio libraries. Vern's APK is **73 MB, and 46 MB of that is the on-device voice engine** (onnxruntime 22 MB + 15 MB, sherpa-onnx 5 MB + 3 MB), shipped for two phone types in one file.
2. **Every cache has a ceiling, and the user can see and set it.** One storage budget (320 MB by default, 128 MB to 4 GB) is shared between artwork and streamed audio. Old entries are removed oldest-first. Vern has about ten cache folders and no overall budget, and several of them are never cleaned.
3. **Leftovers are swept on every start.** Half-written temporary files from killed downloads are deleted by name and age a few seconds after launch.
4. **It gives memory back when Android asks.** When the app goes to the background it releases its heaviest object. Low-memory phones automatically get smaller caches and fewer parallel downloads.
5. **Startup does almost nothing.** Every heavy object is created only when first used. Optional work waits until a few seconds after the first frame, and each job runs in its own task so one slow job never blocks the rest.

It stays smooth, even on a bad connection, because:

- **One shared network client** with a fixed limit on parallel requests, connection reuse, 8–15 s timeouts, automatic retry, and an **IPv4-first DNS lookup that falls back to secure DNS**. The code comment says this exists because some mobile carriers' IPv6 silently fails, which made songs take ages to start. That applies to networks in Ghana as much as India.
- **Images are sized for the screen and downgraded on mobile data.** Images already seen load from disk without asking the server again. While a better image loads, the previous one stays on screen, so nothing flickers.
- **Compose is told which data never changes** (a stability file and 104 `@Stable`/`@Immutable` marks against Vern's 7), and lists tell Compose what kind each row is (74 places against Vern's 1). This lets Compose skip redrawing rows.
- **A baseline profile and profile installer** make the hot screens run as compiled code from the first launch. Vern already copied this on 14 December.
- **Endless animations stop when they can't be seen**, and a long title scrolls three times, then rests. The developer measured a 90 fps redraw from an endless marquee.

## Size: where Vern's 73 MB goes

| Part of the 3.0.1 release APK | Size |
|---|---|
| Voice engine (onnxruntime + sherpa-onnx, arm64 + armv7) | **45.8 MB** |
| App code (classes.dex, classes2.dex); **36 % of its classes are the BouncyCastle crypto library, kept whole by a broad R8 rule** | 17.6 MB |
| Resource table (all strings in 10 languages) | 3.8 MB |
| Images and fonts in `res/` | 2.9 MB |
| PDFBox fonts and character maps | about 2 MB |

What Vern can do, biggest first:

1. **Publish one APK per phone type for sideloaded builds** (arm64 for nearly every current phone, armv7 for old ones). Each file loses about 19 MB at once. The Play Store already does this through the App Bundle, so Play users already get the smaller download. Telegram and GitHub users do not.
2. **Download the neural voice engine on first use**, the same way voice models already download. Vern already ships one on-demand Play module (menu translation), so the plumbing exists. People who only use system voices never pay for it. That is about 46 MB, or 23 MB per phone type.
3. **Stop keeping whole libraries in R8.** `proguard-rules.pro` keeps all of BouncyCastle (6,289 of 17,559 classes in the 3.1.0 dex, including post-quantum crypto Vern never uses), all of PDFBox, ML Kit and androidx.pdf. Keeping only what PDF decryption and font loading need should remove several MB of code. LastWave keeps almost nothing whole.
4. **Clear out unused text:** 555 of Vern's 2,912 English strings are used nowhere, and they exist in all 10 languages, about 5,500 entries. Removing them shrinks the 3.8 MB resource table.
5. **Check which PDFBox character maps are needed.** The CJK maps are only used for Chinese, Japanese and Korean PDFs.

## Storage: what grows on the phone over time

| Folder | Cleaned? |
|---|---|
| `cache/shares` (highlight and word cards, full-quality PNG) | **never**. Every share leaves 1–3 MB behind, and the same picture is also copied into `shared_exports` |
| `cache/note_shares`, `cache/study_guides`, `cache/VernExports` | **never** |
| `cache/ocr_<file>/page_N.txt` (OCR text per page) | **never**, kept even after the book is deleted |
| `cache/pdf_outline` (contents lists) | **never**. Old copies stay after a book changes or is deleted |
| `cache/font-previews`, `cache/note-link-thumbnails`, `cache/book_downloads` | **never** |
| `cache/shared_exports`, `quote_*` | after 24 h |
| `files/scan_imports` | after 7 days |
| `cache/original_view_archives` | after 24 h |
| Voice model downloads cut off mid-way | removed (good) |

Android can clear `cache/` when space runs low, but many phones never get that low, so the folders just grow. The LastWave pattern for Vern:

- **One cache budget** (for example 150 MB) covering all of `cache/`, cleaned oldest-first a few seconds after each start and whenever something is written.
- **A per-folder age limit** for anything made only to be shared: delete after a day.
- **Remove a book's derived files when the book is removed** (OCR pages, outline cache, page images).
- **Show it in Settings → Storage** with a cache size the reader can change, as LastWave does. Vern already measures storage (`computeStorageBreakdown`), so only the limit and the automatic cleaning are missing.

The library itself is also stored twice. Every save writes the whole book list to the SQLite database **and** into the settings file, as JSON plus a full backup copy. Notes, reading lists, history and AI history live in that same settings file, which Android reads in full at every start and rewrites in full on every change. Moving them into the database is the same job already done for reading sessions on 15 December, when the settings file shrank from 8.3 MB to 0.67 MB.

## Smoothness and network: what to borrow

| LastWave | Vern today | Suggestion |
|---|---|---|
| One shared HTTP client: parallel-request limit, connection reuse, 8–15 s timeouts, retry | 13 files each open their own `HttpURLConnection` with their own timeouts (5–60 s) | One small shared client for AI, translation, dictionary, fonts, catalogue and link previews |
| IPv4-first DNS with secure-DNS fallback and cached answers | system DNS only | Worth it for Ghanaian mobile networks; test on MTN and Telecel data |
| One log line per request with host type and time taken | none | Makes "it's slow" reports answerable from a diagnostics file |
| Startup diagnostics trail; crash, ANR and low-memory-kill recorder keeping the last 10 | crash report file only | Record ANRs and process exits (`ApplicationExitInfo`) as well |
| Releases its heaviest object on `onTrimMemory(BACKGROUND)` | nothing | Release loaded voice models and parsed EPUB/DOCX/PPTX caches when Vern goes to the background and nothing is playing |
| Smaller caches and fewer parallel jobs on low-RAM phones | same settings everywhere | Use `isLowRamDevice` for cover cache size, page look-ahead and OCR parallelism |
| Compose stability file; `contentType` on every list | 7 stability marks; 1 `contentType` | Add both to the library, notes, Study and history lists |

## Animation

LastWave's motion system is one small file of named springs, used everywhere:

- **Movement springs** with a little give: fast (damping 0.75, stiffness 1500) for presses, default (0.8, 650) for layout, slow (0.85, 400) for big moves.
- **Fade and colour springs** with no bounce at all: 1500, 700 and 400.
- **Pages slide over each other without fading.** The comment explains that fading a full-screen page made the GPU copy it off-screen on every frame. Going back slides the old page a quarter of the way.
- **Press feedback** squeezes to 96 % on a spring and springs back.
- **Haptics on 232 actions** (Vern has 35): a light click on most taps, a tick while dragging selection handles and sliders, and distinct on/off feels for toggles.
- **Animations stop when unseen**, and a long title scrolls three times, then rests.
- **One overscroll effect:** it turns off Android's own stretch where it adds its rubber-band. Two systems reacting at once had felt like "it stopped, then moved again".

Vern's motion (`VeritasMotion`, rebuilt on 15 December) is already close: shared curves, sliding pages, covers that sink under the finger, and reduce-motion support. The gaps are **haptics** (Vern is very sparse) and **one consistent press response**, which tonight's Neumorphic change now gives every pressable panel. Endless loops are already few in Vern (four: the moving wavy bar, the recording pulse, the onboarding glow and the reading-pages drawing), and the resting-loops work of 14 December covers the main ones.

## Design language compared

LastWave's own rules (`DESIGN.md`) and how Vern sits against them:

| LastWave rule | Vern |
|---|---|
| One focal point per screen; everything else quieter | Worth checking on Home and Insights, which stack many cards of similar weight (judged from the code, not seen on a phone) |
| Remove before adding; no decorative dividers or boxes | Vern puts almost everything in filled cards, and 12 screens still draw divider lines |
| Hierarchy through type and space, not boxes ("a card on a flat background is just a border") | Vern's identity is cards: it is the opposite choice, made on purpose. Keep it, but use fewer, larger cards and let lists breathe without a card per row |
| Glass only for chrome floating over content, never as a skin for content | Vern's Liquid Glass pack also makes content cards glass. Worth reconsidering for readability |
| Animate only what the user caused; never loop for decoration | Vern keeps loops to a minimum (the wavy bar moves only while something plays) |
| Filled icon = on, outlined = off, as one pair | Vern mostly follows this |
| A control that can't act is hidden, not shown disabled | Vern dims (for example Page effects while scrolling). That is defensible when it teaches something |
| Every state designed: loading, empty, error, long text, RTL, large font, landscape | Vern's landscape was only started tonight (navigation rail); large font and RTL were not reviewed |
| Look at it light and dark, portrait and landscape, small phone and tablet before calling it done | Vern's own rule since 12 Dec: render screens without a phone |

**What makes LastWave feel premium** is not any single effect. It is the restraint: few elements, every tap answered by touch, motion that is quick and never decorative, and pictures that never flicker or reload. Vern's strengths are different and worth keeping: its theme packs, its reading-first typography and its paper tones. The best path is to keep Vern's identity and borrow LastWave's discipline.

## Recommended order for Vern

1. **Storage hygiene:** one cache budget, cleaning on start, and a book's derived files deleted with the book. Small, safe, and it stops the app slowly eating space.
2. **Size:** narrower R8 keep rules (BouncyCastle first), **per-phone-type APKs** for Telegram/GitHub builds, then **download the neural voice engine on first use**: up to 46 MB off the install.
3. **Move notes, lists and history out of the settings file** into the database, and stop mirroring the library there.
4. **One shared network client** with IPv4-first DNS, retry and a request log.
5. **Haptics pass.**
6. **Compose stability file and list `contentType`** for the long lists.
7. **Memory release on background** and low-RAM settings.

Each item is independent, so they can be done one at a time, as the owner prefers.

## Status after the release pass (16 December 2026)

1. Storage hygiene: done (cache limit, cleaning after start, derived files removed with their book).
2. Size: narrower R8 rule for Bouncy Castle and per-phone-type APKs done. The voice engine was **not** made an on-demand download: Play Feature Delivery does not reach copies installed from Telegram or GitHub, and their neural voices would stop working.
3. Notes, lists and history in the database: done, with the library copy in the settings file retired.
4. Shared network client: done with OkHttp (owner approved), IPv4 first and secure-DNS fallback.
5. Haptics: on/off feels for switches and checkboxes, a tick for choices, and play/pause. Plain taps stay silent, as Vern decided in August.
6. Compose stability file: already present; list content types added to the library, Study and notes lists.
7. Memory release on background and low-RAM settings: done.
