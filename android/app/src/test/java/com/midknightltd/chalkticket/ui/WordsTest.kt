package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.TestShared
import java.time.ZoneId
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The one and many form and the one date style. */
class WordsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun everyCloudCountryHasAnEnglishName() {
        val countries = Shared.json("rules/cloud-regions.json").getValue("codes").jsonArray
        for (country in countries) {
            val code = country.jsonPrimitive.content
            val key = "country.$code"
            assertTrue(S.has(key) && S(key).length > 2, "Missing country name for $code")
        }
    }

    @Test fun theFooterCountsZeroOneAndTwo() {
        assertEquals("0 lines. 0 pins left. 0 dropped.", S("s6.footer", "lines" to 0, "pins" to 0, "dropped" to 0))
        assertEquals("1 line. 1 pin left. 1 dropped.", S("s6.footer", "lines" to 1, "pins" to 1, "dropped" to 1))
        assertEquals("2 lines. 2 pins left. 2 dropped.", S("s6.footer", "lines" to 2, "pins" to 2, "dropped" to 2))
    }

    @Test fun everyFormGetsItsOneWord() {
        assertEquals("1 pin", S("s4.pinCount", "n" to 1))
        assertEquals("1 line", S("s4.lineCount", "n" to 1))
        assertEquals("1 ticket", S("s19.tickets", "n" to 1))
        assertEquals("{n|pin|pins}", S.fillForms("{n|pin|pins}", emptyMap()), "no value leaves the form as it is")
    }

    @Test fun noStringIsLeftWithAFormAfterFilling() {
        for (k in S.keys) {
            val names = Regex("""\{(\w+)\|""").findAll(S(k)).map { it.groupValues[1] }.toSet()
            val filled = S(k, *names.map { it to 1 }.toTypedArray())
            assertTrue(!Regex("""\{\w+\|""").containsMatchIn(filled), "$k still holds a form: $filled")
        }
    }

    @Test fun datesReadTheSameWay() {
        val z = ZoneId.of("America/Halifax")
        assertEquals("Tue 17 Nov", dayText("2026-11-17", z))
        assertEquals("Tue 17 Nov", dayText("2026-11-17T20:00:00Z", z))
        assertEquals("Tue 17 Nov, 4:00 PM", timeText("2026-11-17T20:00:00Z", z))
    }
}
