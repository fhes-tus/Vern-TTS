package com.veritas.reader

import java.text.Normalizer
import java.util.Locale

/** One edition of the offline dictionary, with the archive it is built from. */
internal data class DictionaryPack(val id: String, val edition: String, val version: Int, val url: String, val sha256: String, val downloadBytes: Long) {
    val file get() = "$id.sqlite"
}

internal object EnglishDictionaryPack {
    val CURRENT = DictionaryPack("oewn-2026", "2026", 2,
        "https://github.com/globalwordnet/english-wordnet/releases/download/2026-edition/english-wordnet-2026-json.zip",
        "126d271824ccfb57a991bbdfdf4d73b2662bda54b461a010b1aed83eb2a04597", 9_392_609L)
    /** Still read where it is installed, no longer installed. */
    val PREVIOUS = DictionaryPack("oewn-2025", "2025", 1, "https://en-word.net/static/english-wordnet-2025.zip",
        "38b16326159f51853626b7d24a44c453fa88ab33f06fce5ec8fc5996d1c2be93", 9_616_299L)
    const val SOURCE = "https://en-word.net/"
    const val LICENSE = "https://creativecommons.org/licenses/by/4.0/"
    const val CREDIT = "Open English WordNet Community, derived from Princeton WordNet. CC BY 4.0. Data converted and indexed for Vern."

    /** The newest edition among the files that are there. */
    fun installed(names: Set<String>): DictionaryPack? = listOf(CURRENT, PREVIOUS).firstOrNull { it.file in names }
}

internal data class DictionarySense(val partOfSpeech: String, val definition: String,
    val examples: List<String>, val synonyms: List<String>, val pronunciation: String? = null)
/** [pronunciation] when all meanings are said alike; otherwise the meanings have their own. */
internal data class DictionaryEntry(val query: String, val headword: String, val senses: List<DictionarySense>, val pronunciation: String? = null,
    /** Known only from the list of grammar words in the app. */
    val ownList: Boolean = false)
internal data class DictionaryPackInfo(val words: Int, val bytes: Long, val edition: String = EnglishDictionaryPack.CURRENT.edition, val updateAvailable: Boolean = false)
internal data class DictionaryWordPage(val words: List<String>, val hasMore: Boolean)

/** What both editions share: how a word is looked for, and how a meaning of the 2025 edition is read. */
internal object WordNetDictionary {
    private const val MOST_MEANINGS = 24
    private val spaces = Regex("\\s+")
    private val example = Regex(""";\s*["“]([^"”]+)["”]""")

    fun query(value: String): String? {
        val clean = Normalizer.normalize(value.replace('’', '\'').replace('_', ' '), Normalizer.Form.NFC)
            .trim().replace(spaces, " ").lowercase(Locale.ROOT)
        return clean.takeIf { it.length in 1..80 && it.none(Char::isISOControl) }
    }

    /** "who's" and "they're" are looked up as "who" and "they"; null for a word without such an ending. */
    fun withoutContraction(word: String): String? = contraction.matchEntire(word)?.groupValues?.get(1)
    private val contraction = Regex("(.*[\\p{L}\\p{N}])'(?:s|re|ll|ve|d|m)")

    fun sense(pos: String, gloss: String, words: List<String>, headword: String): DictionarySense {
        val examples = example.findAll(gloss).map { it.groupValues[1] }.take(4).toList()
        val definition = example.replace(gloss, "").trim().trimEnd(';').trim()
        return sense(pos, definition, examples, words, headword)
    }

    fun sense(pos: String, definition: String, examples: List<String>, words: List<String>, headword: String) =
        DictionarySense(when (pos) { "n" -> "noun"; "v" -> "verb"; "a" -> "adjective"; "r" -> "adverb"; else -> pos },
            definition, examples.take(4), words.filterNot { query(it) == headword }.distinct().take(12))

    /** The first meanings of every [kind], so that "lead" the metal and "to lead" are not lost behind a long row of nouns. */
    fun <T> fair(senses: List<T>, kind: (T) -> Any): List<T> {
        if (senses.size <= MOST_MEANINGS) return senses
        val seen = mutableMapOf<Any, Int>()
        val places = senses.map { sense -> seen.merge(kind(sense), 1, Int::plus)!! }
        return senses.indices.sortedBy(places::get).take(MOST_MEANINGS).sorted().map { senses[it] }
    }

    /** Candidate forms are used only if the exact word is absent, and must exist in the pack. */
    fun candidateForms(word: String): List<String> = buildList {
        withoutContraction(word)?.let(::add)
        for ((ending, replacement) in listOf("s" to "", "ses" to "s", "xes" to "x", "zes" to "z",
            "ches" to "ch", "shes" to "sh", "men" to "man", "ies" to "y", "es" to "e", "es" to "",
            "ed" to "e", "ed" to "", "ing" to "e", "ing" to "", "er" to "", "er" to "e", "est" to "", "est" to "e")) {
            if (word.length > ending.length + 1 && word.endsWith(ending)) add(word.dropLast(ending.length) + replacement)
        }
    }.distinct().take(20)
}
