package com.veritas.reader

import org.junit.Assert.*
import org.junit.Test

class WordNetDictionaryTest {
    @Test fun examplesRemainSeparateFromTheMeaningAndCurrentHeadword() {
        val sense = WordNetDictionary.sense("n", "an undertaking; \"a difficult affair\"; \"her own affair\"", listOf("affair", "matter"), "affair")
        assertEquals("an undertaking", sense.definition)
        assertEquals(listOf("a difficult affair", "her own affair"), sense.examples)
        assertEquals(listOf("matter"), sense.synonyms)
    }
    @Test fun normalizedKeysAndConservativeInflectionsAreBounded() {
        assertEquals("ice cream", WordNetDictionary.query(" ICE_CREAM "))
        assertEquals("don't", WordNetDictionary.query("don’t"))
        assertNull(WordNetDictionary.query("a".repeat(81)))
        assertNull(WordNetDictionary.query("a\u0000b"))
        assertTrue("bag" in WordNetDictionary.candidateForms("bags"))
        assertTrue("study" in WordNetDictionary.candidateForms("studies"))
        assertFalse("" in WordNetDictionary.candidateForms("s"))
    }
}
