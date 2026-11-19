package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Acceptance row R-39 (spec C: "Truncated generated JSON and nullable amount. Truncation is incomplete; null is omitted
 * during adaptation. No confirmed malformed record."). Through the real read on the device model:
 * - an answer cut off in the middle (both tries) gives no line at all, so the sentence stays for hand work, and nothing
 *   is confirmed;
 * - an answer whose amount is null gives a line with no amount, still proposed (never confirmed), whose synced record
 *   leaves the amount out and fits the shared schema.
 */
class TruncatedReadTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.world(answer: FakeAnswer): Pair<DebugWorld, CoroutineScope> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(answer), config = mutableMapOf("cloud_enabled" to "false"))
        assertTrue(w.core.startShop("cm", "USD"))
        w.core.start()
        advanceUntilIdle()
        assertTrue(w.core.gate.isReady, "the device model is ready")
        return w to scope
    }

    @Test fun aTruncatedAnswerGivesNoLineAndConfirmsNothing() = runTest {
        val note = "Take in waist 2 cm."
        val (w, scope) = world(FakeAnswer("read_note", match = "Take in waist",
            text = """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unst"""))
        val core = w.core
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, note)!!
        advanceUntilIdle()
        val read = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        assertEquals(2, w.engine.calls.count { it.spec.feature == "read_note" }, "a broken answer is asked once more, then left")
        assertEquals(emptyList(), read.lines, "a cut off answer makes no line, not part of one")
        assertTrue(!read.confirmed, "nothing is confirmed")
        assertTrue(read.lines.none { it.status == LineStatus.confirmed }, "no confirmed line")
        scope.cancel()
    }

    @Test fun aNullAmountIsLeftOutAndTheLineIsNotConfirmed() = runTest {
        val note = "Take in waist a little."
        val (w, scope) = world(FakeAnswer("read_note", match = "Take in waist",
            obj = Json.parseToJsonElement("""{"lines":[{"part":"waist","op":"take_in","side":"none","amount":null,"unit":"none","basis":"unstated","quote":"Take in waist a little"}]}""")))
        val core = w.core
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, note)!!
        advanceUntilIdle()
        val read = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        assertEquals(1, read.lines.size, "the line is kept: dropped=${read.dropped}")
        val line = read.lines.single()
        assertEquals(null, line.amount, "the line has no amount")
        assertTrue(line.status != LineStatus.confirmed, "a line with no amount is not confirmed: ${line.status}")
        assertTrue(!read.confirmed, "the fitting is not confirmed")
        when (val r = core.cloudRecord("uid-test", "fitting/$id/${f.id}")) {
            is Core.CloudRecord.Ok -> {
                val lines = r.data["lines"] as JsonArray
                val l = lines.single() as JsonObject
                assertTrue("amount" !in l, "the null amount is left out of the record: $l")
            }
            is Core.CloudRecord.Bad -> fail("the fitting fails its schema: ${r.problems}")
            null -> fail("no record")
        }
        scope.cancel()
    }
}
