package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideFinalStateTest {
    private fun shape(id: Int, text: String) = """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="Box $id"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>"""
    private fun picture(id: Int) = """<p:pic><p:nvPicPr><p:cNvPr id="$id" name="Pic"/></p:nvPicPr><p:blipFill/></p:pic>"""
    private fun effect(kind: String, id: Int, paragraph: Boolean = false) = """<p:par><p:cTn id="9" presetID="1" presetClass="$kind"><p:childTnLst><p:set><p:cBhvr><p:tgtEl>""" +
        (if (paragraph) """<p:spTgt spid="$id"><p:txEl><p:pRg st="0" end="0"/></p:txEl></p:spTgt>""" else """<p:spTgt spid="$id"/>""") + "</p:tgtEl></p:cBhvr></p:set></p:childTnLst></p:cTn></p:par>"
    private fun slide(shapes: String, vararg effects: String) = """<?xml version="1.0"?><p:sld xmlns:a="a" xmlns:p="p"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/></p:nvGrpSpPr>$shapes</p:spTree></p:cSld>""" +
        """<p:timing><p:tnLst><p:par><p:cTn nodeType="mainSeq"><p:childTnLst>${effects.joinToString("")}</p:childTnLst></p:cTn></p:par></p:tnLst><p:bldLst><p:bldP spid="2" grpId="0"/><p:bldP spid="3" grpId="0"/></p:bldLst></p:timing></p:sld>"""

    @Test
    fun whatHasLeftIsHidden() {
        assertEquals(setOf("2"), SlideFinalState.hiddenAtTheEnd(slide(shape(2, "Gone"), effect("entr", 2), effect("exit", 2))))
        assertEquals(emptySet<String>(), SlideFinalState.hiddenAtTheEnd(slide(shape(2, "Back"), effect("exit", 2), effect("entr", 2))))
        assertEquals("one paragraph", emptySet<String>(), SlideFinalState.hiddenAtTheEnd(slide(shape(2, "Stays"), effect("exit", 2, paragraph = true))))
        assertEquals("a picture replaced by another", setOf("4"), SlideFinalState.hiddenAtTheEnd(slide(picture(4) + picture(5), effect("exit", 4), effect("entr", 5))))
    }

    @Test
    fun onlyThatShapeAndItsAnimationsGo() {
        val gone = shape(2, "Gone"); val stays = shape(3, "Stays &amp; more")
        val before = slide(gone + stays, effect("entr", 2), effect("entr", 3), effect("exit", 2))
        val after = SlideFinalState.without(before, setOf("2"))
        assertEquals(before.replace(gone, "").replace(effect("entr", 2), "").replace(effect("exit", 2), "").replace("""<p:bldP spid="2" grpId="0"/>""", ""), after)
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(after.byteInputStream())
        assertEquals(before, SlideFinalState.without(before, emptySet()))
    }

    @Test
    fun aGroupGoesWithAllItsParts() {
        val group = """<p:grpSp><p:nvGrpSpPr><p:cNvPr id="7" name="G"/></p:nvGrpSpPr>${shape(8, "Inside")}</p:grpSp>"""
        val after = SlideFinalState.without(slide(group + shape(3, "Stays"), effect("exit", 7)), setOf("7", "8"))
        assertFalse("Inside" in after); assertFalse("grpSp>" in after); assertTrue("Stays" in after)
    }
}

class SlideStepsTest {
    @Test
    fun slidesThatBuildUpShareAPage() {
        val steps = SlideSteps(listOf(1..1, 2..4, 5..5))
        assertEquals(3, steps.pageCount)
        assertEquals(1, steps.pageOfSlide(3))
        assertEquals(2..4, steps.slides(1))
        assertEquals(2, steps.pageOfSlide(5))
        assertEquals(2, steps.pageOfSlide(99))
    }
}
