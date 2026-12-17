package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeBackUpTest {
    @Test fun backsUpToTheStartOfEarlierWords() {
        val text = "The road was quiet tonight."
        val atQuiet = text.indexOf("quiet")
        assertEquals(text.indexOf("road"), backUpWords(text, atQuiet, 2))
        assertEquals(atQuiet, backUpWords(text, atQuiet + 2, 1))
        assertEquals(0, backUpWords(text, 4, 5))
    }
}
