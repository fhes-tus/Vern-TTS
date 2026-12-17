package com.veritas.reader

import com.veritas.reader.ui.screens.speechRuleExamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text rules against the spellings, quotation marks and scripts real books use. */
class PronunciationTextRulesTest {
    private fun rule(find: String, replacement: String = "", case: Boolean = false, enabled: Boolean = true) =
        PronunciationRule(find, find, replacement, enabled = enabled, caseSensitive = case)
    private fun apply(source: String, vararg rules: PronunciationRule) = PronunciationRulesEngine.apply(source, rules.toList())
    private fun preset(label: String) = speechRuleExamples.first { it.first.startsWith(label) }.second.rule()

    @Test fun namesMatchInsideQuotationMarksAndPossessives() {
        val name = rule("Hermione", "Her-my-oh-nee")
        assertEquals("Her-my-oh-nee's book", apply("Hermione's book", name))
        assertEquals("Her-my-oh-nee’s book", apply("Hermione’s book", name))
        assertEquals("‘Wait, Her-my-oh-nee’ he said.", apply("‘Wait, Hermione’ he said.", name))
        assertEquals("'Her-my-oh-nee' he said.", apply("'Hermione' he said.", name))
    }

    @Test fun contractionsAndCompoundNamesStayWhole() {
        assertEquals("can't can’t I'm we're O'Brien", apply("can't can’t I'm we're O'Brien",
            rule("can", "tin"), rule("t", "tee"), rule("m", "metres"), rule("re", "about"), rule("we", "wee"), rule("Brien", "Bryan")))
    }

    @Test fun namesMatchInsideItalicAndBoldMarksButNotInsideIdentifiers() {
        val rule = rule("SQL", "sequel")
        assertEquals("_sequel_ and __sequel__", apply("_SQL_ and __SQL__", rule))
        assertEquals("my_SQL_table", apply("my_SQL_table", rule))
    }

    @Test fun straightAndCurlyPunctuationAreTheSame() {
        assertEquals("Oh Bryan", apply("O’Brien", rule("O'Brien", "Oh Bryan")))
        assertEquals("Oh Bryan", apply("O'Brien", rule("O’Brien", "Oh Bryan")))
        assertEquals("Jane", apply("Mary‑Jane", rule("Mary-Jane", "Jane")))
    }

    @Test fun accentsLigaturesAndSoftHyphensDoNotHideAWord() {
        assertEquals("kaff ay", apply("cafe\u0301", rule("caf\u00e9", "kaff ay")))
        assertEquals("kaff ay", apply("caf\u00e9", rule("cafe\u0301", "kaff ay")))
        assertEquals("off iss", apply("o\uFB03ce", rule("office", "off iss")))
        assertEquals("fye nal", apply("final", rule("\uFB01nal", "fye nal")))
        assertEquals("Her-my-oh-nee", apply("Her\u00ADmione", rule("Hermione", "Her-my-oh-nee")))
        assertEquals("Her\u00ADmione", apply("Her\u00ADmione", rule("Her", "Hur")))
    }

    @Test fun phrasesMatchAcrossALineBreakButNotAParagraph() {
        val rule = rule("New York", "Noo Yawk")
        assertEquals("in Noo Yawk now", apply("in New\nYork now", rule))
        assertEquals("in Noo Yawk now", apply("in New \r\n York now", rule))
        assertEquals("New\n\nYork", apply("New\n\nYork", rule))
    }

    @Test fun scriptsWithoutSpacesCanMatchInsideASentence() {
        assertEquals("我在重慶住。", apply("我在重庆住。", rule("重庆", "重慶")))
        assertEquals("学习sequel语言", apply("学习SQL语言", rule("SQL", "sequel")))
        assertEquals("わたしはとうきょうへ", apply("わたしは東京へ", rule("東京", "とうきょう")))
        assertEquals("서우른 크다", apply("서울은 크다", rule("서울은", "서우른")))
        assertEquals("써울은 크다", apply("서울은 크다", rule("서울", "써울")))
        assertEquals("sequel은", apply("SQL은", rule("SQL", "sequel")))
        assertEquals("가방", apply("가방", rule("가", "나")))
        assertEquals("3月", apply("3月", rule("3", "three")))
    }

    @Test fun numbersAreNotMatchedInsideLargerNumbers() {
        assertEquals("ten, 10.5, 1,10 and ten.", apply("10, 10.5, 1,10 and 10.", rule("10", "ten")))
    }

    @Test fun symbolsReplacedByWordsKeepTheWordsApart() {
        assertEquals("yes or no", apply("yes/no", rule("/", "or")))
        assertEquals("R and D", apply("R&D", rule("&", "and")))
        assertEquals("50 percent", apply("50%", rule("%", "percent")))
        assertEquals("with cheese", apply("w/cheese", rule("w/", "with")))
        assertEquals("well known", apply("well—known", rule("—")))
        assertEquals("cooperate dont", apply("co-operate don't", rule("-"), rule("'")))
    }

    @Test fun anAbbreviationAtTheEndKeepsTheSentenceStop() {
        assertEquals("Apples, pears, etcetera.", apply("Apples, pears, etc.", rule("etc.", "etcetera")))
        assertEquals("“Apples, etcetera.”", apply("“Apples, etc.”", rule("etc.", "etcetera")))
        assertEquals("Doctor Mensah", apply("Dr. Mensah", rule("Dr.", "Doctor")))
        assertEquals("The end dot", apply("The end.", rule(".", "dot")))
    }

    @Test fun presetsLeaveOrdinaryWordsAlone() {
        assertEquals("I said no.", apply("I said no.", preset("no.")))
        assertEquals("See number 5 and number 12.", apply("See No. 5 and no.12.", preset("no.")))
        assertEquals("casino. 5", apply("casino. 5", preset("no.")))
        assertEquals("He is 6 ft. tall", apply("He is 6 ft. tall", preset("ft.")))
        assertEquals("Song featuring Ama", apply("Song ft. Ama", preset("ft.")))
    }

    @Test fun fullySkippedChineseSentencesAreSilent() {
        assertEquals("", apply("「注释」。", rule("注释")))
    }

    @Test fun aNewRuleForATurnedOffWordIsPreviewedAsOn() {
        val off = rule("SQL", "sequel", enabled = false)
        val added = SpeechRulePreview.build("SQL", listOf(off), SpeechRuleDraft("SQL", "letters"), VoiceSettings())
        assertEquals("letters", added.spoken)
        assertTrue(added.includesDraft)
        assertFalse(SpeechRulePreview.build("SQL", listOf(off), SpeechRuleDraft.from(off), VoiceSettings()).includesDraft)
    }

    @Test fun selectionsLoseSurroundingPunctuationButKeepAbbreviations() {
        assertEquals("Hermione", pronunciationFindText(" “Hermione,” "))
        assertEquals("Dr.", pronunciationFindText("Dr."))
        assertEquals("[12]", pronunciationFindText("[12]"))
        assertEquals("New York", pronunciationFindText("New\n York"))
        assertEquals("?!", pronunciationFindText("?!"))
    }
}
