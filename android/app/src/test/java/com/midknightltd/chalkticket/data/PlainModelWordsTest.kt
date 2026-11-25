package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.ai.PriceLine
import com.midknightltd.chalkticket.logic.PriceCheck
import com.midknightltd.chalkticket.logic.TestShared
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

/**
 * A phone model answered "1. **Circle**" and a screen showed the marks (Pixel, 25 Nov 2026). What a model writes in its
 * own words is taken in as plain text (kit plainAnswer): a price list row's name here, the customer copy's sentences in
 * CustomerCopyTest. The
 * quotes from the person's own note or list stay as typed.
 */
class PlainModelWordsTest {
    @Before fun setUp() = TestShared.install()

    @Test fun aPriceRowsNameIsPlainAndItsQuoteStays() {
        val quote = "Hem trousers \$18"
        val r = PriceCheck.check(listOf(PriceLine("**Hem** *trousers*", "trousers", "leg_hem", "shorten", 18.0, quote)), quote, 2)
        assertEquals(listOf("Hem trousers" to quote), r.rows.map { it.label to it.quote })
    }
}
