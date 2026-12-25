package com.veritas.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PictureScannerTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aPhoneThatCannotReadPicturesStillGetsTheBook() = runBlocking {
        val line = SeenLine("Words", SlideBox.WHOLE, .9f)
        val jobs = listOf("1", "2").map { PictureScanner.Job(it, it.toInt(), emptyList(), null) }
        val seen = PictureScanner.scanAll(folder.newFolder(), folder.newFile(), jobs, { _, _ -> }) { job ->
            if (job.key == "1") error("Failed to load deprecated vision dynamite module")
            listOf(line)
        }
        assertEquals(mapOf("1" to emptyList(), "2" to listOf(line)), seen)
    }
}
