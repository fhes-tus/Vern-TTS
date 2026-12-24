package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Short pieces of the 2026 edition's own files. */
class WordNetJsonTest {
    private fun entry(json: String, pos: String) = WordNetJson.entries(json).filter { it.pos == pos }

    @Test
    fun theMeaningsKeepTheirOrder() {
        val abandon = """{"abandon": {"n": {"sense": [{"id": "abandon%1:07:00::", "synset": "04892593-n"}, {"id": "abandon%1:12:00::", "synset": "07496363-n"}]},
            "v": {"sense": [{"id": "abandon%2:40:00::", "subcat": ["vtaa"], "synset": "02232813-v"}, {"synset": "02232523-v"}, {"synset": "02080923-v"}, {"synset": "00614907-v"}, {"synset": "00615748-v"}]}}}"""
        assertEquals(listOf("02232813-v", "02232523-v", "02080923-v", "00614907-v", "00615748-v"), entry(abandon, "v").single().synsets)
        assertEquals(2, entry(abandon, "n").single().synsets.size)
    }

    @Test
    fun wordsSaidInTwoWaysStayApart() {
        val lead = """{"lead": {"n-2": {"pronunciation": [{"value": "lɛd"}], "sense": [{"synset": "14667452-n"}]}, "n-1": {"pronunciation": [{"value": "liːd", "variety": "GB"}], "sense": [{"synset": "05164526-n"}]}}}"""
        val nouns = entry(lead, "n")
        assertEquals(listOf(1, 2), nouns.map { it.homograph })
        assertEquals(listOf(Said("liːd", "GB")), nouns[0].said)
        assertEquals(listOf(Said("lɛd", null)), nouns[1].said)
    }

    @Test
    fun formsAreKeptAndAnEntryWithoutAMeaningIsLeftOut() {
        val child = """{"child": {"n": {"form": ["children"], "sense": [{"synset": "09937051-n"}]}, "v": {"sense": []}}}"""
        assertEquals(listOf("children"), WordNetJson.entries(child).single().forms)
        assertEquals(0, WordNetJson.entries(child).single().homograph)
    }

    @Test
    fun theSmallSpellingComesBeforeTheOneWithACapital() {
        val he = """{"He": {"n": {"sense": [{"synset": "14658024-n"}]}}, "he": {"n": {"sense": [{"synset": "06841817-n"}]}}}"""
        assertEquals(listOf("he" to 0, "He" to 10), WordNetJson.entries(he).map { it.lemma to it.homograph })
    }

    @Test
    fun aMeaningHasItsDefinitionsAndExamples() {
        val some = """{"01760804-s": {"definition": ["filled with fear"], "example": ["he was afraid"], "members": ["afraid", "in fear"], "partOfSpeech": "s"},
            "00009065-a": {"definition": ["sparing in consumption", "careful with drink"], "example": [{"source": "John Galsworthy", "text": "the pleasures of the table"}, "a second"], "members": ["abstemious"], "partOfSpeech": "a"}}"""
        val (afraid, abstemious) = WordNetJson.synsets(some).sortedByDescending { it.id }
        assertEquals("a", afraid.pos)
        assertEquals(1760804L, WordNetJson.offset(afraid.id))
        assertEquals(listOf("afraid", "in fear"), afraid.words)
        assertEquals("sparing in consumption; careful with drink", abstemious.definition)
        assertEquals(listOf("the pleasures of the table", "a second"), abstemious.examples)
    }

    @Test
    fun aBrokenFileIsRefused() {
        for (broken in listOf("not json", """{"a": {"x": {"sense": [{"synset": "1-n"}]}}}""", """{"a": {"n": {"sense": [{}]}}}"""))
            assertTrue(broken, runCatching { WordNetJson.entries(broken) }.isFailure)
        for (broken in listOf("{", """{"00000001-n": {"members": ["a"]}}""", """{"00000001-n": {"definition": ["x"]}}""", """{"00000001-q": {"definition": ["x"], "members": ["a"]}}"""))
            assertTrue(broken, runCatching { WordNetJson.synsets(broken) }.isFailure)
        assertTrue(runCatching { WordNetJson.offset("-5-n") }.isFailure)
    }

    @Test
    fun theNewestInstalledPackIsUsed() {
        assertEquals(EnglishDictionaryPack.PREVIOUS, EnglishDictionaryPack.installed(setOf("oewn-2025.sqlite")))
        assertEquals(EnglishDictionaryPack.CURRENT, EnglishDictionaryPack.installed(setOf("oewn-2025.sqlite", "oewn-2026.sqlite", "staging-1")))
        assertNull(EnglishDictionaryPack.installed(emptySet()))
    }

    @Test
    fun aWordWithVeryManyMeaningsKeepsSomeOfEveryKind() {
        fun senses(kind: String, count: Int) = List(count) { DictionarySense(kind, "$kind $it", emptyList(), emptyList()) }
        assertEquals("nothing is lost from a normal word", 20, WordNetDictionary.fair(senses("noun", 12) + senses("verb", 8)) { it.partOfSpeech }.size)
        val many = WordNetDictionary.fair(senses("noun", 30) + senses("verb", 40) + senses("adverb", 2)) { it.partOfSpeech }
        assertEquals(mapOf("noun" to 11, "verb" to 11, "adverb" to 2), many.groupingBy { it.partOfSpeech }.eachCount())
        assertEquals("in the order of the dictionary", listOf("noun 0", "noun 1"), many.take(2).map { it.definition })
    }
}
