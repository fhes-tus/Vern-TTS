# Dictionary and Library Updates: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The offline dictionary knows the 2026 edition, how words are said, and the small grammar words; and Vern's libraries are brought up to date and watched from then on.

**Architecture:** The dictionary store learns two known packs, the current one and the one before it, and always uses the newest that is installed. The 2026 pack is built from its JSON files, one file at a time. Grammar words are a small list inside the app. Library updates go in small groups, each tried on the phone before the next.

**Tech Stack:** Kotlin, SQLite, `org.json`, WorkManager, JUnit 4; GitHub Dependabot. No new library.

**Spec:** `docs/original-view-and-extraction-design.md`, section 8 (steps 14 to 16 of section 10)

## Global Constraints

- An installed dictionary keeps working until the new one is fully in place. An update that fails or is cancelled changes nothing.
- The pack is downloaded only when the user taps. Nothing is downloaded by itself.
- Offline stays offline: no lookup in the offline source goes to the internet.
- Grammar word meanings are written for Vern, not copied from another dictionary.
- Text shown to the user goes in `strings` for all ten languages. UI comes from `ui/kit`.
- Library updates never share a release with a large step of the other plans. Any update that causes a fault is taken back, and the reason is written beside its version.
- Dependabot covers the Android build and `tools/original-view`, not `desktop/`.
- `T A B` runs the named test classes; `BUILD` is `:app:assembleDebug -PdebugApplicationIdSuffix=.checks` with the same settings:
  ```bash
  JAVA_HOME="C:\Program Files\Android\Android Studio1\jbr" ./gradlew "-Dorg.gradle.jvmargs=-Xmx3g -XX:+UseSerialGC -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --no-parallel --max-workers=2 :app:testDebugUnitTest --tests "com.veritas.reader.A" --tests "com.veritas.reader.B"
  ```
- Commit by path at the end of each task. No co-author line.

## Review Focus

1. Someone with the 2025 pack opens the new Vern without internet: lookups work as before. (Task 1)
2. The phone runs out of space, or the app is closed, in the middle of the update: the old pack is still there. (Task 1)
3. "lead" and "bow", which are said in two ways: each meaning shows its own. (Task 2)
4. "Whose", with a capital, at the start of a sentence, and "who's": both find an answer. (Task 3)
5. An updated library works in the test app but not in the release app, where unused code is removed. (Tasks 5 to 7)

## Files

| File | Job |
|---|---|
| `WordNetDictionary.kt` | The two known packs |
| `WordNetJson.kt` (new) | Reading the 2026 files |
| `OfflineDictionaryStore.kt`, `DictionaryDownloadWorker.kt` | Newest installed pack; safe update; pronunciations |
| `GrammarWords.kt` (new), `app/src/main/assets/grammar_words.json` (new) | The built-in list |
| `DictionaryLookup.kt`, `ui/screens/OfflineDictionaryUi.kt` | Showing all of it |
| `.github/dependabot.yml` (new), `docs/parts-to-check.md` (new) | Watching for updates |

Kotlin files are in `app/src/main/java/com/veritas/reader/`.

---

## Step 15 of the design: the dictionary

### Task 1: The 2026 edition beside the old one

**Files:** Create `WordNetJson.kt`. Modify `WordNetDictionary.kt`, `OfflineDictionaryStore.kt`, `DictionaryDownloadWorker.kt`, `ui/screens/OfflineDictionaryUi.kt`, strings. Test `WordNetJsonTest.kt`, `WordNetDictionaryTest.kt`, androidTest `OfflineDictionaryInstrumentedTest.kt`.

**Interfaces:** Produces

```kotlin
internal data class DictionaryPack(val id: String, val title: String, val url: String, val sha256: String, val downloadBytes: Long, val source: String, val license: String, val credit: String)
internal object EnglishDictionaryPack { val CURRENT: DictionaryPack; val PREVIOUS: DictionaryPack; fun installed(names: Set<String>): DictionaryPack? }
internal data class JsonEntry(val lemma: String, val pos: String, val synsets: List<String>, val forms: List<String>, val said: List<Said>)
internal data class Said(val ipa: String, val variety: String?)
internal data class JsonSynset(val id: String, val pos: String, val definition: String, val examples: List<String>, val words: List<String>)
internal object WordNetJson { fun entries(json: String): List<JsonEntry>; fun synsets(json: String): List<JsonSynset> }
// DictionaryPackInfo gains: updateAvailable: Boolean
```

| | Value |
|---|---|
| `CURRENT.id` | `oewn-2026` |
| `CURRENT.url` | `https://github.com/globalwordnet/english-wordnet/releases/download/2026-edition/english-wordnet-2026-json.zip` |
| `CURRENT.downloadBytes` | 9,392,609 |
| `CURRENT.sha256` | `126d271824ccfb57a991bbdfdf4d73b2662bda54b461a010b1aed83eb2a04597` |
| `PREVIOUS` | today's values, unchanged |

