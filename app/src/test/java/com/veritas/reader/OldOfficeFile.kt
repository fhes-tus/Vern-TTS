package com.veritas.reader

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Builds small OLE files and PowerPoint records for the tests. */
internal object OldOfficeFile {
    const val SECTOR = 512
    fun ints(vararg values: Int): ByteArray = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach(::putInt) }.array()
    fun shorts(vararg values: Int): ByteArray = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putShort(it.toShort()) } }.array()

    /** Sector 0 is the allocation table, 1 the directory, 2 the small table, 3 the small streams; the others follow. [small] stays below 4,096 bytes. */
    fun container(large: Map<String, ByteArray>, small: Map<String, ByteArray> = emptyMap(), spoil: (IntArray) -> Unit = {}): ByteArray {
        val table = IntArray(SECTOR / 4) { -1 }.also { it[0] = -3; it[1] = -2; it[2] = -2 }
        val directory = ByteArrayOutputStream()
        fun entry(name: String, type: Int, start: Int, size: Int) {
            val text = name.toByteArray(Charsets.UTF_16LE)
            directory.write(ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(text); putShort(0x40, (text.size + 2).toShort()); put(0x42, type.toByte()); putInt(0x74, start); putInt(0x78, size)
            }.array())
        }
        val miniTable = IntArray(SECTOR / 4) { -1 }
        val mini = ByteArrayOutputStream()
        val smallStarts = small.mapValues { (_, content) ->
            val start = mini.size() / 64; val count = (content.size + 63) / 64
            for (index in 0 until count) miniTable[start + index] = if (index == count - 1) -2 else start + index + 1
            mini.write(content.copyOf(count * 64)); start
        }
        val body = ByteArrayOutputStream()
        fun place(content: ByteArray): Int {
            val start = 3 + body.size() / SECTOR; val count = (content.size + SECTOR - 1) / SECTOR
            for (index in 0 until count) table[start + index] = if (index == count - 1) -2 else start + index + 1
            body.write(content.copyOf(count * SECTOR)); return start
        }
        entry("Root Entry", 5, if (mini.size() == 0) -2 else place(mini.toByteArray()), mini.size())
        smallStarts.forEach { (name, start) -> entry(name, 2, start, small.getValue(name).size) }
        large.forEach { (name, content) -> val padded = content.copyOf(maxOf(4_096, content.size)); entry(name, 2, place(padded), padded.size) }
        spoil(table)
        val header = ByteBuffer.allocate(SECTOR).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()))
            putShort(0x1E, 9); putShort(0x20, 6); putInt(0x2C, 1); putInt(0x30, 1); putInt(0x38, 4_096); putInt(0x3C, 2); putInt(0x40, 1); putInt(0x44, -2)
            for (index in 0 until 109) putInt(0x4C + index * 4, if (index == 0) 0 else -1)
        }.array()
        return header + ints(*table) + directory.toByteArray().copyOf(SECTOR) + ints(*miniTable) + body.toByteArray()
    }

    fun atom(type: Int, content: ByteArray = ByteArray(0), instance: Int = 0): ByteArray = shorts(instance shl 4, type) + ints(content.size) + content
    fun box(type: Int, vararg records: ByteArray, instance: Int = 0): ByteArray = records.fold(ByteArray(0)) { all, record -> all + record }.let { shorts(instance shl 4 or 0xF, type) + ints(it.size) + it }
    fun text(kind: Int, text: String): ByteArray = atom(0x0F9F, ints(kind)) + atom(0x0FA0, text.toByteArray(Charsets.UTF_16LE))

    /** A shape at a place of the slide (5,760 by 4,320) with [content] in its text box. */
    fun shape(top: Int, left: Int, content: ByteArray, placeholder: Int? = null): ByteArray = box(0xF004, atom(0xF010, shorts(top, left, left + 2_000, top + 400)),
        if (placeholder == null) ByteArray(0) else box(0xF011, atom(0x0BC3, ints(0) + byteArrayOf(placeholder.toByte(), 0, 0, 0))), box(0xF00D, content))

    fun slide(vararg shapes: ByteArray, notes: Int = 0, hidden: Boolean = false): ByteArray = box(0x03EE, atom(0x03EF, ints(0, 0, 0, 0, notes, 0)),
        if (hidden) atom(0x03F9, ints(0, 0) + shorts(0, 4, 0, 0)) else ByteArray(0), box(0x040C, box(0xF002, box(0xF003, box(0xF004), *shapes))))

    /** [stored]: persist number to object, in file order. [document] is the object with number 1. */
    fun presentation(document: ByteArray, stored: List<Pair<Int, ByteArray>>, token: Int = 0xE391C05F.toInt(), sessionKey: Int? = null, withEdits: Boolean = true): ByteArray {
        var stream = ByteArray(0)
        val places = mutableListOf<Pair<Int, Int>>()
        for ((number, content) in stored + (1 to document)) { places += number to stream.size; stream += content }
        val directory = stream.size
        stream += atom(0x1772, places.fold(ByteArray(0)) { all, (number, at) -> all + ints(1 shl 20 or number, at) })
        val edit = stream.size
        stream += atom(0x0FF5, ints(0, 0, 0, directory, 1, 9, 0) + (sessionKey?.let { ints(it) } ?: ByteArray(0)))
        return container(mapOf("PowerPoint Document" to stream), if (withEdits) mapOf("Current User" to atom(0x0FF6, ints(20, token, edit, 0, 0))) else emptyMap())
    }

    fun document(vararg lists: ByteArray): ByteArray = box(0x03E8, atom(0x03E9, ints(5_760, 4_320)), *lists)
    /** The texts of a slide that its text boxes refer to stand behind its entry. */
    fun entry(persist: Int, id: Int, texts: ByteArray = ByteArray(0)): ByteArray = atom(0x03F3, ints(persist, 0, 0, id, 0)) + texts
}
