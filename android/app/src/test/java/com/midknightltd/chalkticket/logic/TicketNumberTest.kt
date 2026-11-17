package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// T-18 (ticket numbers, spec 6i).
class TicketNumberTest {
    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun usesThe30SignAlphabetWithNoVowelsAndNoL() {
        assertEquals("0123456789BCDFGHJKMNPQRSTVWXYZ", TicketNumber.NUMBER_SIGNS)
        assertEquals(30, TicketNumber.NUMBER_SIGNS.length)
        val rx = Regex("""^[0-9BCDFGHJKMNPQRSTVWXYZ]{4}$""")
        for (i in 0 until 200) {
            val num = TicketNumber.newNumber(emptySet())
            assertTrue(rx.matches(num), "Expected '$num' to match $rx")
        }
    }

    @Test
    fun drawsAgainWhenTheNumberIsTaken() {
        val seq = listOf(0, 0, 0, 0, 0, 0, 0, 1)
        var i = 0
        val n = TicketNumber.newNumber(setOf("0000")) { seq[i++] }
        assertEquals("0001", n)
    }

    @Test
    fun r17GoesOnTheTicketMadeLater() {
        val d = TicketNumber.duplicateNumbers(
            listOf(
                TicketRef(id = "a", number = "7K3Q", createdAt = "2026-11-17T10:00:00.000Z", state = "fitted"),
                TicketRef(id = "b", number = "7K3Q", createdAt = "2026-11-17T11:00:00.000Z", state = "draft"),
                TicketRef(id = "c", number = "B2C9", createdAt = "2026-11-17T12:00:00.000Z", state = "draft"),
                TicketRef(id = "d", number = "B2C9", createdAt = "2026-11-17T13:00:00.000Z", state = "picked_up")
            )
        )
        assertEquals(setOf("b"), d)
    }
}
