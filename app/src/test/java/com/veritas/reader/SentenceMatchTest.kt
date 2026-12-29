package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceMatchTest {
    private fun words(n: Int) = "Sentence number $n speaks of rain in the ${n * 7}th field."

    @Test fun repairedSentencesAreFound() {
        val old = listOf("The tempₐmbient value was 108 units.", "O nce upon a time.", "Next.", "Slide 4", "Next.")
        val new = listOf("Contents", "The temp_ambient value was 10⁸ units.", "Once upon a time.", "Next.", "A new line here.", "Next.")
        val places = SentenceMatch.place(old, new)
        assertEquals(listOf(1, 2, 3, 5), listOf(0, 1, 2, 4).map { places[it].index })
        assertTrue(places[0].sure); assertFalse(places[3].sure)
    }

    @Test fun aSentenceJoinedAcrossPagesIsFound() {
        val places = SentenceMatch.place(listOf(words(1), "They were the ones with the best initial", "ideas but the ones who changed.", words(2)),
            listOf(words(1), "They were the ones with the best initial ideas but the ones who changed.", words(2)))
        assertEquals(listOf(0, 1, 1, 2), places.map { it.index }); assertTrue(places.all { it.sure })
    }

    @Test fun aHeadingThatSwallowedAParagraphIsFound() {
        val places = SentenceMatch.place(listOf(words(1), "RAINFALL The rain fell on the maize for weeks It never stopped until June"),
            listOf(words(1), "RAINFALL", "The rain fell on the maize for weeks.", "It never stopped until June."))
        assertEquals(PlacedSentence(1, true), places[1])
    }

    @Test fun slidesReadInAnotherOrderKeepTheirNotes() {
        val old = (1..12).map(::words)
        assertEquals(old.indices.map { PlacedSentence((it + 6) % 12, true) }, SentenceMatch.place(old, old.drop(6) + old.take(6)))
    }

    @Test fun picturesDoNotStandInTheWay() {
        val places = SentenceMatch.place(listOf("[[VERITAS_IMAGE:0]] The rain fell on the maize.", "Short one."), listOf("[[VERITAS_IMAGE:0]]", "The rain fell on the maize.", "[[VERITAS_IMAGE:1]]", "Short one."))
        assertEquals(PlacedSentence(1, true), places[0]); assertEquals(3, places[1].index)
    }

    @Test fun nothingAtAllIsFoundSafely() {
        assertEquals(emptyList<PlacedSentence>(), SentenceMatch.place(emptyList(), listOf("a")))
        assertEquals(listOf(PlacedSentence(0, false)), SentenceMatch.place(listOf("a"), emptyList()))
    }

    @Test(timeout = 5_000) fun aLongBookIsMatchedQuickly() {
        val old = (0 until 20_000).map { words(it) }
        val new = old.mapIndexed { index, line -> if (index % 3 == 0) line.replace("rain", "heavy rain") else line }
        val places = SentenceMatch.place(old, new)
        assertEquals(old.indices.toList(), places.map { it.index })
    }
}
