# Reading Aloud Without the Decoration: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every voice reads words and meaningful signs only, in every book already in the library, without changing the text on the page.

**Architecture:** One new object, `SpeechDecoration`, cleans the text at the start of `ReadingSymbols.expand`, where edits may change its length and `SpokenText` keeps the link to the page. `SpeechSanitizer` then swaps its list of silenced symbols for a list of allowed ones, still one character for one character. `SpeechPlan.split` skips anything without a letter or digit for every voice.

**Tech Stack:** Kotlin, JUnit 4. No new library, no screen change, no stored data change.

**Spec:** `docs/original-view-and-extraction-design.md`, section 6 (step 1 of section 10)

## Global Constraints

- The page still shows everything. Only the spoken text changes, and every spoken character keeps its place in the source.
- The owner's pronunciation rules run first and win.
- Everything runs offline, on Android 9 (API 28) and later.
- In regular expressions write `[\p{L}\p{N}_]`, never `\w` or `\b`. Android and the PC tests treat those two differently.
- Run only the test classes a step names, one Gradle build at a time. In the steps, `T A B` means:
  ```bash
  JAVA_HOME="C:\Program Files\Android\Android Studio1\jbr" ./gradlew "-Dorg.gradle.jvmargs=-Xmx3g -XX:+UseSerialGC -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --no-parallel --max-workers=2 :app:testDebugUnitTest --tests "com.veritas.reader.A" --tests "com.veritas.reader.B"
  ```
- `SPEECH` means these nine classes: `SpeechDecorationTest SpeechNumbersTest SpeechSanitizerTest ReadingSymbolsTest ReadingTextCleanupTest NeuralSpeechTextTest SpeechTextMappingTest SpeechPunctuationTest LiteraryReadingRegressionTest`.
- Commit by path, so the uncommitted desktop work stays out. No co-author line.

## Review Focus

1. A Portuguese or Spanish sentence that starts with the word "o": it must be read, not taken for a bullet. (Task 1)
2. A sentence in Hindi, Arabic or Chinese: vowel signs and joiners must survive the allowed list. (Task 2)
3. Web addresses, emails, `C++`, `R&D`, `and/or`, `km/h`: still read. (Task 2)
4. `Wait!!!`: still an exclamation, not silence. (Task 1)
5. The owner's own rule for a symbol, such as ★ → "star": still spoken. (Task 3)

---

### Task 1: Clean the decoration before the words are expanded

**Files:**
- Create: `app/src/main/java/com/veritas/reader/SpeechDecoration.kt`
- Modify: `app/src/main/java/com/veritas/reader/SpokenText.kt` (`ReadingSymbols.expand`, first line)
- Test: `app/src/test/java/com/veritas/reader/SpeechDecorationTest.kt`

**Interfaces:**
- Consumes: `SpokenText.replace(Regex) { … }`
- Produces: `internal object SpeechDecoration { fun clean(input: SpokenText, english: Boolean): SpokenText; fun isMathematical(text: String): Boolean }`

- [ ] **Step 1: Write the failing test**

