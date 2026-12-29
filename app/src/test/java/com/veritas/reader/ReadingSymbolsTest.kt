package com.veritas.reader

import org.junit.Assert.*
import org.junit.Test

class ReadingSymbolsTest {
    @Test fun moneyUsesCurrencyAndFractionalUnitNames() {
        val expected = mapOf(
            "\$59" to "59 dollars", "\$1" to "1 dollar", "\$1.25" to "1 dollar and 25 cents",
            "£1,234.01" to "1234 pounds and 1 penny", "£0.50" to "50 pence",
            "1.234,56 €" to "1234 euros and 56 cents", "€1" to "1 euro",
            "₵12.05" to "12 cedis and 5 pesewas", "GH₵1" to "1 cedi",
            "GHS 60" to "60 cedis", "1 500 F CFA" to "1500 CFA francs",
            "XOF 1" to "1 CFA franc", "250 XAF" to "250 CFA francs"
        )
        for ((source, speech) in expected) assertEquals(source, speech, ReadingSymbols.prepare(source).text)
    }

    @Test fun narrationPlansReadMoneyAmpersandsAndPercentFromBookText() {
        val imported = MathText.beautify("R&D paid \$59 or £7 & saved 12.5%.")
        val sentence = ReaderTextIndex.build(imported, 1).sentences.single()
        for (voice in listOf(
            VoiceSettings(localeTag = "en-GB"),
            VoiceSettings(enginePackage = VoiceManager.KITTEN, voiceName = "kitten_0", localeTag = "en-US")
        )) {
            val speech = SpeechPlan.segment("book", "1", 0, sentence.text, voice,
                NarrationSettings(), 1f, 1f, emptyList()).spoken
            // Vern's voices get numbers in words, the phone's voice in digits.
            assertEquals(if (voice.voiceName == "kitten_0") "R and D paid fifty-nine dollars or seven pounds and saved twelve point five percent."
                else "R and D paid 59 dollars or 7 pounds and saved 12.5 percent.", speech.text)
            assertEquals(imported.indexOf("saved"), speech.sourceOffset(speech.text.indexOf("saved")))
        }
    }

    @org.junit.Test fun bibleRangesAllowSpacesAroundTheDash() {
        for (range in listOf("2-3", "2 -3", "2- 3", "2 - 3", "2–3", "2−3", "2‑3", "2\u202f—\u200b3")) {
            org.junit.Assert.assertEquals("John 4 verse 2 to 3", ReadingSymbols.prepare("John 4:$range").text)
        }
        org.junit.Assert.assertEquals("verse 2 to 3", ReadingSymbols.prepare("verse 2 - 3").text)
        org.junit.Assert.assertEquals("John 4 verse 2 to 3", ReadingSymbols.prepare("<u>John 4:2-3</u>").text)
        org.junit.Assert.assertEquals("2 minus 3", ReadingSymbols.prepare("2 - 3").text)
        assertEquals("Matthew 3 verse 4 to 5", ReadingSymbols.prepare("Matthew 3 : 4 − 5").text)
        assertEquals("First Corinthians 2 verse 3 to 5", ReadingSymbols.prepare("1\u00A0Cor. 2:3-5").text)
        assertEquals("Song of Solomon 2 verse 3 to 5", ReadingSymbols.prepare("Song of Solomon 2:3-5").text)
    }

