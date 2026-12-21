package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who is speaking, in which voice, and in which book. */
class BookCastTest {
    private fun sentences(text: String) = ReaderTextIndex.build(text).sentences
    private fun cues(text: String) = LiteraryDialogue.cues(sentences(text))
    private fun speakers(text: String) = cues(text).map { it.speaker }

    @Test fun untaggedTurnsAlternateBetweenTheTwoPeopleTalking() {
        val talk = "“Are you going?” asked Jane.\n\n“I am,” said Robert.\n\n“Then take a coat.”\n\n“I shall.”\n\nThey left the house.\n\n“Who is there?”"
        assertEquals(listOf("Jane", "Robert", "Jane", "Robert", null, null), speakers(talk))
    }

    @Test fun aThirdVoiceStopsTheGuessing() {
        assertEquals(listOf("Jane", null, null), speakers("“Are you going?” asked Jane.\n\n“I am.”\n\n“So am I.”"))
        // The narrator is a known participant without a name.
        assertEquals(listOf("Holmes", null, "Holmes"), speakers("“Look here,” said Holmes.\n\n“I see nothing,” I answered.\n\n“Look again.”"))
    }

    @Test fun aSecondQuotationInOneParagraphKeepsItsSpeakerUnlessSomeoneElseActs() {
        assertEquals(listOf("Alice", "Alice"), speakers("“It is late,” said Alice. “We should go.”"))
        assertEquals(listOf("Alice", null, null), speakers("“It is late,” said Alice. Bob laughed. “Not yet.”"))
    }

    @Test fun titlesAdverbsAndParticlesStayPartOfTheName() {
        assertEquals("Mr. Darcy", LiteraryDialogue.speakerName("“I cannot,” said Mr. Darcy."))
        assertEquals("Mrs. Bennet", LiteraryDialogue.speakerName("“My dear,” Mrs. Bennet replied."))
        assertEquals("Alice", LiteraryDialogue.speakerName("Alice said very softly, “Come here.”"))
        assertEquals("Alice", LiteraryDialogue.speakerName("Alice asked Bob, “Are you well?”"))
        assertEquals("Catherine de Bourgh", LiteraryDialogue.speakerName("“Indeed,” said Catherine de Bourgh."))
        assertNull(LiteraryDialogue.speakerName("“Yes,” she said."))
        // A page that ends between the title and the name must not add someone called Mrs.
        assertNull(LiteraryDialogue.speakerName("“Yes,” said Mrs."))
        assertNull(LiteraryDialogue.speakerName("“Nobody spoke,” he said. Alice waited."))
    }

    @Test fun otherLanguagesAndQuotationMarksAreUnderstood() {
        fun first(text: String) = cues(text).first()
        first("« Bonjour », dit Jean.").let { assertTrue(it.dialogue); assertEquals("Jean", it.speaker) }
        first("« Oui, dit Marie, je viens. »").let { assertTrue(it.dialogue); assertEquals("Marie", it.speaker) }
        first("„Guten Tag“, sagte Anna.").let { assertTrue(it.dialogue); assertEquals("Anna", it.speaker) }
        first("»Guten Tag«, sagte Anna.").let { assertTrue(it.dialogue); assertEquals("Anna", it.speaker) }
        cues("—Hola —dijo Juan—. Ven conmigo.").let {
            assertEquals(listOf(true, false), it.first().runs.map { run -> run.dialogue })
            assertEquals("Juan", it.first().runs.first().speaker)
            // The closing dash gives the next sentence back to him.
            assertEquals(listOf(true, true), it.map { cue -> cue.dialogue })
            assertEquals(listOf("Juan", "Juan"), it.map { cue -> cue.speaker })
        }
        assertEquals(listOf("Juan", "Juan", "Juan"), cues("—Hola —dijo Juan—. Ven conmigo. Ya es tarde.").map { it.speaker })
        // Without one, the rest of the paragraph is the narrator's, and so is the next paragraph.
        assertEquals(listOf(true, false), cues("—Hola —dijo Juan. Se fue a casa.").map { it.dialogue })
        assertEquals(listOf(true, false), cues("—Hola —dijo Juan—.\n\nSe fue a casa.").map { it.dialogue })
        first("— Привет, — сказал Иван.").let { assertTrue(it.dialogue); assertEquals("Иван", it.speaker) }
        // The quotation ends where the closing mark is, so the story after it goes back to the narrator.
        assertEquals(listOf(true, false), cues("„Guten Tag“, sagte Anna. Sie ging nach Hause.").map { it.dialogue })
        assertFalse(first("Le mot « maison » est court et simple à lire.").dialogue)
    }

    @Test fun theCastIsCountedAndNamesForOnePersonAreJoined() {
        val text = buildString {
            repeat(3) { append("“Look at this,” said Sherlock Holmes.\n\nHe bent over the table.\n\n“A trifle,” said Holmes.\n\nHe sat down.\n\n") }
            append("“How odd,” said Mrs. Hudson.\n\n")
        }
        val people = sentences(text).let { BookCast.find(it, LiteraryDialogue.cues(it)) }
        assertEquals(6, people.first().lines)
        assertTrue(people.first().name.endsWith("Holmes"))
        assertEquals("Male", people.first().gender)
        assertEquals("Female", people.single { it.name == "Mrs. Hudson" }.gender)
        assertEquals(2, people.size)
    }

