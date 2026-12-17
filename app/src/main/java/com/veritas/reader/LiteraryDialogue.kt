package com.veritas.reader

/** A deterministic, source-text pass. Seeking does not depend on the last voice played. */
data class NarrationCue(
    val dialogue: Boolean,
    val speaker: String? = null,
    val labelEnd: Int = 0,
    val runs: List<NarrationRun> = emptyList()
)

data class NarrationRun(val start: Int, val endExclusive: Int, val dialogue: Boolean, val speaker: String? = null)

internal object LiteraryDialogue {
    // ---- Used by the sentence splitter. Changing any of these moves sentence numbers in saved books. ----
    private const val splitVerbs = "said|asked|replied|answered|whispered|shouted|cried|murmured|continued|responded|exclaimed|yelled|muttered|insisted|warned|demanded|explained|added|remarked|grunted|sighed|urged|begged|groaned|screamed|barked|snapped|called|cries|says|asks|replies|answers"
    private const val splitName = "[\\p{Lu}][\\p{L}’'-]*(?:\\s+[\\p{Lu}][\\p{L}’'-]*){0,2}"
    private val attribution = Regex("^(?:$splitName)\\s+(?:$splitVerbs)\\b|^(?:$splitVerbs)\\s+(?:$splitName)\\b", RegexOption.IGNORE_CASE)
    private val colonLabel = Regex("^\\s*([\\p{Lu}][\\p{L}’'-]*(?:[ -][\\p{Lu}][\\p{L}’'-]*){0,2}):\\s*")
    private val shortLabel = Regex("^\\s*(Chris|Chr|Evan|Ev|Hope|Faith|Ignor|Inter|Talk|Pli|Obst|Byends|By-ends)\\.\\s+", RegexOption.IGNORE_CASE)
    private val aliases = mapOf("chris" to "Christian", "chr" to "Christian", "evan" to "Evangelist", "ev" to "Evangelist",
        "hope" to "Hopeful", "faith" to "Faithful", "ignor" to "Ignorance", "inter" to "Interpreter", "talk" to "Talkative",
        "pli" to "Pliable", "obst" to "Obstinate", "byends" to "By-ends", "by-ends" to "By-ends")
    val speakerAbbreviations: Set<String> = aliases.keys
    private val proseLabels = setOf("chapter", "part", "section", "note", "notes", "figure", "table", "warning", "summary", "answer", "question")
    fun startsWithAttribution(text: String): Boolean = attribution.containsMatchIn(text)
    fun hasSpeakerLabel(text: String): Boolean = label(text) != null
    private fun label(text: String): MatchResult? = shortLabel.find(text) ?: colonLabel.find(text)?.takeUnless {
        it.groupValues[1].lowercase(java.util.Locale.ROOT) in proseLabels
    }?.takeIf {
        text.drop(it.range.last + 1).trimStart().firstOrNull() in listOf('“', '"', '‘', '\'') ||
            canonical(it.groupValues[1]) in aliases.values
    }