    @Test fun readerCitationReachesKittenAndAndroidAsAVerseRange() {
        for ((engine, voiceName, tag) in listOf(
            Triple(VoiceManager.KITTEN, "kitten_0", "fr-FR"),
            Triple("", "", "en-US")
        )) {
            val voice = VoiceSettings(enginePackage = engine, voiceName = voiceName, localeTag = tag)
            for (citation in listOf("Matthew 3:4-5", "Matthew 3:4 -5", "Matthew 3:4- 5", "Matthew 3:4 - 5",
                "Matthew 3 : 4\u202f—\u200b5", "Matthew 3 verse 4-5")) {
                val savedText = "Read $citation. Then calculate 4 - 5."
                val spoken = ReaderTextIndex.build(savedText, 1).sentences.map { sentence ->
                    SpeechPlan.segment("test", "1", sentence.index, sentence.text, voice,
                        NarrationSettings(), 1f, 1f, emptyList()).spoken.text
                }.joinToString(" ")
                assertTrue("Unexpected speech for $citation: $spoken", spoken.contains(if (voiceName.isEmpty()) "Matthew 3 verse 4 to 5" else "Matthew three verse four to five"))
                assertTrue("Subtraction must still be spoken as subtraction: $spoken", spoken.contains(if (voiceName.isEmpty()) "4 minus 5" else "four minus five"))
            }
        }
    }
    @Test fun mathematicalSymbolsAreSpokenAndFollowingOffsetsStayAligned() {
        val source = "If α ≤ 3, x² + β = 9. Continue reading."
        val spoken = ReadingSymbols.prepare(source)
        assertTrue(spoken.text.contains("alpha"))
        assertTrue(spoken.text.contains("less than or equal to"))
        assertTrue(spoken.text.contains("squared"))
        assertTrue(spoken.text.contains("equals"))
        assertEquals(source.indexOf('≤'), spoken.sourceOffset(spoken.text.indexOf("less than")))
        assertEquals(source.indexOf("Continue"), spoken.sourceOffset(spoken.text.indexOf("Continue")))
        assertEquals(source.length, spoken.sourceOffset(spoken.text.length))
    }
    @Test fun romanNumeralsRequireContextAndCanonicalSyntax() {
        assertEquals("I mix CIVIL words. Chapter 14, Part 4, Henry the 8th.", ReadingSymbols.prepare("I mix CIVIL words. Chapter XIV, Part IV, Henry VIII.").text)
        assertEquals("Chapter IIII", ReadingSymbols.prepare("Chapter IIII").text)
        assertNull(ReadingSymbols.romanValue("IC"))
    }
    @Test fun anIAfterAChapterWordIsTheNumeralOnlyWhereItCanBe() {
        for ((source, expected) in listOf("The book I read was long." to null, "It is the part I liked." to null, "Every chapter I wrote is here." to null,
            "Book I gave him" to null, "I met George I think." to null, "See Section C of the form." to null, "the book I'd read" to null,
            "Chapter I" to "Chapter 1", "CHAPTER I." to "CHAPTER 1.", "Part I of the plan" to "Part 1 of the plan", "Chapter I The Beginning" to "Chapter 1 The Beginning",
            "World War I veterans" to "World War 1 veterans", "chapter iv" to "chapter 4", "Charles I of England" to "Charles the 1st of England",
            "King George I was old." to "King George the 1st was old.", "Pope Paul VI spoke." to "Pope Paul the 6th spoke."))
            assertEquals(expected ?: source, ReadingSymbols.prepare(source).text)
    }
    @Test fun aCloseRangeIsNoSubtraction() {
        assertEquals("Take 2 to 3 tablets.", ReadingSymbols.prepare("Take 2-3 tablets.").text)
        assertEquals("9 minus 4 equals 5", ReadingSymbols.prepare("9-4=5").text.replace(Regex(" +"), " "))
    }
    @Test fun moneyInMillionsKeepsItsScale() {
        for ((source, expected) in listOf("It cost \$5 million." to "It cost 5 million dollars.", "GHS 2.5k" to "2.5 thousand cedis",
            "€3bn" to "3 billion euros", "2.5 million USD" to "2.5 million dollars", "£5 more" to "5 pounds more"))
            assertEquals(expected, ReadingSymbols.prepare(source).text)
    }
    @Test fun mayAndMarchAreMonthsOnlyWithACapital() {
        assertEquals("At least 5 may apply, and may 3 of them march 5 miles.", ReadingSymbols.prepare("At least 5 may apply, and may 3 of them march 5 miles.").text)
        assertEquals("On May 5 and May 5 we met.", ReadingSymbols.prepare("On 5 May and 5th of may we met.").text)
    }
    @Test fun datesRangesAndArithmeticAreDistinguished() {
        assertTrue(ReadingSymbols.prepare("On 2026-10-01.").text.contains("October 1, 2026"))
        assertEquals("Pages 10 to 12.", ReadingSymbols.prepare("Pages 10-12.").text)
        assertEquals("1930 to 1940", ReadingSymbols.prepare("1930-1940").text)
        assertEquals("5 minus 2", ReadingSymbols.prepare("5 - 2").text)
        assertEquals("Temperature minus 4", ReadingSymbols.prepare("Temperature -4").text)
        assertEquals("A well-known name on February 1, 2026.", ReadingSymbols.prepare("A well-known name on 01/02/2026.").text)
        assertEquals("2026-13-35", ReadingSymbols.prepare("2026-13-35").text) // invalid ISO dates stay intact
    }
    @Test fun chemistryRequiresAFormulaOrExplicitChemicalContext() {
        assertEquals("He met us. I am IN the USA.", ReadingSymbols.prepare("He met us. I am IN the USA.").text)
        assertEquals("hydrogen 2 oxygen and sodium chlorine", ReadingSymbols.prepare("H₂O and NaCl").text)
        assertEquals("The element iron is present.", ReadingSymbols.prepare("The element Fe is present.").text)
        assertEquals("carbon oxygen 2", ReadingSymbols.prepare("CO2").text)
        for (words in listOf("Take vitamin B12 daily.", "Two PCs and a PS5.", "He saw UFOs.")) assertEquals(words, ReadingSymbols.prepare(words).text)
    }
    @Test fun ordinaryWordsBeforeNumbersAreNotBibleBooks() {
        for (words in listOf("The value is 3.5 today.", "I am 5:30 ready.", "Then he 4:12 left.", "a mark 3:16 here", "In Gen 3.5 it changed.")) {
            assertFalse(words, ReadingSymbols.prepare(words).text.contains("verse"))
        }
        assertEquals("Isaiah 53 verse 5", ReadingSymbols.prepare("Isa. 53:5").text)
        assertEquals("cats versus dogs", ReadingSymbols.prepare("cats vs. dogs").text)
    }
    @Test fun foreignProseIsNotExpandedIntoEnglishNames() {
        assertEquals("α ≤ 3", ReadingSymbols.prepare("α ≤ 3", english = false).text)
        assertEquals("Acta non verba.", ReadingSymbols.prepare("Acta non verba.").text)
        assertEquals("for example birds, that is animals, Smith and others", ReadingSymbols.prepare("e.g. birds, i.e. animals, Smith et al.").text)
    }
    @Test fun composedPronunciationReplacementsMapToOriginalText() {
        val raw = "Read Dr. β next."
        val mapped = SpokenText.identity(raw).replace(Regex("Dr\\.")) { "Doctor" }
        val spoken = ReadingSymbols.expand(mapped).sanitize()
        assertEquals(raw.indexOf("Dr."), spoken.sourceOffset(spoken.text.indexOf("Doctor")))
        assertEquals(raw.indexOf('β'), spoken.sourceOffset(spoken.text.indexOf("beta")))
        assertEquals(raw.indexOf("next"), spoken.sourceOffset(spoken.text.indexOf("next")))
    }
}
