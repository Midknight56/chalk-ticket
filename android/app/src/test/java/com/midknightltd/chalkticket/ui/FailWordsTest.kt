package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec 5c "Other failures": a timeout, a busy phone, a phone at its limit and a missing model each say their own
 * sentence. A phone at its limit offers "Use the cloud for this note" (not in Device model only) and "Add lines by hand";
 * a missing model offers "Open" (S0).
 */
@RunWith(RobolectricTestRunner::class)
class FailWordsTest : AndroidPathKit() {
    private fun world(error: String, deviceOnly: Boolean = false) = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
        config = mutableMapOf("cloud_enabled" to "true"),
        answers = listOf(FakeAnswer(feature = Features.READ, side = "device", error = error)),
    ).also {
        cur = it; it.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        kotlinx.coroutines.runBlocking { it.core.start(); it.core.gate.refresh() }
        Seed.shop(it.core)
        if (deviceOnly) it.core.updateShop { s -> s.copy(deviceOnly = true) }
    }

    private fun calls(w: DebugWorld) = synchronized(w.engine) { w.engine.calls.toList() }

    @Test fun eachFailureSaysItsOwnSentence() {
        assertEquals("This sentence was not read.", failureText(FailureKind.TIMEOUT))
        assertEquals("This device is busy. Try again in a minute.", failureText(FailureKind.DEVICE_BUSY))
        assertEquals("This device has read all it can for now.", failureText(FailureKind.DEVICE_QUOTA))
        assertEquals("The model is not ready on this device.", failureText(FailureKind.DEVICE_MISSING))
        assertEquals(S("s6.readFailed"), failureText(FailureKind.OTHER))
    }

    private fun readAndOpen(w: DebugWorld): String {
        val id = Seed.ticket(w.core)
        val f = w.core.readNote(id, "Shorten left leg 2 cm.")!!
        rule.setContent { ChalkApp(w.core, Route.Review(id, f.id)) }
        waitFor("the read stops") { w.core.reads.value[id]?.running == false }
        return id
    }

    @Test fun aPhoneAtItsLimitOffersTheCloudAndLinesByHand() {
        val w = world("device_quota")
        readAndOpen(w)
        waitFor("the words") { hasText("This device has read all it can for now.") }
        assertTrue(has("btn:${S("s6.useCloud")}"), "Use the cloud for this note")
        assertTrue(has("btn:${S("s5.byHand")}"), "Add lines by hand")
        val before = calls(w).count { it.spec.feature == Features.READ }
        tap("btn:${S("s6.useCloud")}")
        waitFor("a cloud read") { calls(w).count { it.spec.feature == Features.READ } > before }
    }

    @Test fun inDeviceModelOnlyThereIsNoCloudButton() {
        val w = world("device_quota", deviceOnly = true)
        readAndOpen(w)
        waitFor("the words") { hasText("This device has read all it can for now.") }
        assertFalse(has("btn:${S("s6.useCloud")}"))
        assertTrue(has("btn:${S("s5.byHand")}"))
    }

    @Test fun aMissingModelOffersOpen() {
        val w = world("device_missing")
        readAndOpen(w)
        waitFor("the words") { hasText("The model is not ready on this device.") }
        tap("btn:${S("s15.open")}")
        waitFor("the model screen") { has("screen:S0") }
    }
}