```kotlin
class SpeechDecorationTest {
    private fun said(source: String, english: Boolean = true) =
        ReadingSymbols.prepare(source, english).text.replace(Regex("\\s+"), " ").trim()
    private fun check(vararg cases: Pair<String, String>) = cases.forEach { (source, speech) -> assertEquals(source, speech, said(source)) }

    @Test fun repeatedMarksAreSilent() = check(
        "~~~~~~ Chapter One ~~~~~~" to "Chapter One", "====================" to "",
        "<<< Introduction >>>" to "Introduction", "/// Overview \\\\\\" to "Overview",
        "^^^^ Look here" to "Look here", "> A quoted line." to "A quoted line.", "* * *" to "", "`a cat`" to "a cat", "Wait!!!" to "Wait!", "What???" to "What?")

    @Test fun bulletsAtTheStartOfALineAreSilent() {
        check("o First sub point" to "First sub point", "§ Next sub point" to "Next sub point",
            "¶ Paragraph mark" to "Paragraph mark", "See § 12 of the Act." to "See § 12 of the Act.")
        assertEquals("o primeiro capítulo", said("o primeiro capítulo", english = false))
    }

    @Test fun blanksAreReadInSentencesAndSilentOnForms() = check(
        "The capital is ____." to "The capital is blank.", "____ is the capital of Ghana." to "blank is the capital of Ghana.",
        "The capital of Ghana is ______" to "The capital of Ghana is blank",
        "Name: ______________ Date: ____/____/____" to "Name: Date:", "Signature ______ Date ______" to "Signature, Date")

    @Test fun arrowsBetweenWordsArePauses() = check(
        "A => B" to "A, B", "Heat -> Pump" to "Heat, Pump", "→ Heat → Pump → Bottle" to "Heat, Pump, Bottle",
        "Done. → Next step" to "Done. Next step")

    @Test fun arrowsInMathsKeepTheirMeaning() =
        assertTrue(said("As x → 0, y = 2").contains("goes to"))

    @Test fun styledLettersAreReadAsLetters() = check(
        "\uD835\uDC01\uD835\uDC28\uD835\uDC25\uD835\uDC1D text" to "Bold text", "ⓥⓔⓡⓝ" to "vern", "① First ② Second" to "1 First 2 Second")

    @Test fun theLinkToThePageSurvives() {
        val source = "~~~~ Heat => Pump"
        val spoken = ReadingSymbols.prepare(source)
        assertEquals(source.indexOf("Pump"), spoken.sourceOffset(spoken.text.indexOf("Pump")))
    }
}
```

- [ ] **Step 2: Run it and see it fail.** `T SpeechDecorationTest`. Expected: FAIL, for example `expected:<A[, B]> but was:<A[ equals greater than B]>`.

- [ ] **Step 3: Implement `SpeechDecoration.clean` and call it** as the first edit in `ReadingSymbols.expand`, before the `if (!english)` return. In this order:

  1. *Styled letters:* code points U+1D400–1D7FF, U+2460–24FF, U+1F110–1F169 and U+FF21–FF5A become their NFKC form.
  2. *Line-start bullets:* `§`, `¶`, `»` followed by a space, in every language. A lone `o` followed by a space only when `english`.
  3. *Blanks* (two or more `_`, and date blanks joined by `/` as one blank). Say "blank" only when `english`, the blank does not follow a colon and does not touch `/`, and the word before it starts with a small letter, or the word after it does, or `.`, `,`, `?` or `!` follows. Otherwise it is a silent mark (rule 6).
  4. *Runs* of three or more of one mark: `!` and `?` shrink to one; every other mark is a silent mark. Leave runs of `.`, `…`, `*`, `#`, `|`, `-`, `–`, `—` and the backtick to the existing rules.
  5. *Arrows* typed as `=>`, `->`, `-->`, `<->`, and U+2190–21FF. The Unicode arrows stay when `isMathematical(text)`, checked after the typed arrows are gone.
  6. *A silent mark*, with the spaces around it, becomes `, ` when the nearest visible characters on both sides are letters or digits, otherwise one space.

  Move the existing `mathematical` test out of `expand` into `isMathematical`, so there is one copy.

