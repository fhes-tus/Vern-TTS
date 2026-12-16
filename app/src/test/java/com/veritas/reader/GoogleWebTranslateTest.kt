package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleWebTranslateTest {
    @Test fun readsEverySentenceOfTheReply() {
        val reply = """[[["Hola. ","Hello. ",null,null,10],["¿Cómo estás?","How are you?",null,null,10]],null,"en"]"""
        assertEquals("Hola. ¿Cómo estás?", GoogleWebTranslate.parse(reply))
    }

    @Test fun longTextIsSplitAtSpacesUnderTheLimit() {
        val text = (1..2000).joinToString(" ") { "word$it" }
        val pieces = GoogleWebTranslate.pieces(text)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.length <= 4000 })
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.dropLast(1).all { it.endsWith(" ") })
    }
}
