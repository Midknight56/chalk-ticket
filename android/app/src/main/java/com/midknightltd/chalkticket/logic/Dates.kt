package com.midknightltd.chalkticket.logic

import java.time.LocalDate
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Dates (spec 6n). A date is "YYYY-MM-DD" in the device's calendar; arithmetic is on whole days. */
object Dates {
    fun addDays(date: String, days: Long): String {
        return LocalDate.parse(date).plusDays(days).toString()
    }

    fun defaultDue(today: String): String = addDays(today, 7)

    fun isOverdue(due: String, today: String, state: String): Boolean {
        val openStates = Shared.json("rules/enums.json").getValue("OPEN_STATES").jsonArray.map { it.jsonPrimitive.content }
        return due < today && state in openStates
    }

    /** Today in the device's own calendar. */
    fun todayLocal(now: LocalDate = LocalDate.now()): String = now.toString()
}
