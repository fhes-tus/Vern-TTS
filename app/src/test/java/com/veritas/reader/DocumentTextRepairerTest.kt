package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTextRepairerTest {

    @Test
    fun `repairPseudoTables restores corrupted Atomic Habits text to clean paragraphs`() {
        val corrupted = """
            | me | to | a | larger | hospital | in | Cincinnati. |
            | I | was | rolled | out | of | the | emergency | room | doors | and | toward | the |
            | helipad | across | the | street. | The | stretcher | rattled | on | a | bumpy |
            sidewalk | as |
            | one | nurse | pushed | me | along | while | another | pumped | each | breath |
            into | me |
            | by | hand. | My | mother, | who | had | arrived | at | the | hospital | a | few |
            moments |
            | before, | climbed | into | the | helicopter | beside | me. | I | remained |
            unconscious |
            | and | unable | to | breathe | on | my | own | as | she | held | my | hand | during |
            the |

            flight.
        """.trimIndent()

        val repaired = DocumentTextRepairer.repairPseudoTables(corrupted)

        // Must NOT contain any pipe symbols
        assertFalse("Repaired text must not contain pipe symbols", repaired.contains("|"))

        // Must restore continuous running sentences
        assertTrue("Must contain restored Cincinnati sentence", repaired.contains("me to a larger hospital in Cincinnati."))
        assertTrue(
            "Must merge wrapped lines into smooth paragraph",
            repaired.contains("I was rolled out of the emergency room doors and toward the helipad across the street. The stretcher rattled on a bumpy sidewalk as one nurse pushed me along while another pumped each breath into me by hand. My mother, who had arrived at the hospital a few moments before, climbed into the helicopter beside me. I remained unconscious and unable to breathe on my own as she held my hand during the flight.")
        )
    }

    @Test
    fun `repairPseudoTables leaves real markdown tables untouched`() {
        val realTable = """
            # Summary Table

            | Header 1 | Header 2 | Header 3 |
            | --- | --- | --- |
            | Value A | Value B | Value C |
            | Value D | Value E | Value F |

            This is regular text following the table.
        """.trimIndent()

        val repaired = DocumentTextRepairer.repairPseudoTables(realTable)

        assertTrue("Real markdown table with divider must be preserved", repaired.contains("| Header 1 | Header 2 | Header 3 |"))
        assertTrue("Real table divider must be preserved", repaired.contains("| --- | --- | --- |"))
    }

    @Test fun `a book with real tables is left exactly as it is`() {
        val book = """
            [[VERITAS_PAGE:1]]
            CHAPTER ONE

            METHODS AND MATERIALS

            • Soil holds water
              ◦ Clay soil
            1. First step

            | Item | Qty | Price |
            | --- | --- | --- |
            | Apple | 5 | 2.50 |
            | Banana | 10 | 3.00 |

            | Yes | No |
            | No | Yes |

            | One | row | only |

            Wrapped line without a stop
            goes on here.
        """.trimIndent()
        assertEquals(book, DocumentTextRepairer.repairPseudoTables(book))
    }

    @Test fun `only the damaged paragraph is mended`() {
        val before = "CHAPTER ONE\n\nMETHODS\n\n| Item | Qty |\n| --- | --- |\n| Apple | 5 |\n\n"
        val after = "\n\n• Soil\n  ◦ Clay\n\nLAST"
        val damaged = "| me | to | a | larger |\n| hospital | in | the | big | city. |"
        assertEquals(before + "me to a larger hospital in the big city." + after,
            DocumentTextRepairer.repairPseudoTables(before + damaged + after))
    }
}
