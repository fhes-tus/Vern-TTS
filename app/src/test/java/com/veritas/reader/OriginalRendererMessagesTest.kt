package com.veritas.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalRendererMessagesTest {
    @Test
    fun aPageComesWithItsPictureWordsAndLinks() {
        val page = OriginalMessages.parse("""{"at":"page","page":3,"width":1080,"height":540,"blank":false,"jpeg":"AQID","words":[["Heat",0.1,0.2,0.3,0.1]],
            "links":[["page:4",0,0,0.5,1]],"notes":"Say hello","hidden":true,"pictures":[[0.1,0.2,0.5,1.2]]}""") as OriginalMessage.Page
        assertEquals(3, page.page)
        assertArrayEquals(byteArrayOf(1, 2, 3), page.picture)
        val word = page.words.single()
        assertEquals("Heat", word.text)
        assertEquals(100f, word.left, .1f); assertEquals(100f, word.top, .1f); assertEquals(400f, word.right, .1f); assertEquals(150f, word.bottom, .1f)
        assertEquals("page:4", page.links.single().address)
        assertEquals("Say hello", page.notes)
        assertTrue(page.hidden)
        assertEquals(listOf(PictureBox(.1f, .2f, .5f, 1f)), page.pictures)
        assertNull((OriginalMessages.parse("""{"at":"page","page":0,"width":2,"height":1,"jpeg":"","words":[],"links":[],"notes":null}""") as OriginalMessage.Page).notes)
    }

    @Test
    fun theOtherAnswersAreRead() {
        assertEquals(OriginalMessage.Ready, OriginalMessages.parse("""{"at":"ready"}"""))
        assertEquals(OriginalMessage.Opened(12, false), OriginalMessages.parse("""{"at":"opened","pages":12,"final":false}"""))
        assertEquals(OriginalMessage.Words(1, listOf(PdfPageChar("a", 0f, 0f, 1000f, 1500f)), emptyList()),
            OriginalMessages.parse("""{"at":"words","page":1,"width":1000,"height":1500,"words":[["a",0,0,1,1]],"links":[]}"""))
        assertEquals(OriginalMessage.Failed("draw", 2, "no"), OriginalMessages.parse("""{"at":"failed","what":"draw","page":2,"message":"no"}"""))
        assertEquals(OriginalMessage.Failed("open", null, "no"), OriginalMessages.parse("""{"at":"failed","what":"open","page":null,"message":"no"}"""))
    }

    @Test
    fun aChapterTellsWhatIsTouched() {
        assertEquals(OriginalMessage.Shown(4, "a/b.xhtml"), OriginalMessages.parse("""{"at":"shown","index":4,"path":"a/b.xhtml"}"""))
        assertEquals(OriginalMessage.Tap, OriginalMessages.parse("""{"at":"tap"}"""))
        assertEquals(OriginalMessage.ReadFrom(2, "so it was"), OriginalMessages.parse("""{"at":"readFrom","index":2,"text":"so it was"}"""))
        assertEquals(OriginalMessage.Link("https://example.com/x"), OriginalMessages.parse("""{"at":"link","address":"https://example.com/x"}"""))
        assertEquals(OriginalMessage.Chapter(7), OriginalMessages.parse("""{"at":"chapter","index":7}"""))
        assertEquals(OriginalMessage.Seen(7, "It was late."), OriginalMessages.parse("""{"at":"seen","index":7,"text":"It was late."}"""))
        assertEquals(OriginalMessage.Sideways, OriginalMessages.parse("""{"at":"sideways"}"""))
    }

    @Test
    fun thePageOnScreenIsAskedForFirst() {
        fun request(what: String, page: Int, visible: Boolean) = PageRequest(what, page, 100, visible)
        val waiting = listOf(request("words", 1, false), request("draw", 5, true), request("draw", 6, true), request("draw", 7, true), request("draw", 8, false))
        assertEquals(7, PageRequest.next(waiting)!!.page)
        assertEquals(8, PageRequest.next(waiting.filterNot { it.visible })!!.page)
        assertEquals(1, PageRequest.next(waiting.take(1))!!.page)
        assertNull(PageRequest.next(emptyList()))
    }

    @Test
    fun aBrokenAnswerIsAFailure() {
        listOf("", "{", """{"at":"page","page":1""", """{"at":"other"}""", """{"at":"opened","pages":0,"final":true}""", """{"at":"page","page":1,"width":0,"height":0,"jpeg":"?"}""")
            .forEach { assertTrue(it, OriginalMessages.parse(it) is OriginalMessage.Failed) }
    }
}
