package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.readSourceWords
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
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
import kotlin.test.assertTrue

/**
 * T-38: the read asks for the device first (PREFER_ON_DEVICE), with the device model ready, but the SDK answers
 * IN_CLOUD (AICore busy or the part too long for it). The lines must say cloud, the fitting readBy cloud, and the S6
 * chip "In the cloud" only, never "On this device".
 */
class PreferDeviceAnsweredInCloudTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aDeviceFirstReadAnsweredInTheCloudSaysCloud() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope, FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(FakeAnswer(
                "read_note", match = "Shorten left leg 2 cm", side = "IN_CLOUD",
                obj = Json.parseToJsonElement("""{"lines":[{"part":"leg_hem","op":"shorten","side":"left","amount":2,"unit":"cm","basis":"unstated","quote":"Shorten left leg 2 cm"}]}"""),
            )),
        )
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        assertTrue(core.gate.isReady, "the device model is ready")
        core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, "Shorten left leg 2 cm.")!!
        advanceUntilIdle()
        val read = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        assertEquals(listOf(LineOrigin.cloud), read.lines.map { it.origin }, "calls=${w.engine.calls.map { it.spec }} dropped=${read.dropped}")
        assertEquals("cloud", read.readBy)
        assertEquals(S("chip.source.cloud"), readSourceWords(read.lines.map { it.origin.name }.toSet()), "the S6 chip says In the cloud only")
        scope.cancel()
    }
}
