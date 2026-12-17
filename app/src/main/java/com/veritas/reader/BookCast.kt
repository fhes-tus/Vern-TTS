package com.veritas.reader

/** Someone who speaks in a book, with how many sentences they speak. [gender] is "Female", "Male" or blank. */
data class CastMember(val name: String, val lines: Int, val gender: String = "")

/** Matching a name as the book writes it to a saved character: "Mr. Darcy", "Darcy", "Fitzwilliam Darcy". */
internal object CastNames {
    private val titles = setOf("mr", "mrs", "ms", "miss", "dr", "prof", "sir", "lady", "lord", "madam", "mme", "mlle", "m", "sr", "sra",
        "captain", "capt", "colonel", "col", "aunt", "uncle", "king", "queen", "prince", "princess", "herr", "frau")
    private val female = setOf("mrs", "ms", "miss", "lady", "madam", "mme", "mlle", "sra", "aunt", "queen", "princess", "frau", "mother", "sister", "girl", "woman")
    private val male = setOf("mr", "sir", "lord", "m", "sr", "uncle", "king", "prince", "herr", "father", "brother", "boy", "man")

    /** "Mrs" alone is what is left when a page ends between the title and the name. */
    fun isOnlyTitle(name: String): Boolean = name.lowercase(java.util.Locale.ROOT).trim(' ', '.') in titles

    private class Parts(val title: String?, val words: List<String>)

    private fun parts(name: String): Parts {
        val words = name.lowercase(java.util.Locale.ROOT).split(Regex("[\\s.]+")).filter { it.isNotBlank() }
        val title = words.firstOrNull()?.takeIf { it in titles && words.size > 1 }
        return Parts(title, if (title != null) words.drop(1) else words)
    }

    /** Looser than equality, so callers must accept a match only when it is the only one. */
    fun couldBe(a: String, b: String): Boolean {
        val one = parts(a); val two = parts(b)
        if (one.words.isEmpty() || two.words.isEmpty()) return false
        if (one.title != null && two.title != null && one.title != two.title) return false
        if (one.words == two.words) return true
        val short = if (one.words.size <= two.words.size) one else two
        val full = if (short === one) two else one
        if (short.words.size != 1 || full.words.size == 1) return false
        // "Mrs. Bennet" is not Elizabeth Bennet; a title names a family, so the other name needs it too.
        if (short.title != null && full.title == null) return false
        return short.words[0] == full.words.last() || (short.title == null && short.words[0] == full.words.first())
    }

    fun same(a: String, b: String): Boolean {
        val one = parts(a); val two = parts(b)
        return one.title == two.title && one.words == two.words && one.words.isNotEmpty()
    }

    /** The saved character this speaker is, or null when nobody or several people fit. */
    fun <T> find(speaker: String, people: List<T>, nameOf: (T) -> String): T? =
        people.firstOrNull { same(nameOf(it), speaker) } ?: people.filter { couldBe(nameOf(it), speaker) }.singleOrNull()

    fun genderOf(name: String): String {
        val first = name.lowercase(java.util.Locale.ROOT).split(Regex("[\\s.]+")).firstOrNull { it.isNotBlank() }
        return when (first) { in female -> "Female"; in male -> "Male"; else -> "" }
    }
}

internal object BookCast {
    private val she = Regex("\\b(?:she|her|hers|herself)\\b", RegexOption.IGNORE_CASE)
    private val he = Regex("\\b(?:he|him|his|himself)\\b", RegexOption.IGNORE_CASE)

    /** Everyone who speaks, busiest first. One stray match in a long book is more likely a mistake than a character. */
    fun find(sentences: List<ReaderSentence>, cues: List<NarrationCue>, limit: Int = 60): List<CastMember> {
        val lines = LinkedHashMap<String, Int>()
        cues.forEach { cue ->
            (cue.runs.mapNotNull { it.speaker } + listOfNotNull(cue.speaker.takeIf { cue.dialogue })).distinct()
                .forEach { lines[it] = (lines[it] ?: 0) + 1 }
        }
        val least = if (sentences.size < 400) 1 else 2
        val names = lines.keys.toList()
        // "Holmes" joins "Sherlock Holmes" when only one of them fits.
        val owner = names.associateWith { name ->
            if (names.any { it != name && CastNames.same(it, name) }) names.first { CastNames.same(it, name) }
            else names.filter { it != name && it.length > name.length && CastNames.couldBe(it, name) }.singleOrNull() ?: name
        }
        fun root(name: String): String { var at = name; repeat(4) { at = owner[at] ?: at }; return at }
        val grouped = names.groupBy(::root)
        return grouped.map { (_, forms) ->
            val shown = forms.maxWith(compareBy({ lines.getValue(it) }, { it.length }))
            Triple(shown, forms, forms.sumOf { lines.getValue(it) })
        }.filter { it.third >= least }.sortedByDescending { it.third }.take(limit)
            .map { (shown, forms, count) -> CastMember(shown, count, gender(shown, forms, sentences)) }
    }

