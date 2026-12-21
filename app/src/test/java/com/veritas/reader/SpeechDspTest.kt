package com.veritas.reader

import com.veritas.reader.tts.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SpeechDspTest {
    @Test fun floatingPointHeadroomSurvivesPitchUntilFinalPeakProtection() {
        val input = FloatArray(24000) { (1.8 * sin(2 * PI * 220 * it / 24000)).toFloat() }
        val pitched = PcmPitchShift.apply(input, 24000, 1.2f)
        assertEquals(input.size, pitched.size)
        assertTrue(pitched.any { abs(it) > 1 })
        val pcm = FloatPcmAudio(pitched, 24000).pcm16()
        assertTrue(pcm.all { abs(it.toInt()) <= ceil(PcmPeakLimiter.CEILING * 32768).toInt() })
    }
    @Test fun limiterPreservesQuietSignalsAndExactDurationAcrossArbitraryBlocks() {
        val input = FloatArray(20003) { if (it in 7000..7100) 1.8f else .1f }
        val whole = FloatPcmAudio(input, 24000).pcm16()
        val limiter = PcmPeakLimiter(24000)
        val pieces = input.toList().chunked(137).map { limiter.process(it.toFloatArray()) } + listOf(limiter.finish())
        assertArrayEquals(whole, pieces.fold(ShortArray(0)) { a, b -> a + b })
        assertEquals(input.size, whole.size)
        assertEquals(3277, whole.first().toInt())
        assertTrue(limiter.limitedFrames > 0)
        assertTrue(limiter.finish().isEmpty())
        assertTrue(runCatching { limiter.process(floatArrayOf(0f)) }.isFailure)
    }
}
