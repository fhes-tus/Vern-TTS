package com.veritas.reader

import androidx.compose.runtime.saveable.SaverScope
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VoiceMemoBackupTest {
    private fun note(audio: String?) = ReaderAnnotation("book", 0, AnnotationType.NOTE, createdAt = 1, updatedAt = 1, audioPath = audio)

    @Test fun everyMemoOfANotePointsAtItsRestoredFile() {
        val moved = mapOf("/old/a.m4a" to "/new/1.m4a", "/old/b.m4a" to "/new/2.m4a", "/old/c.m4a" to "/new/3.m4a")
        listOf(null, "/old/a.m4a", "/old/a.m4a||/old/b.m4a", "/old/a.m4a||/old/b.m4a||/old/c.m4a").forEach { audio ->
            val root = JSONObject().put("annotations", JSONArray().put(note(audio).toJson()))
            rebaseVoiceMemos(root, moved)
            val restored = ReaderAnnotation.fromJson(root.getJSONArray("annotations").getJSONObject(0))!!
            assertEquals(note(audio).audioPaths.map(moved::get), restored.audioPaths)
        }
    }

    @Test fun booknotesMemosPointAtTheirRestoredFilesAndOldBackupsHaveNone() {
        val memos = JSONArray().put(JSONObject().put("path", "/old/a.m4a").put("seconds", 4))
        val root = JSONObject().put("documentNoteAudio", JSONArray().put(JSONObject().put("documentId", "book").put("memos", memos)))
        rebaseVoiceMemos(root, mapOf("/old/a.m4a" to "/new/1.m4a"))
        assertEquals("/new/1.m4a", memos.getJSONObject(0).getString("path"))
        val old = JSONObject().put("documents", JSONArray())
        rebaseVoiceMemos(old, emptyMap())
        assertFalse(old.has("documentNoteAudio"))
    }

    @Test fun aLargeValueComesBackWithoutEnteringTheSavedState() {
        val saver = InMemorySaver<MutableList<String>>()
        val value = MutableList(3) { "x".repeat(1_000_000) }
        val saved = with(saver) { SaverScope { true }.save(value) }
        assertSame(value, saver.restore(saved))
        assertNull("After Android ended the process", InMemorySaver<MutableList<String>>().restore(saved))
    }
}
