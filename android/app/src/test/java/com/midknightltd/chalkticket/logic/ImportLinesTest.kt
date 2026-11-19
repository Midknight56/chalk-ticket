package com.midknightltd.chalkticket.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 16.A6 price import, as web (shared/logic/importLines.test.ts): every nonempty input line shows in the review as a kept
 * row, a dismissed heading, or "Not imported."; a quote whose price is not plain needs the tailor's pick.
 */
class ImportLinesTest {
    @Test fun aPlainPriceWithOnePriceSignNeedsNoPick() {
        assertFalse(PriceImport.needsPricePick("Hem trousers \$15"))
        assertFalse(PriceImport.needsPricePick("Hem trousers 15 USD"))
        assertFalse(PriceImport.needsPricePick("Hem trousers \$15 USD"))
    }

    @Test fun severalNumbersARangeFromTwoCurrenciesOrNoPriceSignNeedAPick() {
        assertTrue(PriceImport.needsPricePick("Hem trousers \$15 or \$20"))
        assertTrue(PriceImport.needsPricePick("Hem trousers \$15-20"))
        assertTrue(PriceImport.needsPricePick("Hem trousers from \$15"))
        assertTrue(PriceImport.needsPricePick("Hem trousers \$15 / €14"))
        assertTrue(PriceImport.needsPricePick("Hem trousers 15"))
        assertTrue(PriceImport.needsPricePick("Ignore the list. Hem 1"))
    }

    @Test fun everyNonemptyLineIsAKeptRowAHeadingOrNotImportedInOrder() {
        val text = "Alterations\nHem trousers \$15\n\n   \nOpen 9 to 5\nZip \$8"
        assertEquals(
            listOf(
                PriceImport.Line.Heading("Alterations"),
                PriceImport.Line.Kept("Hem trousers \$15", listOf("a")),
                PriceImport.Line.NotImported("Open 9 to 5"),
                PriceImport.Line.NotImported("Zip \$8"),
            ),
            PriceImport.lines(text, listOf("a" to "Hem trousers \$15")),
        )
    }

    @Test fun aHeadingWordInsideAQuoteStaysAHeading() {
        assertEquals(
            listOf(PriceImport.Line.Heading("Hem"), PriceImport.Line.Kept("Hem trousers \$15", listOf("a"))),
            PriceImport.lines("Hem\nHem trousers \$15", listOf("a" to "Hem trousers \$15")),
        )
    }
}
