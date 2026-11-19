package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-33 (spec 9b), as web tests/unit/offline-cloud.test.ts: no device model and no signal, the button reads
 * "Save. Read when signal returns", one job is saved, lines can be added by hand. Signal returns: the job runs once,
 * its lines arrive as proposed, and the job is deleted.
 */
@RunWith(RobolectricTestRunner::class)
class ReadWhenSignalReturnsTest : AndroidPathKit() {
    private val note = "Take in waist 2 cm."
    private val lines = Json.parseToJsonElement(
        """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"total","quote":"Take in waist 2 cm"}]}""",
    ).jsonObject

    @Test fun noSignalSavesOneJobThenSignalBackRunsItOnceWithLinesProposedAndTheJobDeleted() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.UNAVAILABLE), FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer("read_note", obj = lines)), config = mutableMapOf("cloud_enabled" to "true"), online = true,
        ).also { cur = it }
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        w.signal.set(false)
        rule.waitForIdle()
        tag("field:note").performTextInput(note)
        tag("btn:${S("s5.readLater")}").assertIsEnabled()
        assertTrue(hasText("Save. Read when signal returns"), "the button reads Save. Read when signal returns")
        btn("s5.readLater")
        repeat(3) { if (has("screen:S17sheet")) btn("s17.send") }
        waitFor("the review screen") { has("screen:S6") }
        val jobs = { runBlocking { w.env.jobStore.all() } }
        assertEquals(1, jobs().size, "one job is saved: ${jobs()}")
        val reads = { w.engine.calls.count { it.spec.feature == Features.READ } }
        assertEquals(0, reads(), "no call with no signal")
        val f = { w.core.workspace.value.fittings[id]!!.single() }
        assertEquals(note, f().noteText)
        // A line by hand while the job waits.
        val adds = rule.onAllNodesWithTag("btn:${S("s6.addLine")}", useUnmergedTree = true)
        assertTrue(adds.fetchSemanticsNodes().isNotEmpty(), "Add line is offered while the read waits")

        w.signal.set(true)
        waitFor("the job ran") { f().lines.isNotEmpty() }
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitForIdle()
        assertEquals(1, reads(), "the job runs once")
        assertEquals(listOf(LineStatus.proposed), f().lines.map { it.status })
        assertEquals("Take in waist 2 cm", f().lines.single().quote)
        assertTrue(jobs().isEmpty(), "the job is deleted: ${jobs().map { "${it.kind} ${it.status} ${it.target}" }}")
    }
}
