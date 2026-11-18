package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Spec 5e and 16.A3: the second reader runs after Confirm lines, in the cloud, and only advises. */
class SecondReaderTest {
    @BeforeTest fun setUp() = TestShared.install()

    // One test instance per test: a test may set its own note before confirmed().
    private var note = "Shorten left leg 2 cm."
    private var quote = "Shorten left leg 2 cm"
    private var tailorConfirmedMeaning: Boolean? = null

    private fun second(op: String = "shorten", cm: Int = 2, part: String = "leg_hem") = FakeAnswer(
        "second_read",
        obj = Json.parseToJsonElement("""{"lines":[{"part":"$part","op":"$op","side":"left","amount":$cm,"unit":"cm","basis":"unstated","quote":"$quote"}]}"""),
    )

    /** The second reader found nothing: the tailor's line is "missing" from its reading. */
    private fun secondEmpty() = FakeAnswer("second_read", obj = Json.parseToJsonElement("""{"lines":[]}"""))

    private class Run(val scope: CoroutineScope, val w: DebugWorld, val id: String, val fid: String)

    /** A shop, a ticket and one fitting with the tailor's line, confirmed. The sheet answers [decision]. */
    private suspend fun TestScope.confirmed(answers: List<FakeAnswer>, online: Boolean = true, decision: Decision = Decision.SEND): Run {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, answers = answers)
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { decision }
        assertTrue(core.startShop("cm", "USD"))
        core.start() // the launch fetch: cloud calls stay off until a fresh config says on
        advanceUntilIdle()
        assertTrue(core.secondReaderAllowed(), "second reader allowed after the fetch")
        w.signal.set(online) // signal can drop after the launch fetch
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.newFitting(id, note, "device")!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = Units.nmOf(Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm, quote = quote, quoteStart = 0, quoteEnd = quote.length,
            status = LineStatus.proposed, origin = LineOrigin.device, sourceClauseIds = listOf(f.review!!.clauses.first().id),
            meaningConfirmed = tailorConfirmedMeaning,
        ))
        assertTrue(core.confirmLines(id, f.id))
        advanceUntilIdle()
        return Run(scope, w, id, f.id)
    }

    private fun Run.sr(): JsonObject = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.secondReader ?: fail("no second reader state")
    private fun JsonObject.status() = (this["status"] as JsonPrimitive).content
    private fun JsonObject.diffs() = (this["diffs"] as JsonArray).map { it as JsonObject }

    private fun Run.fitsSchema() {
        when (val r = w.core.cloudRecord("uid-test", "fitting/$id/$fid")) {
            is Core.CloudRecord.Ok -> Unit
            is Core.CloudRecord.Bad -> fail("fitting fails its schema: ${r.problems}")
            null -> fail("no record")
        }
    }

    @Test fun theSameReadingAgrees() = runTest {
        val r = confirmed(listOf(second()))
        assertEquals("agreed", r.sr().status())
        // 16.A3: equal complete readings say "Second reader matches these lines." (section 16 overrides S9's "agrees").
        assertEquals(com.midknightltd.chalkticket.ui.S("s9.sr.matches"), r.w.core.secondReaderState(r.id).line)
        assertTrue(r.w.engine.calls.any { it.spec.feature == "second_read" }, "the cloud model was called")
        assertTrue(r.w.engine.calls.none { it.spec.feature == "second_read" && it.spec.mode.name != "ONLY_IN_CLOUD" }, "only in the cloud")
        r.fitsSchema()
        r.scope.cancel()
    }

    @Test fun aMissingLineDiffersAndKeepMineClearsIt() = runTest {
        val r = confirmed(listOf(secondEmpty()))
        val sr = r.sr()
        assertEquals("differs", sr.status())
        val d = sr.diffs().single()
        assertEquals("missing", (d["kind"] as JsonPrimitive).content)
        r.fitsSchema()
        assertTrue(r.w.core.openSecondReaderDiffs(r.id).isNotEmpty())
        assertTrue(r.w.core.keepSecondReaderDiff(r.id, r.fid, (d["id"] as JsonPrimitive).content))
        assertEquals("true", (r.sr()["kept"] as JsonPrimitive).content)
        assertTrue(r.w.core.openSecondReaderDiffs(r.id).isEmpty())
        r.scope.cancel()
    }

    /** Decision D9: "Shorten" in the note settles the op, so a second reading of lengthen is corrected and agrees. */
    @Test fun anOppositeOperationTheWordsSettleAgrees() = runTest {
        val r = confirmed(listOf(second(op = "lengthen")))
        assertEquals("agreed", r.sr().status())
        r.scope.cancel()
    }

    /** The words name no op, so D9 cannot settle it: the opposite reading blocks approval (16.A3). */
    @Test fun anOppositeOperationBlocksApprovalUntilKept() = runTest {
        note = "Left leg 2 cm."; quote = "Left leg 2 cm"; tailorConfirmedMeaning = true
        val r = confirmed(listOf(second(op = "lengthen")))
        assertEquals("differs", r.sr().status())
        assertTrue(r.w.core.secondReaderBlocks(r.id))
        val key = r.w.core.sheetLines(r.id).single().key
        assertEquals(com.midknightltd.chalkticket.ui.S("s9.sr.keepConfirmed"), r.w.core.approveBlocker(r.id, mapOf(key to "cut")))
        for (d in r.sr().diffs()) r.w.core.keepSecondReaderDiff(r.id, r.fid, (d["id"] as JsonPrimitive).content)
        assertEquals(null, r.w.core.approveBlocker(r.id, mapOf(key to "cut")))
        r.scope.cancel()
    }

    @Test fun noSignalWaitsInTheQueue() = runTest {
        val r = confirmed(listOf(second()), online = false)
        assertEquals("waiting", r.sr().status())
        assertTrue(r.w.engine.calls.none { it.spec.feature == "second_read" })
        assertTrue(r.w.env.jobStore.all().any { it.kind == "second_read" }, "a job waits for signal")
        r.scope.cancel()
    }

    @Test fun notSendingLeavesItOff() = runTest {
        val r = confirmed(listOf(second()), decision = Decision.NOT_NOW)
        assertEquals("off", r.sr().status())
        assertTrue(r.w.engine.calls.none { it.spec.feature == "second_read" }, "nothing went up")
        r.scope.cancel()
    }
}
