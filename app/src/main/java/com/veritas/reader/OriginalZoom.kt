package com.veritas.reader

import kotlin.math.abs

/** How pages that are larger than the screen move under the finger. Offsets are those of their graphics layer: 0 is the middle. */
internal object OriginalZoom {
    /** How far something [length] long reaches out of [room] on each side when it is [scale] times as large. */
    fun reach(length: Float, room: Float, scale: Float): Float = maxOf(0f, (length * scale - room) / 2)

    /**
     * Moves a list of pages that is [scale] times as large by [by] on the screen. The list itself scrolls ([scrollBy], in its own
     * size, tells what it took); only what it does not take, before the first page and after the last, moves its picture.
     */
    fun moveList(offset: Float, by: Float, scale: Float, most: Float, scrollBy: (Float) -> Float): Float {
        var at = offset
        var rest = by
        if (at * rest < 0) { val back = if (abs(rest) < abs(at)) rest else -at; at += back; rest -= back }
        rest += scrollBy(-rest / scale) * scale
        return (at + rest).coerceIn(-most, most)
    }

    /** The step to another page when this one is pulled [past] its side; 0 to stay. */
    fun turn(past: Float, enough: Float, rtl: Boolean): Int = when { past <= -enough -> 1; past >= enough -> -1; else -> 0 } * if (rtl) -1 else 1
}
