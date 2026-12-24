package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PronunciationChoiceTest {
    private val house = listOf(Said("haʊs", null), Said("hoʊs", "CA"), Said("hʌʊs", "US"), Said("haʊs.gb", "GB"))

    @Test
    fun theCountryOfThePhoneDecides() {
        for (country in listOf("GH", "GB", "")) assertEquals(country, "/haʊs.gb/", PronunciationChoice.pick(house, country))
        assertEquals("/hʌʊs/", PronunciationChoice.pick(house, "US"))
        assertEquals("/hoʊs/", PronunciationChoice.pick(house, "CA"))
    }

    @Test
    fun withoutThatCountryTheGeneralOneThenTheFirst() {
        assertEquals("/haʊs/", PronunciationChoice.pick(house.take(2), "GH"))
        assertEquals("/a/", PronunciationChoice.pick(listOf(Said("a", "AU"), Said("b", "NZ")), "US"))
        assertNull(PronunciationChoice.pick(emptyList(), "GB"))
    }

    @Test
    fun oneStrokeOnEachSideWhateverTheFileHas() {
        for (written in listOf("haʊs", "/haʊs/", "[haʊs]", " /haʊs/ ")) assertEquals("/haʊs/", PronunciationChoice.pick(listOf(Said(written, null)), "GB"))
        assertNull(PronunciationChoice.pick(listOf(Said("//", null)), "GB"))
    }

    @Test
    fun theWordShowsWhatAllItsMeaningsShare() {
        fun sense(said: String?) = DictionarySense("noun", "x", emptyList(), emptyList(), said)
        val same = PronunciationChoice.entry("house", "house", listOf(sense("/haʊs/"), sense("/haʊs/")))
        assertEquals("/haʊs/", same.pronunciation)
        assertEquals(listOf(null, null), same.senses.map { it.pronunciation })
        val two = PronunciationChoice.entry("lead", "lead", listOf(sense("/liːd/"), sense("/lɛd/"), sense(null)))
        assertNull(two.pronunciation)
        assertEquals(listOf("/liːd/", "/lɛd/", null), two.senses.map { it.pronunciation })
        assertNull(PronunciationChoice.entry("word", "word", listOf(sense(null))).pronunciation)
    }
}
