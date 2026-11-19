package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * T-37 (spec 9b): with "Device model only" on, through every flow (read, read again, read with no signal, confirm and
 * the second reader, customer copy, price list): no call may reach the cloud, the What goes up sheet never shows, no
 * job is saved, the price list is not read, and the second reader row says "Second reader is off".
 */
class DeviceOnlySweepTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val note = "Take in waist 2 cm."
    private val read = Json.parseToJsonElement(
        """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"total","quote":"Take in waist 2 cm"}]}""",
    )

    private fun cloudCapable(w: DebugWorld) = w.engine.calls.filter { it.spec.mode != Mode.ONLY_ON_DEVICE }

    @Test fun deviceModelOnlyThroughEveryFlowSendsNothingToTheCloud() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope, device = com.midknightltd.chalkticket.debug.FakeDeviceControl(com.midknightltd.hybridkit.gate.DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true),
            answers = listOf(
                FakeAnswer("read_note", obj = read, times = 0),
                FakeAnswer("second_read", obj = read, times = 0),
                FakeAnswer(Features.COPY, text = """{"sentences":["Tomar en cintura 2 cm."]}""", times = 0),
                FakeAnswer(Features.PRICES, text = """{"rows":[]}""", times = 0),
            ),
        )
        val core = w.core
        var asked = 0
        core.whatGoesUp.presenter = PreviewPresenter { asked++; Decision.SEND }
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        core.updateShop { it.copy(deviceOnly = true, secondReader = true) }
        assertTrue(!core.secondReaderAllowed(), "the second reader is not allowed")

        // Read, then read again.
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, note)!!
        advanceUntilIdle()
        core.readAgain(id, f.id)
        advanceUntilIdle()
        // A read with no signal.
        w.signal.set(false)
        val f2 = core.readNote(core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Grey", "2026-11-25", rush = false))!!, note)
        advanceUntilIdle()
        w.signal.set(true)
        core.onSignal()
        advanceUntilIdle()
        // Confirm: the second reader would run here.
        val fit = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        assertTrue(fit.lines.isNotEmpty(), "the device model read the note: ${core.reads.value} ${w.engine.calls.map { it.spec.feature + " " + it.spec.mode }} gate ${core.gate.state.value}")
        assertTrue(core.confirmLines(id, f.id))
        advanceUntilIdle()
        // Customer copy and the price list.
        assertIs<CopyResult.Ready>(core.copyIn(id, "es"))
        assertIs<ImportResult.NotSent>(core.importPrices("Hem trousers \$15"))
        advanceUntilIdle()

        assertEquals(emptyList(), cloudCapable(w).map { "${it.spec.feature} ${it.spec.mode}" }, "no call may reach the cloud")
        assertEquals(0, asked, "the What goes up sheet never shows")
        assertEquals(emptyList(), w.env.jobStore.all().map { "${it.kind} ${it.status}" }, "no job is saved")
        assertTrue(f2 != null)
        assertEquals("off", core.secondReaderState(id).word)
        assertEquals(com.midknightltd.chalkticket.ui.S("s9.sr.off"), core.secondReaderState(id).line, "the second reader row says off")
        scope.cancel()
    }
}
