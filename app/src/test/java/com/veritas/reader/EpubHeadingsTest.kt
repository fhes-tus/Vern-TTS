package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubHeadingsTest {
    @Test fun theContentsTitleIsNotRepeatedWhenThePageSaysItInParts() {
        val out = EpubHeadings.withoutRepeats("Chapter V. THE ISLAND COME TRUE",
            listOf("# Chapter V.", "# THE ISLAND COME TRUE", "Feeling that Peter was on his way back, the Neverland had again woke into life."))
        assertEquals(listOf("# Chapter V.", "# THE ISLAND COME TRUE", "Feeling that Peter was on his way back, the Neverland had again woke into life."), out)
    }

    @Test fun aNumberedPlaceholderTitleGivesWayToThePagesOwnHeading() {
        val out = EpubHeadings.withoutRepeats("Chapter 6", listOf("# Chapter V. THE ISLAND COME TRUE", "# Chapter V.", "# THE ISLAND COME TRUE", "Text."))
        assertEquals(listOf("# Chapter V. THE ISLAND COME TRUE", "Text."), out)
    }

    @Test fun aTitleMissingFromThePageIsKept() {
        assertEquals(listOf("# Preface", "This book was written slowly."), EpubHeadings.withoutRepeats("Preface", listOf("This book was written slowly.")))
    }
}
