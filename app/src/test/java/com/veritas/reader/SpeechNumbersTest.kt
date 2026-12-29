package com.veritas.reader

import com.veritas.reader.tts.NeuralSpeechText
import com.veritas.reader.tts.kittenSentenceGapMs
import com.veritas.reader.tts.spokenFrames
import com.veritas.reader.ui.screens.spokenEntry
import org.junit.Assert.*
import org.junit.Test

class SpeechNumbersTest {
    /** The whole path of a sentence read by a Vern voice. */
    private fun check(vararg cases: Pair<String, String>) {
        for ((source, expected) in cases) for (voice in listOf("kitten_0", "piper_en_us_ryan")) {
            val spoken = SpeechPlan.segment("book", "v1", 0, source, VoiceSettings(voiceName = voice, localeTag = "en-US"),
                NarrationSettings(), 1f, 1f, emptyList()).spoken.text
            assertEquals("$voice / $source", expected, spoken)
            assertEquals("$source, prepared again", expected, NeuralSpeechText.prepare(spoken))
        }
    }

    @Test fun yearsAreReadAsYearsWhereverTheyStand() = check(
        "He was born in 1990." to "He was born in nineteen ninety.",
        "It began in 1066." to "It began in ten sixty-six.",
        "They won in 1492, then left." to "They won in fourteen ninety-two, then left.",
        "It was built in 1905." to "It was built in nineteen oh five.",
        "The King (1066) won." to "The King (ten sixty-six) won.",
        "It ended in 2005." to "It ended in two thousand five.",
        "On 12 August 1990 he left." to "On twelfth of August, nineteen ninety he left.",
        "In 1200 BC it fell." to "In twelve hundred BC it fell.",
        "The year 1000 passed." to "The year one thousand passed.",
        "1984 was cold." to "nineteen eighty-four was cold.")

    @Test fun decadesAndPairsOfYears() = check(
        "the 1990s and the 2010s" to "the nineteen nineties and the twenty tens",
        "the 1900s" to "the nineteen hundreds",
        "In the ’90s he sang." to "In the nineties he sang.",
        "She is in her 40s." to "She is in her forties.",
        "from 1990-95" to "from nineteen ninety to ninety-five",
        "The 1990-95 plan" to "The nineteen ninety to ninety-five plan",
        "the 2023/2024 year" to "the twenty twenty-three, twenty twenty-four year")

    @Test fun amountsAreNotYears() = check(
        "There were 1984 people." to "There were one thousand nine hundred and eighty-four people.",
        "It cost $1990." to "It cost one thousand nine hundred and ninety dollars.",
        "Open page 1850." to "Open page one thousand eight hundred and fifty.",
        "He lifted 1250 kg." to "He lifted one thousand two hundred and fifty kg.",
        "about 1250" to "about one thousand two hundred and fifty")

    @Test fun otherNumbers() = check(
        "There were 12,500 seats and 3456 more." to "There were twelve thousand five hundred seats and three thousand four hundred and fifty-six more.",
        "1,000,000 stars" to "one million stars",
        "It rose 3.75 points." to "It rose three point seven five points.",
        "Call 0241990123." to "Call zero two four, one nine nine, zero one two, three.",
        "the 26th and 2nd" to "the twenty-sixth and second",
        "Use version 1.2.3 now." to "Use version one point two point three now.",
        "Add 1/2 cup and score 5/10." to "Add one half cup and score five over ten.",
        "an mp3 in 3D" to "an mp three in three D",
        "Zero is 0." to "Zero is zero.")

    @Test fun times() = check(
        "Come at 5:30 pm." to "Come at five thirty pm.",
        "Come at 7:00 a.m. today." to "Come at seven a.m. today.",
        "at 17:05 or 9:00" to "at seventeen oh five or nine o'clock",
        "a ratio of 3:1" to "a ratio of three to one",
        "John 3:16" to "John three verse sixteen")

    @Test fun addressesAndCodeKeepTheirDigits() {
        for (source in listOf("Try https://example.com/2024/a", "Run `x = 1066` now"))
            assertEquals(source, NeuralSpeechText.prepare(source))
    }

    @Test fun highlightsStayOnTheNumber() {
        val source = "Born in 1990, he left."
        val spoken = NeuralSpeechText.prepare(SpokenText.identity(source))
        assertEquals(source.indexOf("1990"), spoken.sourceOffset(spoken.text.indexOf("nineteen")))
        assertEquals(source.indexOf("left"), spoken.sourceOffset(spoken.text.indexOf("left")))
    }

    @Test fun everyTextGivenToAVoiceEndsInAPauseMark() {
        for ((source, expected) in listOf("house" to "house.", "He left.)" to "He left).", "(He left)" to "(He left).", "Is it?”" to "Is it”?",
            "First," to "First,", "Wait…" to "Wait…", "Chapter One " to "Chapter One.", "" to "")) {
            assertEquals(expected, NeuralSpeechText.closed(source))
            assertEquals(expected, NeuralSpeechText.closed(expected))
        }
        assertEquals("the old,", NeuralSpeechText.closed("the old", ','))
    }

    @Test fun litePausesAfterASentenceAndTimingIgnoresThePause() {
        assertEquals(600L, kittenSentenceGapMs("That was all.", 1f, 600L))
        assertEquals(150L, kittenSentenceGapMs("to the city,", 1f, 600L))
        assertEquals(2, spokenFrames(shortArrayOf(0, 5, 0, 0)))
        assertEquals(0, spokenFrames(shortArrayOf(0, 0)))
    }

    @Test fun aPartThatStopsInsideASentenceEndsWithAComma() {
        val text = "word ".repeat(60).trim() + "."
        val segment = SpeechPlan.segment("book", "v1", 0, text, VoiceSettings(voiceName = "kitten_0", localeTag = "en-US"),
            NarrationSettings(), 1f, 1f, emptyList())
        val parts = SpeechPlan.split(segment, 100).map { it.spoken.text }
        assertTrue(parts.toString(), parts.size > 1 && parts.dropLast(1).all { it.endsWith("word,") } && parts.last().endsWith("word."))
    }

    @Test fun theWholeDictionaryEntryIsRead() {
        val senses = listOf(DictionarySense("adjective", "lasting a short time", listOf("the ephemeral joys of childhood"), listOf("brief", "passing")),
            DictionarySense("adjective", "living one day", emptyList(), emptyList()), DictionarySense("noun", "a short-lived thing", emptyList(), emptyList()))
        assertEquals(listOf(-1 to "ephemeral",
            0 to "adjective. 1. lasting a short time. For example: the ephemeral joys of childhood. Similar words: brief, passing.",
            1 to "2. living one day.", 2 to "noun. 3. a short-lived thing."), spokenEntry("ephemeral", senses).map { it.index to it.value })
    }
}
