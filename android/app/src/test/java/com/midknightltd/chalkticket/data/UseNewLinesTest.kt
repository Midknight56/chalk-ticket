package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * S6 "Read again" (16.A1 step 12): the new lines wait beside the old ones until "Use new lines"; lines by hand,
 * edited, confirmed or removed are never overwritten, as web's useNewLines.
 */
class UseNewLinesTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun readAgainWaitsForUseNewLinesAndKeepsTheTailorsLines() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope, FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(FakeAnswer("read_note", match = "Take in waist 3 cm",
                obj = Json.parseToJsonElement("""{"lines":[{"part":"waist","op":"take_in","side":"none","amount":3,"unit":"cm","basis":"unstated","quote":"Take in waist 3 cm"}]}"""))),
            config = mutableMapOf("cloud_enabled" to "false"),
        )
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, "Take in waist 3 cm.")!!
        advanceUntilIdle()
        fun lines() = core.workspace.value.fittings[id]!!.first { it.id == f.id }.lines
        val first = lines().single()
        // The tailor adds a line by hand.
        val mine = first.copy(id = core.newId(), origin = LineOrigin.manual, status = LineStatus.confirmed, sourceClauseIds = null)
        assertTrue(core.upsertLine(id, f.id, mine))

        core.readAgain(id, f.id)
        advanceUntilIdle()
        assertEquals(listOf(first.id, mine.id), lines().map { it.id }, "the draft is untouched until Use new lines")
        assertEquals(1, core.proposals.value[f.id]?.lines?.size)

        assertTrue(core.useNewLines(id, f.id))
        val after = lines()
        assertEquals(2, after.size)
        assertTrue(after.any { it.id == mine.id }, "the line by hand stays")
        assertTrue(after.none { it.id == first.id }, "the old model proposal gave way")
        val fresh = after.first { it.id != mine.id }
        assertNotEquals(first.id, fresh.id)
        val clauses = core.workspace.value.fittings[id]!!.first { it.id == f.id }.review!!.clauses
        assertTrue(clauses.any { fresh.id in it.lineIds }, "the new line is linked to its clause")
        assertTrue(clauses.none { first.id in it.lineIds })
        assertEquals(null, core.proposals.value[f.id])
        scope.cancel()
    }
}
