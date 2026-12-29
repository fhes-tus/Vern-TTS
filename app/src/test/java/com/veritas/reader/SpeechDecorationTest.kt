package com.veritas.reader

import com.veritas.reader.tts.NeuralSpeechText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechDecorationTest {
    private fun said(source: String, english: Boolean = true) =
        ReadingSymbols.prepare(source, english).text.replace(Regex("\\s+"), " ").trim()

    private fun check(vararg cases: Pair<String, String>) =
        cases.forEach { (source, speech) -> assertEquals(source, speech, said(source)) }

    @Test fun repeatedMarksAreSilent() = check(
        "~~~~~~ Chapter One ~~~~~~" to "Chapter One", "====================" to "",
        "<<< Introduction >>>" to "Introduction", "/// Overview \\\\\\" to "Overview",
        "= = = Scene two = = =" to "Scene two", "^^^^ Look here" to "Look here",
        "> A quoted line." to "A quoted line.", "* * *" to "", "`a cat`" to "a cat",
        "Wait!!!" to "Wait!", "What???" to "What?")

    @Test fun bulletsAtTheStartOfALineAreSilent() {
        check("o First sub point" to "First sub point", "§ Next sub point" to "Next sub point",
            "¶ Paragraph mark" to "Paragraph mark", "See § 12 of the Act." to "See § 12 of the Act.")
        assertEquals("o primeiro capítulo", said("o primeiro capítulo", english = false))
    }

    @Test fun blanksAreReadInSentencesAndSilentOnForms() = check(
        "The capital is ____." to "The capital is blank.", "____ is the capital of Ghana." to "blank is the capital of Ghana.",
        "The capital of Ghana is ______" to "The capital of Ghana is blank",
        "Name: ______________ Date: ____/____/____" to "Name: Date:", "Signature ______ Date ______" to "Signature, Date",
        "A __bold__ word" to "A bold word")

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

    @Test fun symbolsAndIconsAreSilent() = check(
        "\uF0B7 Wingdings bullet" to "Wingdings bullet", "☑ Done and ☐ not done" to "Done and not done",
        "⚠ Warning: hot surface" to "Warning: hot surface", "⬤ Item" to "Item", "\uFFFD Broken glyph" to "Broken glyph",
        "\uD83D\uDE80 Launch day \uD83C\uDF89\uD83C\uDF89" to "Launch day", "I ❤\uFE0F Ghana" to "I Ghana",
        "† Corresponding author" to "Corresponding author", "Smith‡ and Jones*" to "Smith and Jones",
        "Price* without tax" to "Price without tax", "© 2026 Vern™ ®" to "2026 Vern",
        "| ☑ Done | ★ |" to "Done.")

    @Test fun signsWithAMeaningAreKept() {
        for (source in listOf("Dr. Smith said: \"It works!\" (12.5% up).", "kofi@example.com", "https://example.com/a_b/#c",
            "and/or", "km/h", "C++", "3 > 2", "x <= -3", "½ cup", "25 ℃", "¿Qué tal?", "Read [sic] and {this}.", "co\u00ADoperate"))
            assertEquals(source, SpeechSanitizer.forSpeech(source))
    }

    @Test fun otherScriptsKeepTheirSigns() {
        for (source in listOf("हिन्दी में पढ़ें।", "क्\u200Dष", "اقرأ الكتاب، ثم توقف.", "ก่อนอ่าน", "Cafe\u0301"))
            assertEquals(SpeechPunctuation.normalize(source), SpeechSanitizer.forSpeech(source))
        assertEquals("这是一本书.", SpeechSanitizer.forSpeech("这是一本书。"))
    }

    @Test fun powersKeepTheirMinusSign() = check(
        "10⁻³ volts" to "10 to the power of minus 3 volts", "1.5 × 10⁸ CFU" to "1.5 times 10 to the power of 8 CFU")

    @Test fun footnoteNumbersAreSilentInEveryLanguage() {
        check("The result¹ was useful." to "The result was useful.", "See the note.²" to "See the note.",
            "Both results¹,² agree." to "Both results agree.")
        assertEquals("Le résultat est utile.", said("Le résultat¹² est utile.", english = false))
        assertEquals("(a+b)²", said("(a+b)²", english = false))
        assertEquals("sin² x, 5 µm²", said("sin² x, 5 µm²", english = false))
    }

    @Test fun aLineWithoutWordsIsSkippedForEveryVoice() {
        for (engine in listOf("", VoiceManager.VERITAS_LITE, VoiceManager.KITTEN)) for (line in listOf("====", "♦ ♦ ♦", "\uF0B7", "?")) {
            val segment = SpeechPlan.segment("book", "1", 0, line, VoiceSettings(enginePackage = engine, localeTag = "en-GB"),
                NarrationSettings(), 1f, 1f, emptyList())
            assertEquals("$engine $line", 0, SpeechPlan.split(segment).size)
        }
    }

    @Test fun codeMarksDoNotReachAVoice() {
        val phone = SpeechPlan.segment("book", "1", 0, "Run `x = 1066` now.", VoiceSettings(localeTag = "fr-FR"),
            NarrationSettings(), 1f, 1f, emptyList())
        assertEquals("Run  x = 1066  now.", phone.spoken.text)
        assertEquals("Run x = 1066 now.", NeuralSpeechText.closed("Run `x = 1066` now."))
    }

    @Test fun theOwnersRuleForASymbolWins() {
        val rules = PronunciationRulesEngine.compile(listOf(PronunciationRule("star", "★", "star")))
        assertEquals("Rated star", SpokenText.identity("Rated ★").applyRules(rules).sanitize().text.trim())
    }
}
