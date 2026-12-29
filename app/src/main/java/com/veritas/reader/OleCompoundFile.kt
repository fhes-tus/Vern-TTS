package com.veritas.reader

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The container of old Office files: named streams kept in chains of sectors. */
internal class OleCompoundFile(private val bytes: ByteArray) {
    private class Entry(val name: String, val isStream: Boolean, val start: Int, val size: Long)

    private val data: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val sector: Int
    private val miniSector: Int
    private val miniLimit: Int
    private val table: IntArray
    private val miniTable: IntArray
    private val entries: List<Entry>
    private val miniData: ByteArray

    init {
        if (!isCompound(bytes) || bytes.size < 512) damaged()
        val shift = data.getShort(0x1E).toInt()
        val miniShift = data.getShort(0x20).toInt()
        if (shift !in 9..12 || miniShift !in 4..shift) damaged()
        sector = 1 shl shift
        miniSector = 1 shl miniShift
        miniLimit = int(0x38)
        table = table()
        miniTable = ints(chain(int(0x3C), table))
        entries = entries(chain(int(0x30), table))
        miniData = entries.firstOrNull { it.name == ROOT }?.let { chain(it.start, table) } ?: ByteArray(0)
    }

    fun stream(name: String): ByteArray? {
        val entry = entries.firstOrNull { it.isStream && it.name.equals(name, ignoreCase = true) } ?: return null
        val all = if (entry.size < miniLimit) miniChain(entry.start) else chain(entry.start, table)
        if (entry.size > all.size) damaged()
        return all.copyOf(entry.size.toInt())
    }

    private fun damaged(): Nothing = throw DamagedDocumentException.mainText("PowerPoint")
    private fun int(at: Int): Int = if (at in 0..bytes.size - 4) data.getInt(at) else damaged()
    private fun at(number: Int): Int = ((number + 1L) * sector).let { if (number >= 0 && it < bytes.size) it.toInt() else damaged() }

    /** Which sector follows each one. The first 109 parts of the list stand in the header. */
    private fun table(): IntArray {
        val parts = (0 until 109).map { int(0x4C + it * 4) }.toMutableList()
        var next = int(0x44)
        var left = bytes.size / sector
        while (next >= 0) {
            if (left-- < 0) damaged()
            val start = at(next)
            for (index in 0 until sector / 4 - 1) parts += int(start + index * 4)
            next = int(start + sector - 4)
        }
        val used = parts.filter { it >= 0 }
        if (used.size > bytes.size / sector + 1) damaged()
        return used.flatMap { number -> val start = at(number); List(sector / 4) { int(start + it * 4) } }.toIntArray()
    }

    private fun chain(first: Int, links: IntArray): ByteArray {
        val parts = follow(first, links)
        val output = ByteArray(Math.multiplyExact(parts.size, sector))
        // The last sector of a file may be cut short.
        parts.forEachIndexed { index, number -> val start = at(number); bytes.copyInto(output, index * sector, start, minOf(start + sector, bytes.size)) }
        return output
    }

    private fun miniChain(first: Int): ByteArray {
        val parts = follow(first, miniTable)
        val output = ByteArray(parts.size * miniSector)
        parts.forEachIndexed { index, number ->
            val start = number * miniSector
            if (start + miniSector > miniData.size) damaged()
            miniData.copyInto(output, index * miniSector, start, start + miniSector)
        }
        return output
    }

    private fun follow(first: Int, links: IntArray): List<Int> {
        val parts = mutableListOf<Int>()
        var number = first
        while (number != END && number != FREE) {
            // A chain longer than the table goes round in a circle.
            if (number !in links.indices || parts.size > links.size) damaged()
            parts += number
            number = links[number]
        }
        return parts
    }

    private fun ints(source: ByteArray): IntArray = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN).let { buffer -> IntArray(source.size / 4) { buffer.getInt(it * 4) } }

    private fun entries(directory: ByteArray): List<Entry> {
        val buffer = ByteBuffer.wrap(directory).order(ByteOrder.LITTLE_ENDIAN)
        return (0 until directory.size / 128).mapNotNull { index ->
            val at = index * 128
            val length = (buffer.getShort(at + 0x40).toInt() - 2).coerceIn(0, 62)
            when (directory[at + 0x42].toInt()) {
                2 -> Entry(String(directory, at, length, Charsets.UTF_16LE), true, buffer.getInt(at + 0x74), buffer.getInt(at + 0x78).toLong() and 0xFFFFFFFFL)
                5 -> Entry(ROOT, false, buffer.getInt(at + 0x74), 0)
                else -> null
            }
        }
    }

    companion object {
        private const val END = -2
        private const val FREE = -1
        private const val ROOT = "Root Entry"
        private val MAGIC = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        fun isCompound(bytes: ByteArray): Boolean = bytes.size >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }
    }
}
