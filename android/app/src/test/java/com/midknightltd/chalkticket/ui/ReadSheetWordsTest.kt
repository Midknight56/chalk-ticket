package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/**
 * Spec C 1255, 1256 (C8): with the device model ready, a read goes to the cloud only for a part the device cannot read,
 * so the What goes up sheet says "If this device cannot read a part, this goes to the cloud:" and its button is "Send if
 * needed". With no device model the read goes up whole: "This will be sent to the cloud:" and "Send".
 */
@RunWith(RobolectricTestRunner::class)
class ReadSheetWordsTest : AndroidPathKit() {
    private fun readSheet(device: DeviceStatus) {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(device),
            FakeWorld(deviceAvailable = device == DeviceStatus.AVAILABLE)).also { cur = it }
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        tag("field:note").performTextInput("Take in waist 2 cm.")
        btn("s5.read")
        waitFor("the What goes up sheet") { has("screen:S17sheet") }
    }

    @Test fun withTheDeviceModelReadyTheCloudIsOnlyAFallback() {
        readSheet(DeviceStatus.AVAILABLE)
        assertTrue(hasText(S("s17.introFallback")), "the fallback words")
        assertTrue(!hasText(S("s17.intro")), "not the sure words")
        assertTrue(has("btn:${S("s17.sendIfNeeded")}"), "Send if needed")
        assertTrue(!has("btn:${S("s17.send")}"), "no plain Send")
        btn("s17.sendIfNeeded")
        waitFor("the read goes on") { has("screen:S6") }
    }

    @Test fun withNoDeviceModelTheWholeNoteGoesUp() {
        readSheet(DeviceStatus.UNAVAILABLE)
        assertTrue(hasText(S("s17.intro")), "the sure words")
        assertTrue(has("btn:${S("s17.send")}"), "Send")
        assertTrue(!has("btn:${S("s17.sendIfNeeded")}"))
    }
}
