package com.veritas.reader

/** Which of the ways a word is said is shown. */
internal object PronunciationChoice {
    /** The one of the phone's [country], else the British one (the American one in North America), else one for everywhere, else the first. */
    fun pick(said: List<Said>, country: String): String? =
        (listOf(country, if (country == "US" || country == "CA") "US" else "GB", null).firstNotNullOfOrNull { wanted -> said.firstOrNull { it.variety == wanted } } ?: said.firstOrNull())
            ?.ipa?.trim { it.isWhitespace() || it in "/[]" }?.takeIf { it.isNotEmpty() }?.let { "/$it/" }

    /** Meanings that are all said alike leave it to the word. */
    fun entry(query: String, headword: String, senses: List<DictionarySense>): DictionaryEntry {
        val one = senses.map { it.pronunciation }.distinct().singleOrNull()
        return if (one == null) DictionaryEntry(query, headword, senses) else DictionaryEntry(query, headword, senses.map { it.copy(pronunciation = null) }, one)
    }
}
