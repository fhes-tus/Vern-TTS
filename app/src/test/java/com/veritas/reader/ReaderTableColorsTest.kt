package com.veritas.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.veritas.reader.ui.kit.contrast
import com.veritas.reader.ui.screens.readerTableColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTableColorsTest {
    private val light = listOf(lightColorScheme(), lightColorScheme(primary = Color(0xFF6750A4)))
    private val dark = listOf(darkColorScheme(), darkColorScheme(primary = Color(0xFFA79BFF)), veritasDarkSurfaceScheme(darkColorScheme(), true))

    private fun check(what: String, ink: Color, on: Color) {
        val seen = contrast(ink.compositeOver(on), on)
        assertTrue("$what: $seen", seen >= 4.5f)
    }

    @Test fun theWordsOfATableAreReadableOnItsCardOnEveryPaperByDayAndNight() {
        for (scheme in light + dark) for (tone in PaperToneMode.entries) {
            val at = "$tone, dark theme ${scheme in dark}, accent ${scheme.primary}"
            val colors = readerTableColors(scheme, tone)
            val card = colors.card.compositeOver(readerPaperColors(scheme, tone).first)
            check("cells, $at", colors.ink, card)
            check("accent, $at", colors.accent, card)
            check("header row, $at", colors.accent, colors.header.compositeOver(card))
            check("Skip Table and Open original, $at", colors.accent, scheme.primary.copy(alpha = 0.12f).compositeOver(card))
        }
    }

    @Test fun atNightTheViewSwitchAndTheSpokenCellAreReadableToo() {
        for (scheme in dark) for (tone in PaperToneMode.entries) {
            val at = "$tone, accent ${scheme.primary}"
            val colors = readerTableColors(scheme, tone)
            val card = colors.card.compositeOver(readerPaperColors(scheme, tone).first)
            val switch = colors.switch.compositeOver(card)
            check("other view, $at", colors.otherView, switch)
            check("shown view, $at", colors.shownView, scheme.primary.copy(alpha = 0.22f).compositeOver(switch))
            check("spoken cell, $at", colors.spoken, spoken(scheme, card))
        }
    }

    @Test fun theViewSwitchIsMadeFromTheCardWhenThePaperIsUnlikeTheTheme() {
        for ((schemes, tones) in listOf(light to listOf(PaperToneMode.DARK),
            dark to listOf(PaperToneMode.NATURAL_WHITE, PaperToneMode.WARM_SEPIA))) for (scheme in schemes) for (tone in tones) {
            val at = "$tone, accent ${scheme.primary}"
            val colors = readerTableColors(scheme, tone)
            val card = colors.card.compositeOver(readerPaperColors(scheme, tone).first)
            // A see-through theme grey would be swapped for the theme's own card colour by the kit.
            assertEquals("solid, $at", 1f, colors.switch.alpha)
            assertTrue("near the card, $at", contrast(colors.switch, card) < 1.6f)
            check("other view, $at", colors.otherView, colors.switch)
            check("shown view, $at", colors.shownView, scheme.primary.copy(alpha = 0.22f).compositeOver(colors.switch))
        }
    }

    private fun spoken(scheme: ColorScheme, card: Color) =
        scheme.primary.copy(alpha = 0.22f).compositeOver(scheme.primary.copy(alpha = 0.18f).compositeOver(card))

    @Test fun agedPaperKeepsItsDayLookAndIsALighterBrownThanThePageAtNight() {
        val day = readerTableColors(light.first(), PaperToneMode.AGED_PAPER)
        assertEquals(listOf(Color(0xFFE0CEA6), Color(0xFF8D6E63).copy(alpha = 0.25f), Color(0xFF8D6E63).copy(alpha = 0.12f), Color(0xFF34261A)),
            listOf(day.card, day.line, day.header, day.ink))
        val (page, ink) = readerPaperColors(dark.first(), PaperToneMode.AGED_PAPER)
        val night = readerTableColors(dark.first(), PaperToneMode.AGED_PAPER)
        assertTrue(night.card.luminance() > page.luminance() && night.card.luminance() < .05f)
        assertEquals(ink, night.ink)
    }
}
