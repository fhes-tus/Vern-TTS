package com.veritas.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Books are read where they are, except where the file may vanish without the reader deleting it (21 December 2026). */
class InPlaceOriginalsTest {
    @Test
    fun ordinaryFoldersAreReadInPlace() {
        assertFalse(InPlaceOriginals.isVolatile("/storage/emulated/0/Download/Clear Thinking.pdf"))
        assertFalse(InPlaceOriginals.isVolatile("/storage/emulated/0/Documents/Books/Alice.epub"))
        assertFalse(InPlaceOriginals.isVolatile("/storage/1A2B-3C4D/Books/notes.docx"))
    }

    @Test
    fun messagingAppFoldersKeepACopy() {
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/a.pdf"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/WhatsApp/Media/WhatsApp Documents/a.pdf"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/Telegram/Telegram Documents/b.epub"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/Download/Telegram/b.epub"))
    }

    @Test
    fun appPrivateCacheAndTrashKeepACopy() {
        assertTrue(InPlaceOriginals.isVolatile("/data/user/0/com.veritas.reader/files/x.pdf"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/Android/data/com.other/files/x.pdf"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/.Trash/x.pdf"))
        assertTrue(InPlaceOriginals.isVolatile("/storage/emulated/0/Pictures/.trashed-1700000000-x.pdf"))
    }

    @Test
    fun onlyAbsolutePathsAreInPlace() {
        assertTrue(InPlaceOriginals.isInPlace("/storage/emulated/0/Download/a.pdf"))
        assertFalse(InPlaceOriginals.isInPlace("4f1c.pdf"))
        assertFalse(InPlaceOriginals.isInPlace("content://com.android.providers.downloads.documents/document/12"))
    }
}