**What the owner will see** in the dictionary's details, only when the 2025 pack is installed:

```
  English dictionary 2025 · works offline
  ┌──────────────────────────────────────────────┐
  │ A newer edition is ready: 2026 · 9 MB         │
  │                                  [ Update ]   │
  └──────────────────────────────────────────────┘
```

- [ ] **Step 1: Write the failing tests**
  - `WordNetJsonTest`, on short pieces of the real files: "abandon" as a verb keeps the order of its meanings; a key `n-1` is the noun, first way of saying it; `01760804-s` belongs to the adjectives; irregular `form` values are kept ("children"); an example that is an object gives its `text`; several definitions are joined with "; "; an entry without a sense is left out; a broken file throws.
  - `installed(setOf("oewn-2025.sqlite"))` is `PREVIOUS`; with both names it is `CURRENT`; with none it is null.
  - On a device: with the 2025 pack installed, `lookup("entity")` works and `updateAvailable` is true; a cancelled or a damaged 2026 install leaves 2025 working; a finished one removes the 2025 file, and `lookup("children")` gives "child".
- [ ] **Step 2: Run** `T WordNetJsonTest WordNetDictionaryTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** `install` checks size and SHA-256 of the archive against the pack it is given, reads the zip entry by entry (entries under `src/yaml/`, 4 MB at most each, 60 MB in all, other names refused), and builds `oewn-2026.sqlite` under a temporary name with the tables of today. Only after the word count is checked is it renamed, and only then is the older file deleted. `DictionaryDownloadWorker` stops early only when `CURRENT` is installed. "Update" uses the same worker and the same progress line as a first download. Saved words keep the source they were saved with. The old reader of the 2025 text format is removed: 2025 can still be used, but no longer be installed.
- [ ] **Step 4: Run** `T WordNetJsonTest WordNetDictionaryTest DictionaryVocabularyTest SavedDictionaryLookupTest VernKitTest AppLocalizationResourcesTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Check on the phone** the update from a real 2025 pack; the time it takes; the free space needed (state both numbers in `progress.md`); lookups during the update.
- [ ] **Step 6: Commit** `Move the offline dictionary to the 2026 edition`.

### Task 2: How a word is said

**Files:** Modify `OfflineDictionaryStore.kt`, `WordNetDictionary.kt`, `ui/screens/OfflineDictionaryUi.kt`. Test `PronunciationChoiceTest.kt`, androidTest `OfflineDictionaryInstrumentedTest.kt`.

**Interfaces:** Consumes `Said`. Produces `DictionarySense.pronunciation: String?`, `DictionaryEntry.pronunciation: String?`, `internal object PronunciationChoice { fun pick(said: List<Said>, country: String): String? }`

- [ ] **Step 1: Write the failing test** `PronunciationChoiceTest`: for a phone set to Ghana or the United Kingdom, "GB" is taken before one without a country, then the first; for the United States "US" first; none gives null; the text is shown as `/haʊs/` with one pair of strokes, whatever the file has.
- [ ] **Step 2: Run** `T PronunciationChoiceTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** A new table `pronunciations(lemma, pos, rank, ipa, variety)` keeps the homograph number. When all senses share one pronunciation it stands under the word, where the online one stands today. When they differ ("lead"), each part of speech, or each homograph, shows its own. Most words have none, and then the line is not shown. The dictionary's speaker still sends the written word to the voice.
- [ ] **Step 4: Run** `T PronunciationChoiceTest DictionaryVocabularyTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 5: Commit** `Show how words are said, offline`.

### Task 3: Grammar words

**Files:** Create `GrammarWords.kt`, `assets/grammar_words.json`. Modify `DictionaryLookup.kt`, `ui/screens/OfflineDictionaryUi.kt`. Test `GrammarWordsTest.kt`.

**Interfaces:** Produces `internal object GrammarWords { fun lookup(word: String): DictionaryEntry?; val words: Set<String> }`

The list (88 words): the, me, my, myself, we, us, our, ours, ourselves, you, your, yours, yourself, yourselves, him, himself, she, her, hers, herself, itself, they, them, their, theirs, themselves, this, that, these, those, whom, whose, which, what, whoever, whomever, whichever, and, nor, for, if, unless, until, because, since, although, whereas, whether, than, of, to, with, from, into, onto, upon, among, amongst, during, against, toward, towards, without, beside, per, via, could, shall, should, would, ought, anybody, anyone, anything, everybody, everyone, something, where, when, how, amid, unto, lest, albeit, else, whenever, cannot, fro.

One entry looks like this:

```json
{"word": "whom", "kind": "pronoun", "meanings": [{"text": "The person that something is done to; \"who\" after a verb or a preposition.", "example": "The teacher whom everyone trusted retired in May."}]}
```