    // ---- Who is speaking. Free to improve: nothing saved depends on it. ----
    private const val verbs = "$splitVerbs|began|returned|observed|repeated|declared|announced|admitted|agreed|laughed|pleaded|protested|suggested|interrupted|gasped|hissed|growled|moaned|sobbed|roared|whined|chuckled|inquired|enquired|rejoined|retorted|told|" +
        // French, Spanish, Portuguese, German, Russian
        "dit|demanda|répondit|(?:s['’])?écria|murmura|cria|reprit|ajouta|répliqua|" +
        "dijo|preguntó|respondió|contestó|exclamó|gritó|murmuró|susurró|añadió|replicó|" +
        "disse|perguntou|respondeu|exclamou|gritou|murmurou|sussurrou|acrescentou|replicou|" +
        "sagte|fragte|antwortete|rief|flüsterte|murmelte|erwiderte|schrie|meinte|entgegnete|" +
        "(?:сказал|спросил|ответил|крикнул|прошептал|воскликнул|проговорил|добавил)а?"
    // Not \b, whose meaning for accented and Cyrillic letters differs between Android and the JVM.
    private const val end = "(?![\\p{L}])"
    private const val title = "(?:(?:Mr|Mrs|Ms|Dr|Prof|Capt|Col|Gen|Lt|Sgt|St|Rev|Hon|M|Mme|Mlle|Sr|Sra)\\.\\s+)?"
    private const val particle = "(?:\\s+(?:de|du|la|le|von|van|der|den|di|da|del|bin|ibn|al|of)){0,2}"
    private const val name = "$title[\\p{Lu}][\\p{L}’'-]*(?:$particle\\s+[\\p{Lu}][\\p{L}’'-]*){0,2}"
    private const val article = "(?:(?i:the)\\s+)?"
    private const val openQuotes = "\"“‘'«»„‚‹›「『"
    private const val closeQuotes = "\"”’'»«“‘›‹」』"
    /** Alice said softly, “…   Alice asked Bob: “… */
    private val before = Regex("($article$name)\\s+(?:$verbs)$end(?:\\s+(?:(?:to|at|for)\\s+)?$name)?(?:(?:\\s+[\\p{Ll}’'-]+){1,7}(?=\\s*[:,]))?\\s*[:,]?\\s*[$openQuotes]")
    /** …” said Alice   …” Alice said   — dijo Juan */
    private val after = Regex("[$closeQuotes—–]\\s*[,—–-]?\\s*(?:$verbs)$end\\s+($article$name)")
    private val afterName = Regex("[$closeQuotes]\\s*[,—–-]?\\s*($article$name)\\s+(?:$verbs)$end")
    /** « Oui, dit Jean, … » keeps the tag inside the quotation. */
    private val inside = Regex("[,?!…]\\s*(?:dit|demanda|répondit|(?:s['’])?écria|murmura|cria|reprit|ajouta|répliqua)$end\\s+($name)")
    private val dashTag = Regex("^\\s*(?:$verbs)$end")
    private val firstPerson = Regex("[$closeQuotes]\\s*(?:I\\s+(?:$verbs)|(?:$verbs)\\s+I)$end")
    private val pronouns = setOf("he", "she", "they", "i", "it", "we", "you", "who", "this", "that", "there", "then", "nobody", "everyone", "someone",
        "one", "another", "others", "il", "elle", "ils", "elles", "on", "je", "nous", "vous", "er", "sie", "es", "ich", "wir",
        "él", "ella", "ellos", "yo", "ele", "ela", "eu", "он", "она", "они", "я")
    private val speechMarks = (openQuotes + closeQuotes + "—–").toSet()
    private val leadingWords = Regex("^(?:Then|And|But|So|Now)\\s+", RegexOption.IGNORE_CASE)
    private val leadingArticle = Regex("^the\\s+", RegexOption.IGNORE_CASE)

    private fun person(raw: String?): String? = raw?.let(::canonical)?.takeUnless { it.lowercase() in pronouns || CastNames.isOnlyTitle(it) }
    fun speakerName(text: String): String? {
        label(text)?.let { return canonical(it.groupValues[1]) }
        if (text.none { it in speechMarks }) return null
        return sequenceOf(before, after, afterName).firstNotNullOfOrNull { person(it.find(text)?.groupValues?.getOrNull(1)) }
            ?: if ('«' in text || '—' in text) person(inside.find(text)?.groupValues?.getOrNull(1)) else null
    }
    private fun canonical(raw: String): String {
        val withoutArticle = raw.trim().replace(leadingWords, "").replaceFirst(leadingArticle, "")
        return aliases[withoutArticle.lowercase(java.util.Locale.ROOT)] ?: withoutArticle
    }

    private fun closes(opener: Char, ch: Char): Boolean = when (opener) {
        '“' -> ch == '”'
        '„' -> ch == '“' || ch == '”'
        '‘' -> ch == '’'
        '‚' -> ch == '‘' || ch == '’'
        '«' -> ch == '»'
        '»' -> ch == '«'
        '‹' -> ch == '›'
        '›' -> ch == '‹'
        '「' -> ch == '」'
        '『' -> ch == '』'
        else -> ch == opener
    }

    /** True when this character starts a quotation here. */
    private fun opens(text: String, index: Int): Boolean = when (val ch = text[index]) {
        '“', '„', '‘', '‚', '«', '‹', '「', '『', '"' -> true
        '\'' -> text.getOrNull(index - 1)?.isLetterOrDigit() != true
        // German and Danish books turn the guillemets round: »Ja«
        '»', '›' -> text.getOrNull(index - 1)?.isLetterOrDigit() != true && text.getOrNull(index + 1)?.isLetter() == true
        else -> false
    }

    fun transitionPause(previous: NarrationCue?, current: NarrationCue?, detectDialogue: Boolean, stripLabels: Boolean): Long {
        if (previous == null || current == null) return 0L
        if (stripLabels && current.labelEnd > 0) return 120L
        if (!detectDialogue) return 0L
        val outgoingDialogue = previous.runs.lastOrNull()?.dialogue ?: previous.dialogue
        val incomingDialogue = current.runs.firstOrNull()?.dialogue ?: current.dialogue
        if (outgoingDialogue != incomingDialogue) return 85L
        return if (incomingDialogue && previous.speaker != current.speaker) 135L else 0L
    }

