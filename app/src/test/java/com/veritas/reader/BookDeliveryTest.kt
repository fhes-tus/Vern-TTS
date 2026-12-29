package com.veritas.reader

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BookDeliveryTest {
    @Test fun onlyBooksWithAnotherSpeedThanTheGeneralOneKeepTheirOwn() {
        val raw = """{"same":{"rate":1.2000000476837158,"pitch":1},"faster":{"rate":1.5,"pitch":1},"deeper":{"rate":1.2,"pitch":0.9},"broken":3}"""
        assertEquals(setOf("faster", "deeper"), JSONObject(keepOwnSpeeds(raw, 1.2f, 1f)).keys().asSequence().toSet())
        assertEquals("{}", keepOwnSpeeds("not json", 1f, 1f))
    }
}
