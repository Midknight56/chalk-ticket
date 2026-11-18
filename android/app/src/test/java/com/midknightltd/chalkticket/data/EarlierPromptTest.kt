package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.ui.Seed
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Spec C line 1315 at the read prompt: on a small chunk the lines whose part words are in the chunk come first. */
class EarlierPromptTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aSmallChunkListsItsOwnPartBeforeTheNewestOthers() = runBlocking {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        val note = "Take in waist 1 cm. Let out seat 1 cm. Take in hip 1 cm. Take in thigh 1 cm. Take in knee 1 cm. Lower rise 1 cm."
        val f = w.core.newFitting(id, note, "manual")!!
        for ((q, part) in listOf("Take in waist 1 cm" to Part.waist, "Let out seat 1 cm" to Part.seat, "Take in hip 1 cm" to Part.hip,
            "Take in thigh 1 cm" to Part.thigh, "Take in knee 1 cm" to Part.knee, "Lower rise 1 cm" to Part.rise)) {
            w.core.upsertLine(id, f.id, Seed.line(w.core, f.noteText, q, part, Op.take_in, Side.none, 1, LineOrigin.manual))
        }
        w.core.workspace.value.fittings[id]!!.first { it.id == f.id }.review!!.clauses.forEach { w.core.markRemark(id, f.id, it.id) }
        w.core.confirmLines(id, f.id)
        val p = w.core.promptFor(id, "Take the waistband in a little more.", small = true)
        val rows = "waist take_in none 1 cm\nthigh take_in none 1 cm\nknee take_in none 1 cm\nrise take_in none 1 cm"
        assertTrue(p.contains("do not repeat them:\n$rows\n", ignoreCase = true), p)
    }
}
