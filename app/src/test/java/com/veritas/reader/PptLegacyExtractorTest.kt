package com.veritas.reader

import com.veritas.reader.OldOfficeFile.atom
import com.veritas.reader.OldOfficeFile.box
import com.veritas.reader.OldOfficeFile.document
import com.veritas.reader.OldOfficeFile.entry
import com.veritas.reader.OldOfficeFile.ints
import com.veritas.reader.OldOfficeFile.presentation
import com.veritas.reader.OldOfficeFile.shape
import com.veritas.reader.OldOfficeFile.slide
import com.veritas.reader.OldOfficeFile.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PptLegacyExtractorTest {
    private fun list(kind: Int, vararg entries: ByteArray) = box(0x0FF0, *entries, instance = kind)
    private fun title(words: String) = shape(200, 400, text(0, words))
    private fun read(bytes: ByteArray) = PptLegacyExtractor.extract(bytes).text

    @Test fun oldFilesAreKnownByTheirFirstBytes() {
        assertTrue(PptLegacyExtractor.isPptFile(presentation(document(), emptyList())))
        assertFalse(PptLegacyExtractor.isPptFile(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
    }

    @Test fun slidesComeInTheOrderOfTheList() {
        val file = document(list(0, entry(3, 256), entry(2, 257)))
        assertEquals("[[VERITAS_PAGE:1]]\nFirst\n\n[[VERITAS_PAGE:2]]\nSecond", read(presentation(file, listOf(2 to slide(title("Second")), 3 to slide(title("First"))))))
    }

    @Test fun masterTextAndInnerNamesAreNotRead() {
        val file = document(list(1, entry(9, 1, text(0, "Click to edit Master title style"))), list(0, entry(2, 256)))
        val text = read(presentation(file, listOf(9 to box(0x03F8, atom(0x0FBA, "___PPT10".toByteArray(Charsets.UTF_16LE)), text(0, "Click to edit Master title style")),
            2 to slide(title("Rain"), shape(4_000, 100, text(4, "*"), placeholder = 8)))))
        assertEquals("[[VERITAS_PAGE:1]]\nRain", text)
    }

    @Test fun titleListAndTextBoxKeepTheirKind() {
        val body = text(1, "One\rTwo\u000Bgoes on\rThree")
        val file = document(list(0, entry(2, 256, text(0, "Rain") + body)), list(2, entry(4, 900)))
        val slide = slide(shape(3_000, 400, text(4, "A free text")), shape(1_000, 400, atom(0x0F9E, ints(1)), placeholder = 14), shape(100, 400, atom(0x0F9E, ints(0)), placeholder = 13), notes = 900)
        val notes = box(0x03F0, box(0x040C, box(0xF004, box(0xF00D, text(2, "Say hello")), box(0xF00D, text(4, "3")))))
        val page = PptLegacyExtractor.slides(presentation(file, listOf(2 to slide, 4 to notes))).single()
        assertEquals(listOf(DocBlock.Title("Rain"), DocBlock.ListItem(0, "•", "One"), DocBlock.ListItem(0, "•", "Two\ngoes on"), DocBlock.ListItem(0, "•", "Three"),
            DocBlock.Paragraph("A free text"), DocBlock.Paragraph("Notes: Say hello")), page.blocks)
    }

    @Test fun hiddenSlidesAreLeftOutAndTheOthersKeepTheirNumbers() {
        val file = document(list(0, entry(2, 256), entry(3, 257)))
        assertEquals("[[VERITAS_PAGE:2]]\nShown", read(presentation(file, listOf(2 to slide(title("Hidden"), hidden = true), 3 to slide(title("Shown"))))))
    }

    @Test fun withoutTheListOfSavesSlidesAreReadInFileOrder() {
        val file = document(list(0, entry(2, 256), entry(3, 257)))
        assertEquals("[[VERITAS_PAGE:1]]\nRain\n\n[[VERITAS_PAGE:2]]\nSun", read(presentation(file, listOf(2 to slide(title("Rain")), 3 to slide(title("Sun"))), withEdits = false)))
    }

    @Test fun aProtectedFileSaysSo() {
        for (file in listOf(presentation(document(), emptyList(), token = 0xF3D1C4DF.toInt()), presentation(document(), emptyList(), sessionKey = 5),
            OldOfficeFile.container(mapOf("EncryptedPackage" to ByteArray(10)))))
            assertEquals("This presentation is password-protected. Remove the password, then import it again.",
                assertThrows(IllegalArgumentException::class.java) { PptLegacyExtractor.extract(file) }.message)
    }

    @Test fun aHeaderAloneIsADamagedFile() {
        assertThrows(DamagedDocumentException::class.java) { PptLegacyExtractor.extract(presentation(document(), emptyList()).copyOf(512) + ByteArray(600)) }
    }
}
