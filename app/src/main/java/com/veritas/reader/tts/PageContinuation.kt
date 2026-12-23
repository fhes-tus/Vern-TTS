package com.veritas.reader.tts

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A sentence that runs over a page edge reaches the voice as two pieces. Spoken apart, the first
 * piece ends like a full stop: falling tone, then a pause. These helpers let the buffer speak both
 * pieces as one sentence and cut the audio back into two at the quietest point near the page edge,
 * so each piece keeps its own index for highlights and saved places while the voice runs on.
 */
internal object PageContinuation {
    private const val CLOSERS = "\"'”’»›)]}"
    private const val OPENERS = "\"'“‘«‹([{"
    private const val SOFT_ENDS = ",;—–-"

    /** True when [text] stops without a sentence end, so the words carry on in the next piece. */
    fun endsOpen(text: String): Boolean {
        val last = text.trimEnd().trimEnd { it in CLOSERS }.lastOrNull() ?: return false
        return last !in ".!?…:"
    }

    /** True when [next] reads as the rest of the sentence [text] began. */
    fun continues(text: String, next: String): Boolean {
        if (text.isBlank() || next.isBlank() || !endsOpen(text)) return false
        val first = next.trimStart().trimStart { it in OPENERS }.firstOrNull() ?: return false
        val last = text.trimEnd().trimEnd { it in CLOSERS }.last()
        return first.isLowerCase() || last in SOFT_ENDS
    }

    /** One sentence from both pieces; a word broken by a hyphen at the page edge is mended. */
    fun join(text: String, next: String): String {
        val head = text.trimEnd()
        val tail = next.trimStart()
        val mended = head.length >= 2 && head.last() == '-' && head[head.length - 2].isLetter() &&
            tail.firstOrNull()?.isLowerCase() == true
        return if (mended) head.dropLast(1) + tail else "$head $tail"
    }

    /** Where [next]'s first letter sits in the joined sentence. */
    fun boundary(text: String, next: String): Int = join(text, next).length - next.trimStart().length

    /** Share of the joined sentence that belongs to the first piece. */
    fun firstShare(text: String, next: String): Double =
        (boundary(text, next).toDouble() / join(text, next).length.coerceAtLeast(1)).coerceIn(0.0, 1.0)

    /**
     * Where to cut [samples]: the quietest short frame near [share] of the way through, leaning
     * toward the expected point so a comma pause farther away does not win.
     */
    fun cutPoint(samples: ShortArray, sampleRate: Int, share: Double): Int {
        val n = samples.size
        if (n < 4 || sampleRate <= 0) return (n * share).toInt().coerceIn(0, n)
        val target = (n * share).toInt().coerceIn(0, n)
        val reach = max((n * 0.12).toInt(), sampleRate / 4)
        val frame = max(sampleRate / 100, 1)
        val hop = max(frame / 2, 1)
        val from = max(0, target - reach)
        val to = min(n - frame, target + reach)
        if (to <= from) return target
        var best = target
        var bestScore = Double.MAX_VALUE
        var start = from
        while (start <= to) {
            var sum = 0.0
            for (i in start until start + frame) { val v = samples[i] / 32768.0; sum += v * v }
            val rms = sqrt(sum / frame)
            val centre = start + frame / 2
            val score = (rms + 1e-4) * (1.0 + 1.5 * abs(centre - target).toDouble() / reach)
            if (score < bestScore) { bestScore = score; best = centre }
            start += hop
        }
        return best.coerceIn(0, n)
    }

    /** Both halves, with a few milliseconds of fade at the cut so neither clicks. */
    fun cut(samples: ShortArray, sampleRate: Int, at: Int): Pair<ShortArray, ShortArray> {
        val first = samples.copyOfRange(0, at)
        val second = samples.copyOfRange(at, samples.size)
        val fade = min(max(sampleRate / 200, 1), min(first.size, second.size))
        for (i in 0 until fade) {
            val gain = i.toFloat() / fade
            first[first.size - 1 - i] = (first[first.size - 1 - i] * gain).toInt().toShort()
            second[i] = (second[i] * gain).toInt().toShort()
        }
        return first to second
    }
}
