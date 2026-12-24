package com.veritas.reader

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Small documents made in test code, and the readers opened on them. */
internal fun zipOf(vararg entries: Pair<String, String>): ByteArray = zipOfBytes(*entries.map { it.first to it.second.toByteArray() }.toTypedArray())

internal fun zipOfBytes(vararg entries: Pair<String, ByteArray>, stored: Set<String> = emptySet()): ByteArray {
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        for ((name, body) in entries) {
            zip.putNextEntry(ZipEntry(name).apply {
                if (name in stored) { method = ZipEntry.STORED; size = body.size.toLong(); crc = CRC32().apply { update(body) }.value }
            })
            zip.write(body)
            zip.closeEntry()
        }
    }
    return output.toByteArray()
}

internal fun fileOf(bytes: ByteArray): File = File.createTempFile("vern_test", ".zip").apply { deleteOnExit(); writeBytes(bytes) }

internal fun DocxDocumentParser.parse(bytes: ByteArray, title: String, includeImages: Boolean = true): DocxDocument =
    parse(fileOf(bytes), title, includeImages)
internal fun EpubDocumentParser.parse(bytes: ByteArray, title: String, includeImages: Boolean = true): EpubBook =
    parse(fileOf(bytes), title, includeImages)
internal fun PptxExtractor.parseDeck(bytes: ByteArray, includeSpeakerNotes: Boolean): PptxDeck = parseDeck(fileOf(bytes), includeSpeakerNotes)
