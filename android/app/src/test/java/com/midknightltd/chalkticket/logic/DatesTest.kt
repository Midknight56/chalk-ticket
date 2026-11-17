package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// T-25 (dates, spec 6n).
class DatesTest {
    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun dueDefaultsTo7DaysOn() {
        assertEquals("2026-11-24", Dates.defaultDue("2026-11-17"))
        assertEquals("2027-01-04", Dates.addDays("2026-12-28", 7))
        assertEquals("2028-02-29", Dates.addDays("2028-02-27", 2))
    }

    @Test
    fun overdueOnlyBeforeTodayAndOnlyOpen() {
        assertFalse(Dates.isOverdue("2026-11-17", "2026-11-17", "fitted"))
        assertTrue(Dates.isOverdue("2026-11-16", "2026-11-17", "fitted"))
        assertFalse(Dates.isOverdue("2026-11-16", "2026-11-17", "picked_up"))
        assertFalse(Dates.isOverdue("2026-11-16", "2026-11-17", "cancelled"))
    }
}
