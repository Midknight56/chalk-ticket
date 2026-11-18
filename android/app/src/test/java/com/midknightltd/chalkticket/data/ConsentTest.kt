package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side as LogicSide
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Every cloud call passes the "What goes up" sheet first (spec S17). With no standing yes and the answer "Not now",
 * the sheet shows once and nothing goes up. No device model here, so any model call at all would be a cloud call.
 */
class ConsentTest {
    @Before fun setUp() = TestShared.install()

    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private fun askedFor(feature: String) = synchronized(asked) { asked.count { it == feature } }

    private fun world(feature: String, text: String) = DebugWorld(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        device = FakeDeviceControl(status = DeviceStatus.UNAVAILABLE),
        world = FakeWorld(deviceAvailable = false, online = true),
        online = true,
        config = mutableMapOf("cloud_enabled" to "true"),
        answers = listOf(FakeAnswer(feature = feature, text = text, times = 0)),
    ).also {
        it.core.whatGoesUp.presenter = PreviewPresenter { p -> asked.add(p.feature); Decision.NOT_NOW }
        runBlocking { it.core.start(); it.core.gate.refresh() }
    }

    private fun calls(w: DebugWorld, feature: String) = synchronized(w.engine) { w.engine.calls.count { it.spec.feature == feature } }

    @Test fun aReadWithNoYesShowsTheSheetAndSendsNothing() = runBlocking {
        val w = world(Features.READ, """{"lines":[]}""")
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        w.core.readNote(id, "Take in waist 2 cm.")
        withTimeout(10_000) { while (askedFor(Features.READ) == 0) delay(20) }
        delay(500)
        assertEquals(1, askedFor(Features.READ))
        assertEquals(0, calls(w, Features.READ))
    }

    @Test fun aPriceListWithNoYesShowsTheSheetAndSendsNothing() = runBlocking {
        val w = world(Features.PRICES, """{"rows":[]}""")
        w.core.startShop("cm", "USD")
        assertIs<ImportResult.NotSent>(w.core.importPrices("Hem 15"))
        assertEquals(1, askedFor(Features.PRICES))
        assertEquals(0, calls(w, Features.PRICES))
    }

    @Test fun aCustomerCopyWithNoYesShowsTheSheetAndSendsNothing() = runBlocking {
        val w = world(Features.COPY, """{"sentences":["Tomar en cintura 3 cm."]}""")
        val core = w.core
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, "Take in waist 3 cm.")!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.waist, op = Op.take_in, side = LogicSide.none, amount = 3.0, inputText = "3",
            nm = Units.nmOf(Rational(3, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = Basis.additional,
            quote = "Take in waist 3 cm", quoteStart = 0, quoteEnd = 18, status = LineStatus.confirmed, origin = LineOrigin.manual,
        ))
        core.confirmLines(id, f.id)
        assertIs<CopyResult.NeedsSignal>(core.copyIn(id, "es"))
        assertEquals(1, askedFor(Features.COPY))
        assertEquals(0, calls(w, Features.COPY))
    }
}