    /** One paragraph's place in a conversation, gathered while reading and used to fill in untagged turns. */
    private class Turn(val first: Int) {
        var last = first
        var speech = false
        var speaker: String? = null
        var mixed = false
        var me = false
        var continued = false
    }

    fun cues(sentences: List<ReaderSentence>): List<NarrationCue> {
        val quoteStack = mutableListOf<Char>()
        var speaker: String? = null
        var unquotedLabelTurn = false
        var previousPage: Int? = null
        var quoteTurnStart: Int? = null
        var paragraphSpeaker: String? = null
        // —Hola —dijo Juan—. Ven conmigo: the last dash hands the next sentence back to Juan.
        var dashReopened = false
        var dashSpeaker: String? = null
        val cues = ArrayList<NarrationCue>(sentences.size)
        val turns = ArrayList<Turn>()
        sentences.forEachIndexed { position, sentence ->
            val text = sentence.text
            val trimmed = text.trimStart()
            val lead = text.length - trimmed.length
            val label = label(text)
            val beginsQuote = trimmed.isNotEmpty() && opens(text, lead)
            val dash = trimmed.firstOrNull() in listOf('—', '–') && trimmed.drop(1).isNotBlank()
            val paragraph = sentence.separatorBefore.count { it == '\n' } >= 2
            // A new prose paragraph ends a turn; a new-page continuation can retain its open quote.
            if (paragraph && previousPage == sentence.pageNumber && !beginsQuote && label == null) {
                quoteStack.clear(); speaker = null; unquotedLabelTurn = false
            }
            if (trimmed.startsWith('#') || trimmed.startsWith("[[VERITAS_")) {
                quoteStack.clear(); speaker = null; unquotedLabelTurn = false
            }
            if (label != null) {
                quoteStack.clear()
                speaker = canonical(label.groupValues[1])
                unquotedLabelTurn = text.drop(label.range.last + 1).trimStart().firstOrNull() !in listOf('“', '"', '‘', '\'')
            }
            val startedInside = quoteStack.isNotEmpty()
            if (!startedInside) quoteTurnStart = null
            // Without a stored gap (the start of a page) only the opening quote can tell a new turn.
            val newTurn = position == 0 || '\n' in sentence.separatorBefore || label != null ||
                (sentence.separatorBefore.isEmpty() && (beginsQuote || dash || paragraph))
            if (newTurn || turns.isEmpty()) {
                turns += Turn(position).also { it.continued = startedInside && label == null }
                paragraphSpeaker = null
            }
            val turn = turns.last()
            turn.last = position
            val dashResumes = dashReopened && !newTurn && !dash && !beginsQuote && !startedInside
            if (dashResumes) speaker = dashSpeaker
            val explicitSpeaker = speakerName(text)
            if (explicitSpeaker != null) {
                // A closing speech tag can identify a turn that started several sentences earlier.
                quoteTurnStart?.let { first ->
                    if (speaker == null) {
                        for (index in first until cues.size) {
                            if (cues[index].dialogue && cues[index].speaker == null) {
                                cues[index] = cues[index].copy(speaker = explicitSpeaker)
                            }
                        }
                    }
                }
                speaker = explicitSpeaker
            }
            // A fresh quoted turn without an attribution keeps the speaker of its own paragraph and nobody else's.
            if (beginsQuote && !startedInside && explicitSpeaker == null) {
                speaker = paragraphSpeaker.takeIf { !newTurn && sentence.separatorBefore.isNotEmpty() }
            }
            var speechLetters = 0
            var proseLetters = 0
            val labelEnd = label?.range?.last?.plus(1) ?: 0
            val runs = mutableListOf<NarrationRun>()
            var runStart = labelEnd
            var dashSpeech = (dash || dashResumes) && label == null && !startedInside
            dashReopened = dashResumes
            var runDialogue = startedInside || unquotedLabelTurn || dashSpeech
            // A straight quote that opens a new paragraph while one is open carries the same speech on.
            val resumes = trimmed.firstOrNull()?.let { it == quoteStack.lastOrNull() && (it !in "\"'" || '\n' in sentence.separatorBefore) } == true
            fun transition(offset: Int, dialogue: Boolean) {
                if (runDialogue == dialogue) return
                if (offset > runStart) runs += NarrationRun(runStart, offset, runDialogue)
                runStart = offset
                runDialogue = dialogue
            }
            text.forEachIndexed { index, ch ->
                if (label != null && index <= label.range.last) return@forEachIndexed
                val apostrophe = ch in "'’" && text.getOrNull(index - 1)?.isLetterOrDigit() == true && text.getOrNull(index + 1)?.isLetterOrDigit() == true
                if ((dash || dashResumes) && quoteStack.isEmpty() && index > lead && ch in "—–") {
                    // —Hola —dijo Juan—. ¿Qué tal?
                    if (dashSpeech && dashTag.containsMatchIn(text.substring(index + 1, minOf(text.length, index + 40)))) { dashSpeech = false; dashReopened = false }
                    else if (!dashSpeech) { dashSpeech = true; dashReopened = true }
                }
                if (!apostrophe) {
                    val open = quoteStack.lastOrNull()
                    when {
                        open != null && closes(open, ch) && !(index == lead && resumes) -> quoteStack.removeAt(quoteStack.lastIndex)
                        // Repeated opening marks at the start of a paragraph continue the same speech.
                        opens(text, index) && !(index == lead && resumes) -> quoteStack.add(ch)
                    }
                }
                val speaking = quoteStack.isNotEmpty() || unquotedLabelTurn || dashSpeech
                transition(if (speaking || ch in "—–") index else index + 1, speaking)
                if (ch.isLetterOrDigit()) {
                    if (speaking) speechLetters++ else proseLetters++
                }
            }
            val dialogue = label != null || dash || dashResumes || (speechLetters > 0 &&
                (startedInside || beginsQuote || explicitSpeaker != null || speechLetters > proseLetters))
            if (runStart < text.length) runs += NarrationRun(runStart, text.length, runDialogue)
            val mixed = if (dialogue && speechLetters > 0 && proseLetters > 0) {
                val introductions = before.findAll(text).mapNotNull { m -> person(m.groupValues[1])?.let { m.range.last to it } }.toMap()
                val attributions = sequenceOf(after, afterName).flatMap { it.findAll(text) }
                    .mapNotNull { m -> person(m.groupValues[1])?.let { m.range.first to it } }.toMap()
                runs.filter { run -> (run.start until run.endExclusive).any { text[it].isLetterOrDigit() } }
                    .map { run ->
                        if (run.dialogue) run.copy(speaker = attributions[run.endExclusive - 1]
                            ?: attributions[run.endExclusive].takeIf { text.getOrNull(run.endExclusive) in listOf('—', '–') }
                            ?: introductions[run.start])
                        else run
                    }
            } else emptyList()
            val cue = NarrationCue(dialogue, speaker.takeIf { dialogue }, labelEnd, mixed)
            if (dialogue) {
                turn.speech = true
                val named = (mixed.mapNotNull { it.speaker } + listOfNotNull(cue.speaker)).distinct()
                if (named.size > 1 || (turn.speaker != null && named.any { it != turn.speaker })) turn.mixed = true
                if (named.isNotEmpty()) { turn.speaker = named.last(); paragraphSpeaker = named.last() }
                if (explicitSpeaker == null && firstPerson.containsMatchIn(text)) turn.me = true
            } else if (trimmed.split(' ', limit = 2).first().lowercase() !in pronouns) {
                // "Bob laughed." between two quotations may hand the next one to Bob.
                paragraphSpeaker = null
            }
            if (dashReopened) dashSpeaker = cue.speaker
            if (quoteStack.isNotEmpty() && !startedInside && dialogue) quoteTurnStart = cues.size
            if (quoteStack.isEmpty() && !unquotedLabelTurn) speaker = null
            previousPage = sentence.pageNumber
            cues.add(cue)
        }
        nameUntaggedTurns(cues, turns)
        return cues
    }

