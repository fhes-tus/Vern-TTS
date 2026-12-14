package com.veritas.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.veritas.reader.ui.kit.contrast
import com.veritas.reader.ui.kit.isNeutral
import com.veritas.reader.ui.kit.readableInk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules that keep every screen on one component kit and readable in the Neumorphic pack. */
class VernKitTest {
    private val accents = listOf(0xFFC07318, 0xFFE5A93C, 0xFF4338CA, 0xFFA79BFF, 0xFF00E5FF, 0xFF4078F2, 0xFFF2F2F2, 0xFF111111)
        .map { Color(it) }

    private fun softSchemes(): List<ColorScheme> = accents.flatMap { accent ->
        listOf(veritasSoftScheme(lightColorScheme(primary = accent), false),
            veritasSoftScheme(darkColorScheme(primary = accent), false), veritasSoftScheme(darkColorScheme(primary = accent), true))
    }

    @Test fun settingsSavedWithTheRemovedVernMediaPackOpenInNeumorphic() {
        val saved = ReaderSettings.fromJson(JSONObject("""{"themeId":"system","themePackId":"veritas_media"}"""))
        assertEquals(VeritasThemePackCatalog.NEUMORPHIC, saved.themePackId)
        assertFalse(VeritasThemePackCatalog.packOptions.any { it.second == "Vern Media" })
        assertEquals("one_ui", ReaderSettings.fromJson(JSONObject("""{"themePackId":"one_ui"}""")).themePackId)
    }

    @Test fun neumorphicTextIsReadableOnThePageTheCardAndTheWell() {
        for (scheme in softSchemes()) for (ground in listOf(scheme.background, scheme.surface, scheme.surfaceVariant)) {
            assertTrue("ink ${contrast(scheme.onSurface, ground)}", contrast(scheme.onSurface, ground) >= 7f)
            assertTrue("quiet ${contrast(scheme.onSurfaceVariant, ground)}", contrast(scheme.onSurfaceVariant, ground) >= 4.5f)
        }
    }

    @Test fun neumorphicCardsShareThePageUnlessThePageIsBlack() {
        for (scheme in softSchemes()) {
            if (scheme.background == Color.Black) assertTrue(contrast(scheme.surface, Color.Black) > 1.08f)
            else assertEquals(scheme.background, scheme.surface)
            assertTrue(scheme.background != Color.White)
        }
    }

    @Test fun materialYouAndOneUiAreReadableInEveryColourTheme() {
        for (accent in accents) for (pack in listOf("material_you", "one_ui")) for (amoled in listOf(false, true)) for (base in listOf(
            lightColorScheme(primary = accent, secondary = accent, tertiary = accent), darkColorScheme(primary = accent, secondary = accent, tertiary = accent))) {
            val s = veritasPackColorScheme(base, pack, "midnight", amoled)
            val where = "$pack $accent ${s.background}"
            for (ground in listOf(s.background, s.surface, s.surfaceContainerLowest, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceBright)) {
                assertTrue("ink $where on $ground ${contrast(s.onSurface, ground)}", contrast(s.onSurface, ground) >= 7f)
                assertTrue("quiet $where on $ground ${contrast(s.onSurfaceVariant, ground)}", contrast(s.onSurfaceVariant, ground) >= 4.5f)
            }
            assertTrue("button $where", contrast(s.onPrimary, s.primary) >= 4.5f)
            assertTrue("tab $where", contrast(s.onSecondaryContainer, s.secondaryContainer) >= 4.5f)
            assertTrue("chip $where", contrast(s.onPrimaryContainer, s.primaryContainer) >= 4.5f)
        }
    }

    @Test fun accentTextIsAdjustedOnlyWhenItWouldBeHardToRead() {
        for (accent in accents) for (ground in listOf(Color.White, Color(0xFFFAF7F2), Color(0xFFECEDEF), Color(0xFF141414), Color.Black)) {
            val ink = readableInk(accent, ground)
            assertTrue("$accent on $ground", contrast(ink, ground) >= 4.5f)
            if (contrast(accent, ground) >= 4.5f) assertEquals(accent, ink)
        }
    }

    @Test fun plainSurfacesBecomeCardsAndOwnColoursStay() {
        val scheme = veritasSoftScheme(lightColorScheme(primary = accents[0]), false)
        assertTrue(scheme.isNeutral(scheme.surface))
        assertTrue(scheme.isNeutral(scheme.surfaceVariant.copy(alpha = .5f)))
        assertFalse(scheme.isNeutral(Color.Transparent))
        assertFalse(scheme.isNeutral(scheme.primaryContainer))
        assertFalse(scheme.isNeutral(Color(0xFFFFF59D)))
    }

    @Test fun screensUseTheKitInsteadOfMaterialComponentsAndDrawNoDecorativeBorders() {
        val kit = listOf("Card", "OutlinedCard", "ElevatedCard", "Surface", "Button", "OutlinedButton", "FilledTonalButton", "TextButton",
            "FilledIconButton", "FilledTonalIconButton", "OutlinedIconButton", "ExtendedFloatingActionButton", "FilterChip", "InputChip",
            "AssistChip", "SuggestionChip", "SegmentedButton", "OutlinedTextField", "TextField", "Switch", "RadioButton", "Checkbox",
            "Slider", "LinearProgressIndicator", "ModalBottomSheet", "DropdownMenu", "DropdownMenuItem", "AlertDialog").joinToString("|")
        val material = Regex("""androidx\.compose\.material3\.($kit)(?![A-Za-z])""")
        val neutralBorder = Regex("""BorderStroke\([^\n]*(outlineVariant|onSurfaceVariant)""")
        val root = File("src/main/java/com/veritas/reader")
        assertTrue(root.isDirectory)
        val problems = root.walkTopDown().filter { it.extension == "kt" }
            .filterNot { it.parentFile.name == "kit" || it.name.contains("Widget") || it.name == "VernAdaptiveUi.kt" }
            .flatMap { file ->
                val text = file.readText()
                // A wildcard import would bring Material's version back without naming it.
                val wildcard = if ("import androidx.compose.material3.*" !in text) emptyList() else kit.split("|").filter { name ->
                    Regex("(?<![\\w.])$name\\(").containsMatchIn(text) && !Regex("import [\\w.]+(\\.| as )$name\\b").containsMatchIn(text)
                }.map { "${file.name} uses Material's $it through a wildcard import" }
                wildcard + file.readLines().mapIndexedNotNull { index, line ->
                    if (material.containsMatchIn(line) || neutralBorder.containsMatchIn(line)) "${file.name}:${index + 1} ${line.trim()}" else null
                }
            }.toList()
        assertTrue("Use com.veritas.reader.ui.kit instead:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