- [ ] **Step 4: Run** `T SPEECH`. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/veritas/reader/SpeechDecoration.kt app/src/main/java/com/veritas/reader/SpokenText.kt app/src/test/java/com/veritas/reader/SpeechDecorationTest.kt
git commit -m "Read words without the dividers, blanks and arrows around them"
```

### Task 2: Say only what is on the allowed list

**Files:**
- Modify: `app/src/main/java/com/veritas/reader/SpeechDecoration.kt`
- Modify: `app/src/main/java/com/veritas/reader/ReliabilityLogic.kt` (`SpeechSanitizer.forSpeech`; delete `extraSilentGlyphs` and `isSilent`)
- Test: `SpeechDecorationTest.kt`, `NeuralSpeechTextTest.kt`

**Interfaces:**
- Produces: `SpeechDecoration.isSpoken(text: String, index: Int): Boolean`, for one UTF-16 position in its context

- [ ] **Step 1: Write the failing tests** in `SpeechDecorationTest`

```kotlin
    @Test fun symbolsAndIconsAreSilent() = check(
        "\uF0B7 Wingdings bullet" to "Wingdings bullet", "☑ Done and ☐ not done" to "Done and not done",
        "⚠ Warning: hot surface" to "Warning: hot surface", "⬤ Item" to "Item", "\uFFFD Broken glyph" to "Broken glyph",
        "\uD83D\uDE80 Launch day \uD83C\uDF89\uD83C\uDF89" to "Launch day", "I ❤\uFE0F Ghana" to "I Ghana",
        "† Corresponding author" to "Corresponding author", "Smith‡ and Jones*" to "Smith and Jones", "© 2026 Vern™ ®" to "2026 Vern")

    @Test fun signsWithAMeaningAreKept() {
        for (source in listOf("Dr. Smith said: \"It works!\" (12.5% up).", "kofi@example.com", "https://example.com/a/b",
            "and/or", "km/h", "C++", "3 > 2", "½ cup", "¿Qué tal?", "Read [sic] and {this}."))
            assertEquals(source, SpeechSanitizer.forSpeech(source))
    }

    @Test fun otherScriptsKeepTheirSigns() {
        for (source in listOf("हिन्दी में पढ़ें।", "اقرأ الكتاب، ثم توقف.", "这是一本书。", "ก่อนอ่าน", "Cafe\u0301"))
            assertEquals(source.filter(Char::isLetterOrDigit), SpeechSanitizer.forSpeech(source).filter(Char::isLetterOrDigit))
        assertEquals("हिन्दी में पढ़ें।", SpeechSanitizer.forSpeech("हिन्दी में पढ़ें।"))
    }
```

  In `NeuralSpeechTextTest.finalPreparationMapsComposedAccentsAndDeletedCharacters` the smiley is now silent by the owner's decision: expect `"Café cooperate next."` and take "😀" out of the word loop.

- [ ] **Step 2: Run** `T SpeechDecorationTest NeuralSpeechTextTest`. Expected: FAIL on the symbols and the smiley.

- [ ] **Step 3: Implement `isSpoken` and use it** where `isSilent(char)` was. A position that is not spoken becomes one space, so the length stays the same. Text inside `ReadingTextCleanup.codeRanges` stays as it is today.

| Kind of character | Rule |
|---|---|
| Letters, digits, other numbers (½), accents and vowel signs, spaces | Spoken; the emoji style marks U+FE0E, U+FE0F and U+20E3 are not |
| `. , ; : ! ? ' " ( ) [ ] { }`, dashes, quotes, `…`, `¿ ¡` | Spoken |
| Punctuation of other scripts: Unicode punctuation outside U+0000–00FF and U+2010–205E, such as `। 。 ،` | Spoken. The two blocks are left out because • † ‡ ‼ also count as punctuation in Unicode |
| Web addresses (the `addresses` pattern in `NeuralSpeechText`, made `internal`) | Kept whole |
| Currency signs, `% ‰ ° & @` | Spoken |
| `= < > / ^ * ~` and other maths signs | Spoken when a letter, digit or bracket stands on both sides, ignoring spaces |
| `+ - − ± ~ √ ≈ ≤ ≥` | Also spoken directly before a digit; `+` also right after a letter, digit or another such `+` |
| `§` | Spoken only before a digit |
| `\` | Spoken only when a visible character follows it directly |
| `_` between letters or digits | Silent: "bag_name" is read "bag name" |
| Joiners U+200C, U+200D and `·` | Kept between letters, silent elsewhere |
| Everything else (symbols, private use, broken characters, `# \| † ‡ ¶ © ™ ®`) | Silent |

- [ ] **Step 4: Run** `T SPEECH`. Expected: PASS. No other existing expectation may change; if one does, stop and show it to the owner.

- [ ] **Step 5: Commit** the two source files and two test files: `git commit -m "Voices read words and meaningful signs only"`

### Task 3: Powers, footnote numbers and empty lines