    @Test fun aNameOnlyMatchesWhenNobodyElseCouldBeMeant() {
        val bennets = listOf("Mr. Bennet", "Mrs. Bennet", "Elizabeth Bennet")
        assertEquals("Mrs. Bennet", CastNames.find("Mrs Bennet", bennets) { it })
        assertEquals("Elizabeth Bennet", CastNames.find("Elizabeth", bennets) { it })
        assertNull(CastNames.find("Bennet", bennets) { it })
        assertNull(CastNames.find("Miss Bennet", listOf("Elizabeth Bennet")) { it })
        assertEquals("Darcy", CastNames.find("Mr. Darcy", listOf("Darcy", "Bingley")) { it })
    }

    @Test fun aCastBelongsToItsBook() {
        val settings = NarrationSettings(enabled = true, characterProfiles = NarrationSettings().characterProfiles + listOf(
            BookCharacter("1", "Alice", voiceName = "wonderland", bookId = "book-a"),
            BookCharacter("2", "Alice", voiceName = "other", bookId = "book-b"),
            BookCharacter("3", "Tom", voiceName = "everywhere")))
        val cue = NarrationCue(true, "Alice")
        assertEquals("wonderland", NarrationAnalyzer.getActiveCharacter("", settings.forBook("book-a"), cue).voiceName)
        assertEquals("other", NarrationAnalyzer.getActiveCharacter("", settings.forBook("book-b"), cue).voiceName)
        assertEquals("dialogue", NarrationAnalyzer.getActiveCharacter("", settings.forBook("book-c"), cue).id)
        assertEquals("everywhere", NarrationAnalyzer.getActiveCharacter("", settings.forBook("book-c"), NarrationCue(true, "Tom")).voiceName)
        assertEquals(settings.characterProfiles.map { it.bookId }, NarrationSettings.fromJson(settings.toJson()).characterProfiles.map { it.bookId })
    }

    @Test fun aVoiceThatIsGoneFallsBackToTheReadingVoice() {
        val settings = NarrationSettings(enabled = true, characterProfiles = listOf(
            BookCharacter("narrator", "Narrator"), BookCharacter("1", "Alice", voiceName = "retired_voice", localeTag = "en-US", rateMultiplier = 1.2f)))
        val base = VoiceSettings(voiceName = "reading", localeTag = "en-GB")
        val cue = NarrationCue(true, "Alice")
        val voice = SpeechPlan.voiceFor("", base, settings.withoutVoices(setOf("retired_voice")), cue)
        assertEquals("reading", voice.voiceName)
        assertEquals("en-GB", voice.localeTag)
        // Their pace is theirs, whichever voice speaks.
        assertEquals(1.2f, NarrationAnalyzer.effectiveRate(1f, settings.withoutVoices(setOf("retired_voice")), "", false, cue), .001f)
    }

    @Test fun everyoneGetsADifferentVoiceThatSuitsThem() {
        fun voice(id: String, label: String, engine: String = "studio", locale: String = "en-US") = TtsVoiceOption(id, label, locale, false, 400, 100, engine)
        val installed = listOf(voice("reading", "Heart (US Female • Studio)"), voice("bella", "Bella (US Female • Studio)"), voice("adam", "Adam (US Male • Studio)"),
            voice("french", "Amélie (Female)", locale = "fr-FR"), voice("phone", "Phone voice", "phone"))
        val people = listOf(CastMember("Tom", 9, "Male"), CastMember("Jane", 8, "Female"), CastMember("Ann", 4, "Female"), CastMember("Pat", 2))
        var id = 0
        val cast = CastVoices.assign(people, installed, VoiceSettings(voiceName = "reading", enginePackage = "studio", localeTag = "en-US"),
            null, emptySet(), "book") { "id-${id++}" }
        assertEquals(listOf("adam", "bella"), cast.take(2).map { it.voiceName })
        assertEquals("phone", cast[2].voiceName)
        assertTrue(cast.none { it.voiceName == "french" })
        // Out of voices: the last person shares one, at a pitch that tells them apart.
        assertTrue(cast[3].pitchMultiplier != 1f)
        assertTrue(cast.all { it.bookId == "book" })
        assertEquals(4, cast.map { it.id }.distinct().size)
    }

    @Test fun castingWorksWithNoVoicesInstalled() {
        val cast = CastVoices.assign(listOf(CastMember("Tom", 1), CastMember("Ann", 1)), emptyList(), VoiceSettings(), null, emptySet(), "b") { "x" }
        assertEquals(2, cast.map { it.pitchMultiplier }.distinct().size)
        assertTrue(cast.all { it.voiceName == null && it.pitchMultiplier != 1f })
    }
}
