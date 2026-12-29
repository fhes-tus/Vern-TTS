package com.veritas.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class OleCompoundFileTest {
    private val large = ByteArray(5_000) { (it % 251).toByte() }
    private val small = ByteArray(150) { it.toByte() }

    @Test fun streamsOfBothSizesAreRead() {
        val file = OleCompoundFile(OldOfficeFile.container(mapOf("PowerPoint Document" to large), mapOf("Current User" to small)))
        assertArrayEquals(large, file.stream("PowerPoint Document"))
        assertArrayEquals(small, file.stream("Current User"))
        assertNull(file.stream("WordDocument"))
    }

    @Test(timeout = 5_000) fun chainsThatLoopOrLeaveTheFileAreDamage() {
        for (wrong in listOf(3, 90, 1_000_000)) assertThrows(DamagedDocumentException::class.java) {
            OleCompoundFile(OldOfficeFile.container(mapOf("PowerPoint Document" to large)) { it[5] = wrong }).stream("PowerPoint Document")
        }
    }

    @Test fun aFileCutShortIsDamaged() {
        val file = OldOfficeFile.container(mapOf("PowerPoint Document" to large))
        for (length in listOf(8, 512, 700, 2_100)) assertThrows("$length", DamagedDocumentException::class.java) { OleCompoundFile(file.copyOf(length)).stream("PowerPoint Document") }
    }
}
