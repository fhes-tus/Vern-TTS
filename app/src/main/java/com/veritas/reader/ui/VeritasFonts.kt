package com.veritas.reader.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.veritas.reader.R
import java.util.concurrent.ConcurrentHashMap

/**
 * The typefaces Veritas can be set in.
 *
 * Distinct font personalities:
 * - SYSTEM: Whatever your phone ships with
 * - GAZETTE: Editorial newsprint slab with bold ink-traps (Bitter)
 * - CRISP: Clean geometric sans with open curves (Outfit)
 * - TYPEWRITER: Fixed-width monospace with authentic draft character (JetBrains Mono)
 * - ATKINSON: Braille Institute high-contrast legibility (Atkinson Hyperlegible)
 */
enum class VeritasUiFont(
    val id: String,
    val label: String,
    val note: String
) {
    SYSTEM("system", "System default", "Times serif reader; device system UI"),
    GAZETTE("gazette", "Gazette", "Editorial newsprint slab with bold ink-traps"),
    CRISP("crisp", "Crisp", "Clean geometric sans with open curves"),
    TYPEWRITER("typewriter", "Typewriter", "Classic Word document & publication serif (Times)"),
    ATKINSON("atkinson", "Atkinson Hyperlegible", "Braille Institute; disambiguates similar letters");

    companion object {
        fun fromId(id: String?): VeritasUiFont = when (id) {
            "gazette", "bitter", "literata", "lora" -> GAZETTE
            "crisp", "outfit" -> CRISP
            "typewriter", "jetbrains_mono", "times", "serif" -> TYPEWRITER
            "atkinson" -> ATKINSON
            "system" -> SYSTEM
            else -> entries.firstOrNull { it.id == id } ?: SYSTEM
        }
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variableFamily(resId: Int): FontFamily = FontFamily(
    Font(resId, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(resId, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(resId, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(resId, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(resId, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(800)))
)

/** The [FontFamily] for a choice, or null to leave Compose on the platform default. */
fun VeritasUiFont.fontFamily(): FontFamily? = when (this) {
    VeritasUiFont.SYSTEM -> null
    VeritasUiFont.GAZETTE -> variableFamily(R.font.bitter_variable)
    VeritasUiFont.CRISP -> variableFamily(R.font.outfit)
    VeritasUiFont.TYPEWRITER -> FontFamily.Serif
    VeritasUiFont.ATKINSON -> FontFamily(
        Font(R.font.atkinson_regular, FontWeight.Normal),
        Font(R.font.atkinson_bold, FontWeight.Bold)
    )
}

/**
 * The face for titles and the names of books. Literata was drawn for reading books; someone who has
 * chosen another app font, such as Atkinson for legibility, keeps that choice everywhere.
 */
fun VeritasUiFont.bookFace(): FontFamily? = when (this) {
    VeritasUiFont.CRISP, VeritasUiFont.SYSTEM -> variableFamily(R.font.literata)
    else -> fontFamily()
}

/** The same face as a file, for pages drawn outside Compose; null for the phone's own serif. */
internal fun VeritasUiFont.bookFontFile(): Int? = when (this) {
    VeritasUiFont.CRISP, VeritasUiFont.SYSTEM -> R.font.literata
    VeritasUiFont.GAZETTE -> R.font.bitter_variable
    VeritasUiFont.ATKINSON -> R.font.atkinson_regular
    VeritasUiFont.TYPEWRITER -> null
}

private data class TypefaceCacheKey(val fontId: String, val weight: Int, val isItalic: Boolean)
private val typefaceCache = ConcurrentHashMap<TypefaceCacheKey, Typeface>()

/** Android [Typeface] for native View rendering (e.g. TextView in ReaderPageItemView). */
fun VeritasUiFont.asTypeface(
    context: Context,
    weight: Int = 450,
    isBold: Boolean = false,
    isItalic: Boolean = false
): Typeface {
    val targetWeight = if (isBold) 700 else weight
    val key = TypefaceCacheKey(this.id, targetWeight, isItalic)
    return typefaceCache.getOrPut(key) {
        when (this) {
            // SYSTEM uses Times (Classic Serif) for the extracted text reader as requested
            VeritasUiFont.SYSTEM -> Typeface.create(Typeface.SERIF, targetWeight, isItalic)
            // TYPEWRITER is wired to Times (Classic Serif) as requested
            VeritasUiFont.TYPEWRITER -> Typeface.create(Typeface.SERIF, targetWeight, isItalic)
            VeritasUiFont.GAZETTE -> variableTypeface(context, R.font.bitter_variable, Typeface.SERIF, targetWeight, isItalic)
            VeritasUiFont.CRISP -> variableTypeface(context, R.font.outfit, Typeface.SANS_SERIF, targetWeight, isItalic)
            VeritasUiFont.ATKINSON -> {
                val res = if (isBold || targetWeight >= 600) R.font.atkinson_bold else R.font.atkinson_regular
                val base = try {
                    ResourcesCompat.getFont(context, res) ?: Typeface.SANS_SERIF
                } catch (_: Exception) {
                    Typeface.SANS_SERIF
                }
                Typeface.create(base, targetWeight, isItalic)
            }
        }
    }
}

/** One file holds every weight and opens at its thinnest: Typeface.create leaves it there, so the weight is set on the font itself. */
private fun variableTypeface(context: Context, file: Int, fallback: Typeface, weight: Int, italic: Boolean): Typeface {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching {
        val font = android.graphics.fonts.Font.Builder(context.resources, file)
            .setFontVariationSettings("'wght' $weight").setWeight(weight).build()
        return Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(font).build())
            .setStyle(android.graphics.fonts.FontStyle(weight, if (italic) android.graphics.fonts.FontStyle.FONT_SLANT_ITALIC else android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
            .setSystemFallback(if (fallback == Typeface.SERIF) "serif" else "sans-serif").build()
    }
    return Typeface.create(runCatching { ResourcesCompat.getFont(context, file) }.getOrNull() ?: fallback, weight, italic)
}

/** Shared app-chrome hierarchy. Reader text keeps its independent font settings. */
private data class Step(val size: Int, val lineHeight: Int, val weight: FontWeight)

private val RAMP = mapOf(
    "displayLarge" to Step(34, 42, FontWeight.SemiBold),
    "displayMedium" to Step(30, 38, FontWeight.SemiBold),
    "displaySmall" to Step(27, 34, FontWeight.SemiBold),
    "headlineLarge" to Step(26, 32, FontWeight.SemiBold),
    "headlineMedium" to Step(23, 30, FontWeight.SemiBold),
    "headlineSmall" to Step(21, 28, FontWeight.SemiBold),
    "titleLarge" to Step(19, 26, FontWeight.SemiBold),
    "titleMedium" to Step(16, 22, FontWeight.Medium),
    "titleSmall" to Step(14, 20, FontWeight.Medium),
    "bodyLarge" to Step(16, 24, FontWeight.Normal),
    "bodyMedium" to Step(14, 20, FontWeight.Normal),
    "bodySmall" to Step(12, 17, FontWeight.Normal),
    "labelLarge" to Step(14, 20, FontWeight.Medium),
    "labelMedium" to Step(12, 16, FontWeight.Medium),
    "labelSmall" to Step(11, 15, FontWeight.Medium)
)

private fun TextStyle.step(role: String, family: FontFamily?): TextStyle {
    val step = RAMP.getValue(role)
    return copy(
        fontFamily = family ?: fontFamily,
        fontSize = step.size.sp,
        lineHeight = step.lineHeight.sp,
        fontWeight = step.weight,
        letterSpacing = if (role.startsWith("display") || role.startsWith("headline")) (-0.25).sp else 0.sp
    )
}

fun veritasTypography(font: VeritasUiFont): Typography {
    val base = Typography()
    val family = font.fontFamily()
    val book = font.bookFace()
    return Typography(
        displayLarge = base.displayLarge.step("displayLarge", book),
        displayMedium = base.displayMedium.step("displayMedium", book),
        displaySmall = base.displaySmall.step("displaySmall", book),
        headlineLarge = base.headlineLarge.step("headlineLarge", book),
        headlineMedium = base.headlineMedium.step("headlineMedium", book),
        headlineSmall = base.headlineSmall.step("headlineSmall", book),
        titleLarge = base.titleLarge.step("titleLarge", book),
        titleMedium = base.titleMedium.step("titleMedium", family),
        titleSmall = base.titleSmall.step("titleSmall", family),
        bodyLarge = base.bodyLarge.step("bodyLarge", family),
        bodyMedium = base.bodyMedium.step("bodyMedium", family),
        bodySmall = base.bodySmall.step("bodySmall", family),
        labelLarge = base.labelLarge.step("labelLarge", family),
        labelMedium = base.labelMedium.step("labelMedium", family),
        labelSmall = base.labelSmall.step("labelSmall", family)
    )
}