- [ ] **Step 1: Write the failing test** `GrammarWordsTest`: every word of the list has one to four meanings, each with an example that contains the word; "Whose" and "“whose”" find "whose"; "who's" and "they're" find "who" and "they" when the pack has them, else the built-in word; no meaning is longer than 140 letters; no meaning is only the word itself; a word outside the list gives null.
- [ ] **Step 2: Run** `T GrammarWordsTest`. Expected: FAIL.
- [ ] **Step 3: Implement.** The offline lookup asks the pack first and the list only when the pack has nothing. The list works even without the pack. Its source line says "Vern's own list". Saving such a word works like any other.
- [ ] **Step 4: Let the owner read the 88 meanings** in the hand-over message as a file link before release.
- [ ] **Step 5: Run** `T GrammarWordsTest DictionaryVocabularyTest`, then `BUILD`. Expected: PASS.
- [ ] **Step 6: Commit** `Add grammar words to the offline dictionary`.

---

## Step 14: watching for updates, and the small ones

### Task 4: Dependabot and the list by hand

**Files:** Create `.github/dependabot.yml`, `docs/parts-to-check.md`.

- [ ] **Step 1: Write** `dependabot.yml`: `gradle` at `/`, monthly, with three groups named after the table in design section 8.2 (small; needs a check; build tools), and at most five open proposals; `npm` at `/tools/original-view`, monthly, once that folder exists. It proposes; a person decides. Nothing merges by itself.
- [ ] **Step 2: Write** `parts-to-check.md`: Sherpa-ONNX (1.13.8), the voices' own files, the dictionary (2026), the bundled fonts, and PDFBox-Android (last release January 2023), each with its address, our version, and the date last looked at.
- [ ] **Step 3: Check** the file with GitHub's own check after the owner has pushed it. It starts working only once it is on `main`.
- [ ] **Step 4: Commit** `Watch for library updates`.

### Task 5: The small updates

**Files:** Modify `app/build.gradle.kts` (and any other build file that names the version).

- [ ] **Step 1: Look up the newest stable versions again** on Google Maven and Maven Central, because weeks may have passed. Read the change notes of each for anything removed.
- [ ] **Step 2: Update together:** re2j, Commons Compress, Commons Lang, Bouncy Castle, window, activity, backdrop, ML Kit common, text recognition, palette.
- [ ] **Step 3: Run** `T PptLegacyExtractorTest EpubDocumentParserTest PptxOriginalViewTest` with the PDF import classes that are there by then, then `BUILD` and `:app:assembleRelease` to see that the shrinker still passes.
- [ ] **Step 4: Check on the phone** with a release-type app: import one file of each kind, a password-protected PDF, text recognition of a photo, a backup and its restore.
- [ ] **Step 5: Commit** `Update small libraries`. One that fails is taken back, with the reason beside it.

---

## Step 16: the larger updates, one at a time

### Task 6: Libraries that touch what the user does

One round for each row, in this order. A round is: read the change notes, update, run the named checks, `BUILD`, `:app:assembleRelease`, try it on the phone, commit. Do not begin the next before the owner has used the app for a day.

| Round | Part | Try on the phone |
|---|---|---|
| 1 | OkHttp | Dictionary online, a classic book download, a cloud voice, no network, a slow network |
| 2 | WorkManager | Import of three files, dictionary download, automatic backup, note reminder, restart of the phone in between |
| 3 | lifecycle, core, appcompat | Rotation, leaving and coming back while reading, permission questions, every widget |
| 4 | media3 | Lock screen and headset buttons, audio focus with a call and with another player, saved audio, sleep timer, one hour of reading |
| 5 | Glance | Every widget placed again and updated |
| 6 | PDF viewer (beta) | Highlight, selection, zoom, page effects, a 300-page PDF. Keep alpha18 if anything is worse |

- [ ] Rounds 1 to 6, each with its own commit: `Update <part>`.

### Task 7: The build tools and Compose

The same round, in this order, because each needs the one before it:

| Round | Part | Extra check |
|---|---|---|
| 1 | Android build plugin and Gradle together | The wrapper's SHA-256 is changed to the published one; build time; app size |
| 2 | Kotlin, with its Compose compiler | No new warnings that name our code; the whole unit test set once |
| 3 | Compose | The owner's own list of screens: Read page, Library, Listen, Settings, Notes, in light, dark and Neumorphic; scrolling of a long page; the page curl; TalkBack |

- [ ] Rounds 1 to 3, each with its own commit. A visible change that was not wanted is shown to the owner before going on.
- [ ] **Record** in `progress.md` what was updated, what was held back and why.

## Left out on purpose

- An offline Wiktionary: Vern would have to build and host its own pack.
- PDFBox-Android's replacement: it is the newest there is. If a fault in it cannot be worked around, that is its own discussion.
- The desktop app's libraries.
