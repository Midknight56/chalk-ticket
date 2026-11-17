package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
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
import kotlin.test.assertTrue
import kotlin.test.fail

/** A note read on the device model, end to end: the lines link to the fitting's own clauses and the record syncs. */
class ReadFlowTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun answer(quote: String, part: String, op: String, side: String, cm: Int) = FakeAnswer(
        "read_note", match = quote,
        obj = Json.parseToJsonElement("""{"lines":[{"part":"$part","op":"$op","side":"$side","amount":$cm,"unit":"cm","basis":"unstated","quote":"$quote"}]}"""),
    )

    @Test fun aDeviceReadMakesLinesThatFitTheSchema() = runTest {
        // A plain child scope: advanceUntilIdle runs it, which it does not do for backgroundScope.
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope, FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(answer("Shorten left leg 2 cm", "leg_hem", "shorten", "left", 2), answer("Take in waist 3 cm", "waist", "take_in", "none", 3)),
            config = mutableMapOf("cloud_enabled" to "false"),
        )
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        assertTrue(core.gate.isReady, "the device model is ready")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, "Shorten left leg 2 cm. Take in waist 3 cm.")!!
        advanceUntilIdle()
        val read = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        assertEquals(2, read.lines.size, "both clauses read; calls=${w.engine.calls.map { it.spec }} progress=${core.reads.value[id]} dropped=${read.dropped}")
        assertEquals("device", read.readBy)
        val ids = read.review!!.clauses.map { it.id }.toSet()
        for (l in read.lines) assertTrue(l.sourceClauseIds.orEmpty().isNotEmpty() && ids.containsAll(l.sourceClauseIds!!), "line links a stored clause: ${l.sourceClauseIds}")
        when (val r = core.cloudRecord("uid-test", "fitting/$id/${f.id}")) {
            is Core.CloudRecord.Ok -> Unit
            is Core.CloudRecord.Bad -> fail("the read fitting fails its schema: ${r.problems}")
            null -> fail("no record")
        }
        scope.cancel()
    }
}