    /**
     * Once two people have been named, books drop the tags: “…” “…” “…”. Each further turn belongs
     * to whoever spoke two turns ago, until the prose breaks in or a turn cannot be placed.
     */
    private fun nameUntaggedTurns(cues: MutableList<NarrationCue>, turns: List<Turn>) {
        val me = "\u0000me"
        val recent = ArrayDeque<String?>()
        turns.forEach { turn ->
            if (!turn.speech) { if ((turn.first..turn.last).any { !cues[it].dialogue }) recent.clear(); return@forEach }
            if (turn.mixed) { recent.clear(); return@forEach }
            if (turn.continued && turn.speaker == null) {
                recent.lastOrNull()?.takeIf { it != me }?.let { fill(cues, turn, it) }
                return@forEach
            }
            val who = turn.speaker ?: if (turn.me) me else {
                val last = recent.lastOrNull()
                val earlier = recent.getOrNull(recent.size - 2)
                earlier.takeIf { last != null && last != it }
            }
            if (turn.speaker == null && who != null && who != me) fill(cues, turn, who)
            recent.addLast(who)
            if (recent.size > 2) recent.removeFirst()
        }
    }

    private fun fill(cues: MutableList<NarrationCue>, turn: Turn, speaker: String) {
        for (index in turn.first..turn.last) if (cues[index].dialogue && cues[index].speaker == null) cues[index] = cues[index].copy(speaker = speaker)
    }
}