**Files:**
- Modify: `app/src/main/java/com/veritas/reader/SpokenText.kt` (the superscript rule in `expand`), `SpeechDecoration.kt`, `SpeechPlan.kt` (`split`)
- Test: `SpeechDecorationTest.kt`, `SpeechTextMappingTest.kt`

**Interfaces:**
- Consumes: `NeuralSpeechText.isSpeakable(text: String): Boolean`, `ReadingSymbols.hasExponentBase` (make it `internal`)

- [ ] **Step 1: Write the failing tests**

```kotlin
    @Test fun powersKeepTheirMinusSign() = check(
        "10⁻³ volts" to "10 to the power of minus 3 volts", "1.5 × 10⁸ CFU" to "1.5 times 10 to the power of 8 CFU")

    @Test fun footnoteNumbersAreSilentInEveryLanguage() {
        check("The result¹ was useful." to "The result was useful.", "See the note.²" to "See the note.")
        assertEquals("Le résultat est utile.", said("Le résultat¹² est utile.", english = false))
        assertEquals("(a+b)²", said("(a+b)²", english = false))
    }

    @Test fun aLineWithoutWordsIsSkippedForEveryVoice() {
        for (engine in listOf("", VoiceManager.VERITAS_LITE, VoiceManager.KITTEN)) for (line in listOf("====", "♦ ♦ ♦", "\uF0B7", "?")) {
            val segment = SpeechPlan.segment("book", "1", 0, line, VoiceSettings(enginePackage = engine, localeTag = "en-GB"),
                NarrationSettings(), 1f, 1f, emptyList())
            assertEquals("$engine $line", 0, SpeechPlan.split(segment).size)
        }
    }

    @Test fun theOwnersRuleForASymbolWins() {
        val rules = PronunciationRulesEngine.compile(listOf(PronunciationRule("star", "★", "star")))
        assertEquals("Rated star", SpokenText.identity("Rated ★").applyRules(rules).sanitize().text.trim())
    }
```

  In `SpeechTextMappingTest.proseFootnoteMarkersAreNotInventedExponents` replace `assertTrue(prose.contains("result¹"))` with `assertFalse(prose.contains("¹"))`.

- [ ] **Step 2: Run** `T SpeechDecorationTest SpeechTextMappingTest`. Expected: FAIL on the first three tests. The owner's-rule test may already pass; it guards the order.

- [ ] **Step 3: Implement.**
  - The superscript rule matches `⁻?[⁰¹²³⁴⁵⁶⁷⁸⁹]+` and says "minus" before the number. ² and ³ stay "squared" and "cubed" without a minus.
  - `SpeechDecoration.clean` drops a run of raised digits that has no exponent base and follows a word of two or more letters or one of `. , ; : ! ? " ” ’`. After `)` it stays.
  - `split`: `audible` is `NeuralSpeechText.isSpeakable(part.text)` for every family. `PlaybackService` already moves on when a sentence gives no parts.

- [ ] **Step 4: Run** `T SPEECH`, then `T SpeechDeliveryTest SpeechPartBoundariesTest SpeechPartSequenceTest`. Expected: PASS.

- [ ] **Step 5: Commit** the changed files: `git commit -m "Say minus in powers, skip footnote numbers and lines without words"`

### Task 4: Hear it on the phone

**Files:** Modify: `progress.md`

- [ ] **Step 1: Build** `:app:assembleDebug -PdebugApplicationIdSuffix=.checks` with the same settings as `T`. Expected: `BUILD SUCCESSFUL`. Install it on the Galaxy A17 beside the released app.
- [ ] **Step 2: Make a text file** in the scratchpad with the lines from this plan's tests and import it. Listen with the phone's voice, Vern Lite and Kitten. Check that no symbol is named, that the pauses sound natural, and that the highlight stays on the spoken sentence, including across the skipped lines.
- [ ] **Step 3: Open a book already in the library** and read one page that has bullets. Its notes and place must not have moved.
- [ ] **Step 4: Record** in `progress.md` the commands run, what was heard for each voice, and what was not checked. Commit: `git commit -m "Record the speaking rules check" -- progress.md`
