package com.veritas.reader

import android.content.Context
import org.json.JSONArray

/**
 * The small words of grammar ("whom", "upon", "the"), which WordNet leaves out on purpose. The meanings are written for Vern
 * and are in the app itself, so they are found without the pack.
 */
internal class GrammarWords(json: String) {
    private val entries = JSONArray(json).let { list -> List(list.length()) { list.getJSONObject(it) } }.associate { word ->
        val meanings = word.getJSONArray("meanings")
        word.getString("word") to List(meanings.length()) { meanings.getJSONObject(it) }
            .map { DictionarySense(it.optString("kind").ifEmpty { word.getString("kind") }, it.getString("text"), listOf(it.getString("example")), emptyList()) }
    }
    val words: Set<String> get() = entries.keys

    fun lookup(input: String): DictionaryEntry? {
        val word = WordNetDictionary.query(input) ?: return null
        val bare = word.trim { !it.isLetterOrDigit() }
        return listOfNotNull(bare, WordNetDictionary.withoutContraction(bare)).firstNotNullOfOrNull { form -> entries[form]?.let { DictionaryEntry(word, form, it, ownList = true) } }
    }

    /**
     * What both know about a word. The grammar words come first: WordNet has only the element helium for "he". An answer the
     * pack found by guessing a base form is left out when the word itself is in this list.
     */
    fun with(pack: DictionaryEntry?, input: String): DictionaryEntry? {
        val own = lookup(input) ?: return pack
        return if (pack?.headword != own.headword) own else own.copy(ownList = false, senses = own.senses + pack.senses.map { it.copy(pronunciation = it.pronunciation ?: pack.pronunciation) })
    }

    companion object {
        @Volatile private var loaded: GrammarWords? = null
        fun of(context: Context): GrammarWords = loaded ?: GrammarWords(context.assets.open("grammar_words.json").use { it.readBytes().toString(Charsets.UTF_8) }).also { loaded = it }
    }
}
