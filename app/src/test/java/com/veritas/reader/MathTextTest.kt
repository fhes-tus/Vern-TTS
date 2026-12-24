package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MathTextTest {

    @Test fun longerCommandsAndUnknownCommandsRemainIntact() {
        assertEquals("⊆ ← ≤", MathText.beautify("\\subseteq \\leftarrow \\le"))
        assertEquals("\\today \\introduction", MathText.beautify("\\today \\introduction"))
    }

    @Test
    fun `plain prose is untouched`() {
        val prose = "The cat sat on the mat and read 3 books."
        assertEquals(prose, MathText.beautify(prose))
    }

    @Test
    fun `single-char superscripts and subscripts`() {
        assertEquals("x²", MathText.beautify("x^2"))
        assertEquals("H₂O", MathText.beautify("H_2O"))
        assertEquals("aⁿ", MathText.beautify("a^n"))
    }

    @Test
    fun `braced scripts`() {
        assertEquals("x²⁵", MathText.beautify("x^{25}"))
        assertEquals("v₀", MathText.beautify("v_{0}"))
    }

    @Test
    fun `latex commands become unicode`() {
        assertEquals("α + β = γ", MathText.beautify("\\alpha + \\beta = \\gamma"))
        assertEquals("3 × 4 ≤ 20", MathText.beautify("3 \\times 4 \\leq 20"))
        assertEquals("π ≈ 3.14", MathText.beautify("\\pi \\approx 3.14"))
    }

    @Test
    fun `fractions and roots`() {
        assertEquals("(a+b)⁄2", MathText.beautify("\\frac{a+b}{2}"))
        assertEquals("√(x+1)", MathText.beautify("\\sqrt{x+1}"))
    }

    @Test
    fun `dollar delimiters are stripped`() {
        assertEquals("E = mc²", MathText.beautify("\$E = mc^2\$"))
    }

    @Test fun dollarPricesSurviveImportAlongsideInlineMath() {
        val prose = "Pay \$59 or \$79.50."
        assertEquals(prose, MathText.beautify(prose))
        assertEquals("Pay \$59, then calculate x².",
            MathText.beautify("Pay \$59, then calculate \$x^2\$."))
        assertEquals("3 + 4", MathText.beautify("\$3 + 4\$"))
    }

    @Test
    fun `unmappable superscript keeps legible fallback`() {
        // 'abc' has no superscript glyphs → parenthesised caret form, not a crash.
        assertEquals("x^(abc)", MathText.beautify("x^{abc}"))
    }

    @Test
    fun `empty and no-signal strings pass through`() {
        assertEquals("", MathText.beautify(""))
        assertEquals("hello world", MathText.beautify("hello world"))
    }

    @Test
    fun `markdown double-underscore underline is preserved`() {
        // Notes use __word__ for underline — must not be eaten as subscripts.
        assertEquals("__bold__", MathText.beautify("__bold__"))
        assertEquals("__2 items__", MathText.beautify("__2 items__"))
        // A genuine single-underscore subscript still converts.
        assertEquals("H₂O", MathText.beautify("H_2O"))
    }

    @Test fun ordinaryNamesKeepTheirUnderscores() {
        for (name in listOf("temp_ambient", "cold_last_error", "APM_630", "CH_930_Analyzer", "file_1.pdf", "a_1.png",
            "https://x.com/a_2", "IMG_2023", "5_11", "T_ambient", "user_n@mail.com", "P_1_final", "docs/v_2/x", "my_x",
            "C_9_final", "MAX_9", "I_9_form", "WhatsApp_1")) assertEquals(name, MathText.beautify(name))
    }

    @Test fun mathsAndFormulasStillConvert() {
        for ((source, shown) in mapOf("H_2O" to "H₂O", "CO_2" to "CO₂", "H_2SO_4" to "H₂SO₄", "C_6H_12O_6" to "C₆H₁₂O₆",
            "x_1" to "x₁", "x_10" to "x₁₀", "x_12" to "x₁₂", "T_a" to "Tₐ", "x_i" to "x_i", "μ_0" to "μ₀",
            "v_0 = 3" to "v₀ = 3", "(a_1 + a_2)" to "(a₁ + a₂)", "x_n." to "xₙ.")) assertEquals(shown, MathText.beautify(source))
    }

    @Test fun powersTakeTheWholeNumber() {
        for ((source, shown) in mapOf("2^10" to "2¹⁰", "10^-3" to "10⁻³", "5^2+3" to "5²+3", "x^2y" to "x²y"))
            assertEquals(shown, MathText.beautify(source))
        assertEquals("⁻³", MathText.raised("-3"))
        assertNull(MathText.raised("th"))
        assertEquals("₁₀", MathText.lowered("10"))
    }
}