    /** From the title, or from whether the prose around the name says "she" or "he". English only; otherwise blank. */
    private fun gender(shown: String, forms: List<String>, sentences: List<ReaderSentence>): String {
        (forms + shown).firstNotNullOfOrNull { CastNames.genderOf(it).ifBlank { null } }?.let { return it }
        var women = 0; var men = 0; var seen = 0
        for (index in sentences.indices) {
            val text = sentences[index].text
            val at = forms.firstNotNullOfOrNull { form -> text.indexOf(form).takeIf { it >= 0 } } ?: continue
            val after = text.substring(at)
            val next = sentences.getOrNull(index + 1)?.text?.take(40).orEmpty().takeUnless { it.firstOrNull() in listOf('“', '"', '‘') }.orEmpty()
            val first = listOfNotNull(she.find(after)?.let { it.range.first to true }, he.find(after)?.let { it.range.first to false }).minByOrNull { it.first }?.second
                ?: when { she.find(next)?.range?.first == 0 -> true; he.find(next)?.range?.first == 0 -> false; else -> null }
            when (first) { true -> women++; false -> men++; null -> Unit }
            if (++seen >= 80) break
        }
        return when { women >= 2 && women >= men * 2 -> "Female"; men >= 2 && men >= women * 2 -> "Male"; else -> "" }
    }
}

/** Gives each character a voice of their own from what is installed. */
internal object CastVoices {
    /** Vern's voice names say Female or Male; Android voices that do not are used only when nothing better is left. */
    fun genderOf(voice: TtsVoiceOption): String = when {
        Regex("[Ff]emale|\\bF\\b").containsMatchIn(voice.label) -> "Female"
        Regex("\\b[Mm]ale\\b|\\bM\\b").containsMatchIn(voice.label) -> "Male"
        else -> ""
    }

    private val shades = listOf(1f, .9f, 1.1f, .95f, 1.05f)

    fun assign(people: List<CastMember>, installed: List<TtsVoiceOption>, reading: VoiceSettings,
        narratorVoice: String?, taken: Set<String>, bookId: String, newId: () -> String): List<BookCharacter> {
        val base = installed.firstOrNull { it.name == reading.voiceName }
        val language = reading.localeTag.ifBlank { base?.localeTag.orEmpty() }.ifBlank { AppLanguages.systemSpeechLocale().toLanguageTag() }.substringBefore('-')
        val engine = reading.enginePackage
        val usable = installed.filter { it.localeTag.substringBefore('-').equals(language, true) && !it.requiresNetwork }
            // One engine keeps changes of speaker quick; a second engine has to be loaded each time.
            .sortedWith(compareBy({ it.enginePackage != engine }, { it.localeTag != reading.localeTag }, { -it.quality }))
            .distinctBy { it.name }
        val used = (taken + listOfNotNull(narratorVoice?.ifBlank { null }, reading.voiceName.ifBlank { null })).toMutableSet()
        val shared = HashMap<String, Int>()
        return people.mapIndexed { index, person ->
            fun fits(voice: TtsVoiceOption) = person.gender.isBlank() || genderOf(voice).let { it.isBlank() || it == person.gender }
            val voice = usable.firstOrNull { it.name !in used && person.gender.isNotBlank() && genderOf(it) == person.gender && it.enginePackage == engine }
                ?: usable.firstOrNull { it.name !in used && person.gender.isNotBlank() && genderOf(it) == person.gender }
                ?: usable.firstOrNull { it.name !in used && fits(it) }
                // Nothing unused suits them: share a suitable voice at a different pitch.
                ?: usable.filter(::fits).minByOrNull { shared[it.name] ?: 0 }
            val repeats = voice?.let { v -> (shared[v.name] ?: 0).also { shared[v.name] = it + 1 } } ?: index
            val reused = voice == null || voice.name in used
            voice?.let { used += it.name }
            BookCharacter(
                id = newId(), name = person.name, genderLabel = person.gender.ifBlank { "Neutral" },
                voiceName = voice?.name, enginePackage = voice?.enginePackage, localeTag = voice?.localeTag.orEmpty(),
                pitchMultiplier = if (reused) shades[(repeats + 1) % shades.size] else 1f, bookId = bookId
            )
        }
    }
}
