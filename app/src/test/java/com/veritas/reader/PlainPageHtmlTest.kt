package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainPageHtmlTest {
    @Test
    fun signsOfHtmlAppearAsTyped() {
        assertTrue("<pre>&lt;b&gt; salt &amp; water</pre>" in PlainPageHtml.text("<b> salt & water\n"))
    }

    @Test
    fun aPoemKeepsItsLinesAndAWrappedFileItsParagraphs() {
        assertTrue("<pre>Roses are red\nViolets are blue\n\nSugar is sweet</pre>" in PlainPageHtml.text("Roses are red\r\nViolets are blue\r\n\r\nSugar is sweet"))
        val line = "The keeper of the light went down to the shore every morning at six"
        val wrapped = List(3) { "$line\n$line\n$line\nand looked." }.joinToString("\n\n")
        val page = PlainPageHtml.text(wrapped)
        assertEquals(3, Regex("<p>").findAll(page).count())
        assertTrue("$line $line $line and looked." in page)
    }

    @Test
    fun aTableKeepsItsFirstRowInView() {
        val page = PlainPageHtml.table(listOf(listOf("Name", "Age"), listOf("A<b", "3"), listOf("Short")))
        assertTrue("<thead><tr><th>Name</th><th>Age</th></tr></thead><tbody><tr><td>A&lt;b</td><td>3</td></tr><tr><td>Short</td><td></td></tr></tbody>" in page)
        assertTrue("position:sticky;top:0" in page)
    }
}
