package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset

class SyncJoinTest {
    private fun items(vararg all: Pair<String, String>) = all.associate { it.first to JSONObject(it.second) }

    @Test fun eachSideKeepsItsChangesAndDeletionsStay() {
        val base = items("note:1" to "{'title':'A','content':'one','updated':1}", "card:1" to "{'front':'F'}", "card:2" to "{'front':'G','back':'b'}")
        val phone = items("note:1" to "{'title':'B','content':'one two','updated':5}", "card:2" to "{'front':'G','back':'b'}", "card:3" to "{'front':'new'}")
        val pc = items("note:1" to "{'title':'A','content':'three','updated':9}", "card:1" to "{'front':'F'}", "card:2" to "{'front':'G','back':'better'}")
        val joined = SyncJoin.join(phone, pc, base)
        assertEquals(setOf("note:1", "card:2", "card:3"), joined.keys)
        assertEquals("B", joined.getValue("note:1").getString("title"))
        assertEquals("three\n\n———\n\none two", joined.getValue("note:1").getString("content"))
        assertEquals("better", joined.getValue("card:2").getString("back"))
        // Deleted on one side but changed on the other: the change stays.
        assertTrue("card:2" in SyncJoin.join(phone - "card:2", pc, base))
        // Joining again changes nothing.
        assertEquals(joined.toString(), SyncJoin.join(joined, joined, base).toString())
    }

    @Test fun theLatestReadingWinsAndTimeIsNotCountedTwice() {
        val phone = items("place:k" to "{'book':'k','words':'x','part':100,'at':50}", "day:2026-12-01" to "{'opens':3,'usage':10,'ms':5,'read':true}",
            "quiz:q" to "{'best':2,'tries':[{'score':2,'total':3,'at':1}]}", "done:k@2026-12-01" to "{'book':'k','at':1000}")
        val pc = items("place:k" to "{'book':'k','words':'','part':0,'at':99}", "day:2026-12-01" to "{'opens':1,'usage':20,'ms':5,'read':false}",
            "quiz:q" to "{'best':3,'tries':[{'score':3,'total':3,'at':2}]}", "done:k@2026-12-02" to "{'book':'k','at':90000000}")
        val joined = SyncJoin.join(phone, pc, emptyMap())
        // Never opened on the PC: that is not a newer place.
        assertEquals(100, joined.getValue("place:k").getInt("part"))
        val before = items("place:k" to "{'book':'k','words':'w','part':1,'at':1}")
        assertEquals(0, SyncJoin.join(phone, pc, before).getValue("place:k").getInt("part"))
        val day = joined.getValue("day:2026-12-01")
        assertEquals(listOf(3L, 20L, 5L, true), listOf(day.getLong("opens"), day.getLong("usage"), day.getLong("ms"), day.getBoolean("read")))
        assertEquals(3, joined.getValue("quiz:q").getInt("best"))
        assertEquals(2, joined.getValue("quiz:q").getJSONArray("tries").length())
        assertEquals(listOf("done:k@2026-12-01"), joined.keys.filter { it.startsWith("done:") })
    }

    @Test fun listsKeepWhatEitherSideAddedAndDropWhatOneTookOff() {
        fun list(vararg books: String) = mapOf("list:1" to JSONObject().put("books", JSONArray(books.map { JSONObject().put("book", it).put("at", 1) })))
        val joined = SyncJoin.join(list("a", "c"), list("a", "b", "d"), list("a", "b"))
        assertEquals(listOf("a", "c", "d"), joined.getValue("list:1").getJSONArray("books").objects().map { it.getString("book") })
    }

    @Test fun theSameThingMadeOnBothIsOneThing() {
        val phone = items("card:p" to "{'front':'What?','back':'That'}", "mark:g" to "{'book':'k','kind':'bookmark','words':'One two. Three.','note':''}")
        val pc = items("card:c" to "{'front':'what','back':'that'}", "mark:s" to "{'book':'k','kind':'bookmark','words':'Three.','note':''}",
            "mark:t" to "{'book':'k','kind':'bookmark','words':'Four.','note':''}")
        assertEquals(mapOf("card:p" to "card:c"), SyncJoin.twins(phone, pc, emptyMap()))
        assertEquals(setOf("mark:s"), SyncJoin.covered(phone, pc, emptyMap()))
    }

    @Test fun wordsAreFoundWhereSentencesAreCutInOtherPlaces() {
        val finder = WordFinder(listOf("The end.", "It was a long road, and hot.", "…", "We came home.", "The end."))
        assertEquals(1..3, finder.find("a long road and hot. We came", 0))
        assertEquals(4..4, finder.find("The end", 10_000))
        assertEquals(0..0, finder.find("the end", 0))
        assertNull(finder.find("not here", 0))
    }

    @Test fun timeAndNotesOfThePcFitThisPhone() {
        // Two hours that end after midnight are put where the whole of them is on their day.
        val start = Instant.parse("2026-03-01T23:30:00Z").toEpochMilli()
        assertEquals("2026-03-01T22:00:00Z", Instant.ofEpochMilli(SyncLibrary.daySpan("2026-03-01", 7_200_000, start, ZoneOffset.UTC)!!.startedAt).toString())
        assertEquals("text", noteWords("text\n[audio:/a/b.wav]"))
        assertEquals("new\n[audio:/a/b.wav]", noteWithMedia("new", "text\n[audio:/a/b.wav]"))
        assertEquals("#ffe082", SyncLibrary.color("#FFFFE082"))
    }

    @Test fun theLineIsTheSameAsOnThePc() {
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
        // The same numbers stand in sync_link.rs.
        assertEquals("a167a47e929e4e92e487694a6adcaf1d9bc90fbf62ed354ac4cdf17749ab51a1", hex(SyncLink.codeKey("ABCDEFGH2345")))
        val out = ByteArrayOutputStream()
        SyncLine(ByteArrayInputStream(ByteArray(0)), out, ByteArray(32) { 7 }, ByteArray(32) { 1 }, ByteArray(32) { 2 }).send(JSONObject(), "x".toByteArray())
        assertEquals("0000001701ed3b553e4d33897655ef3660cae33d7538008d1734778a", hex(out.toByteArray()))
        assertEquals("ABCDEFGH2345", SyncInvitation.read(" abcd-efgh-2345 ")?.code)
        assertEquals(listOf("10.0.0.2"), SyncInvitation.read("VERN1 ABCDEFGH2345 47823 10.0.0.2")?.addresses)
        assertNull(SyncInvitation.read("hello"))
        assertEquals("0b7f6a50-0000-4000-8000-000000000001", sharedSyncId("card", "0b7f6a50-0000-4000-8000-000000000001"))
    }
}
