package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GrammarWordsTest {
    private val list = GrammarWords(File("src/main/assets/grammar_words.json").readText())
    private val pack = DictionaryEntry("who", "who", listOf(DictionarySense("noun", "a United Nations agency", emptyList(), emptyList())), "/h/")

    @Test
    fun everyWordHasShortMeaningsWithAnExample() {
        assertEquals(96, list.words.size)
        for (word in list.words) {
            val senses = list.lookup(word)!!.senses
            assertTrue(word, senses.size in 1..4)
            for (sense in senses) {
                assertTrue("$word: ${sense.definition}", sense.definition.length in 4..140 && !sense.definition.equals(word, true))
                assertTrue("$word: ${sense.examples}", Regex("(?<!\\p{L})$word(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(sense.examples.single()))
                assertTrue(sense.partOfSpeech in setOf("pronoun", "determiner", "conjunction", "preposition", "particle", "verb", "adverb"))
            }
        }
    }

    @Test
    fun aWordIsFoundAsItStandsInTheBook() {
        for (written in listOf("Whose", "“whose”", "whose,", " WHOSE ")) assertEquals(written, "whose", list.lookup(written)?.headword)
        assertEquals("who", list.lookup("who's")?.headword)
        assertEquals("they", list.lookup("They’re")?.headword)
        assertEquals("i", list.lookup("I'm")?.headword)
        assertNull(list.lookup("lighthouse"))
        assertNull(list.lookup("'s"))
    }

    @Test
    fun thePackAddsToTheListButDoesNotStandBeforeIt() {
        val both = list.with(pack, "who's")!!
        assertEquals(listOf("pronoun", "pronoun", "noun"), both.senses.map { it.partOfSpeech })
        assertNull("the pack's sound belongs to its own meaning", both.pronunciation)
        assertEquals("/h/", both.senses.last().pronunciation)
        assertEquals("a guessed base form", listOf("determiner"), list.with(pack.copy(headword = "our"), "our")!!.senses.map { it.partOfSpeech }.distinct().take(1))
        assertEquals(pack, list.with(pack, "lighthouse"))
        assertNull(list.with(null, "lighthouse"))
        assertEquals("whom", list.with(null, "whom")!!.headword)
    }
}
