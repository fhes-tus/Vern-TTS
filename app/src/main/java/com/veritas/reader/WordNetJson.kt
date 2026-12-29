package com.veritas.reader

import org.json.JSONObject

/** How a word is said, in IPA; [variety] is a country code when the file names one. */
internal data class Said(val ipa: String, val variety: String?)
/** One way of saying one kind of a word. [homograph] is 0 for most words; "lead" the metal and "lead" the leash have their own. */
internal data class JsonEntry(val lemma: String, val pos: String, val homograph: Int, val synsets: List<String>, val forms: List<String>, val said: List<Said>)
internal data class JsonSynset(val id: String, val pos: String, val definition: String, val examples: List<String>, val words: List<String>)

/** The JSON files of Open English WordNet. A file that is not as documented throws, so that it is never installed. */
internal object WordNetJson {
    /** Files of `src/yaml/`: `entries-x.json` have the words, the others the meanings. */
    fun hasEntries(name: String) = name.startsWith("entries-")
    fun hasSynsets(name: String) = !hasEntries(name) && name != "frames.json"

    fun entries(json: String): List<JsonEntry> {
        val root = JSONObject(json)
        // "He" the element and "he" the letter are one word in the dictionary: the small one first.
        return root.keys().asSequence().toList().groupBy { WordNetDictionary.query(it) ?: error("Invalid dictionary headword.") }.values.flatMap { spellings ->
            spellings.sortedWith(compareBy({ it.any(Char::isUpperCase) }, { it })).flatMapIndexed { spelling, lemma ->
                val kinds = root.getJSONObject(lemma)
                // The order of the keys is not kept by every reader; the number is part of the key.
                kinds.keys().asSequence().sorted().toList().mapNotNull { key ->
                    val kind = kinds.getJSONObject(key)
                    val synsets = kind.objects("sense").map { it.getString("synset") }
                    if (synsets.isEmpty()) null else JsonEntry(lemma, pos(key.substringBefore('-')), spelling * 10 + (key.substringAfter('-', "0").toInt()), synsets,
                        kind.strings("form"), kind.objects("pronunciation").map { Said(it.getString("value"), it.optString("variety").ifBlank { null }) })
                }
            }
        }
    }

    fun synsets(json: String): List<JsonSynset> {
        val root = JSONObject(json)
        return root.keys().asSequence().map { id ->
            val synset = root.getJSONObject(id)
            JsonSynset(id, pos(id.substringAfterLast('-')), synset.strings("definition").joinToString("; ").also { require(it.isNotBlank()) { "Dictionary definition is missing." } },
                synset.strings("example"), synset.strings("members").also { require(it.isNotEmpty()) })
        }.toList()
    }

    /** The number in a synset's name; with the kind it is unique. */
    fun offset(id: String): Long = id.substringBefore('-').toLong().also { require(it >= 0) }
    /** "s" is an adjective that belongs to another one. */
    fun pos(letter: String): String = if (letter == "s") "a" else letter.also { require(it in setOf("n", "v", "a", "r")) { "Unknown kind of word." } }

    private fun JSONObject.objects(name: String): List<JSONObject> = optJSONArray(name)?.let { list -> List(list.length()) { list.getJSONObject(it) } }.orEmpty()
    /** Text, or an object that has its text beside its source. */
    private fun JSONObject.strings(name: String): List<String> = optJSONArray(name)?.let { list ->
        List(list.length()) { (list.get(it) as? JSONObject)?.getString("text") ?: list.getString(it) }
    }.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
}
