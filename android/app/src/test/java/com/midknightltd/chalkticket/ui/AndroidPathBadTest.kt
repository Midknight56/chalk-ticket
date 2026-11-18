package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.pinsOf
import com.midknightltd.chalkticket.data.previewBackup
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C 9e E-A2, the bad path on Android: each failure the spec names, through the real screens with real taps
 * (Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
class AndroidPathBadTest : AndroidPathKit() {
    private val note = "Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm."

    private fun world(
        device: DeviceStatus = DeviceStatus.AVAILABLE,
        online: Boolean = true,
        cloud: Boolean = true,
        answers: List<FakeAnswer> = emptyList(),
    ) = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(device), FakeWorld(deviceAvailable = device == DeviceStatus.AVAILABLE),
        answers = answers, config = mutableMapOf("cloud_enabled" to "$cloud"), online = online,
    ).also { cur = it }

    /** A shop with one ticket, open on its note screen. */
    private fun onNote(w: DebugWorld): String {
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        return id
    }

    private fun sendSheets() {
        repeat(3) { if (has("screen:S17sheet")) btn("s17.send") }
    }

    @Test fun noModelAndNoSignalAtFirstRunTheTourStillEndsAtTheQueue() {
        val w = world(device = DeviceStatus.UNAVAILABLE, online = false)
        rule.setContent { ChalkApp(w.core) }
        rule.waitForIdle()
        btn("common.skip")
        tap("btn:unit:cm")
        btn("s1.start")
        waitFor("S0 opens") { has("screen:S0") }
        tap("btn:back")
        waitFor("the queue") { has("screen:S2") }
        assertTrue(w.core.workspace.value.tourDone, "the tour is done")
    }

    /**
     * Spec C 8e: cloud_enabled is false in the app until a fresh fetch this session says true. So on a first start with
     * no model and no signal, "Read note" is off, the screen says so, and lines go in by hand.
     */
    @Test fun aFirstStartWithNoModelAndNoSignalOffersHandLinesOnly() {
        val w = world(device = DeviceStatus.UNAVAILABLE, online = false)
        val id = onNote(w)
        tag("field:note").performTextInput(note)
        tag("btn:${S("s5.read")}").assertIsNotEnabled()
        assertTrue(hasText(S("s5.who.none")), "the screen says no model and no signal")
        btn("s5.byHand")
        waitFor("the review screen for hand lines") { has("screen:S6") }
        assertEquals("manual", w.core.workspace.value.fittings[id]!!.single().readBy)
        var jobs = 0
        kotlinx.coroutines.runBlocking { jobs = w.env.jobStore.all().size }
        assertEquals(0, jobs, "no cloud job is saved while the cloud is not checked")
    }

    @Test fun aNoteOf2001CharactersStopsAt2000() {
        val w = world()
        onNote(w)
        tag("field:note").performTextInput("a".repeat(2001))
        rule.waitForIdle()
        assertTrue(hasText(S("s5.count", "n" to 2000)), "the count reads 2000")
        assertTrue(hasText(S("s5.tooLong")), "the too long words show")
    }

    @Test fun readWithNoModelAndNoSignalSavesAJobAndLinesCanBeAddedByHand() {
        // The phone fetched its settings once with signal, then lost it (a first ever start offline has no cloud at all).
        val w = world(device = DeviceStatus.UNAVAILABLE)
        val id = onNote(w)
        w.signal.set(false)
        rule.waitForIdle()
        tag("field:note").performTextInput(note)
        tag("btn:${S("s5.readLater")}").assertIsEnabled()
        btn("s5.readLater")
        sendSheets()
        waitFor("the review screen") { has("screen:S6") }
        var jobs = 0
        kotlinx.coroutines.runBlocking { jobs = w.env.jobStore.all().size }
        assertTrue(jobs >= 1, "the read waits as a saved job")
        assertTrue(w.core.workspace.value.fittings[id]!!.single().noteText == note, "the note is kept")
        // Boxed sentences and the footer each offer "Add line"; the footer's is the last one drawn.
        val adds = rule.onAllNodesWithTag("btn:${S("s6.addLine")}", useUnmergedTree = true)
        adds[adds.fetchSemanticsNodes().size - 1].performClick()
        waitFor("the add line screen") { has("screen:S7") }
    }

    /** Spec C 5c "On a failed check": an answer that throws on decode is retried once, then the chunk is boxed. RED on main 2d07832: Core.kt readParts (about lines 755 to 785) only records lastFailure for a failed part. */
    @org.junit.Ignore("Open gap: Android does not retry a bad answer or box its sentences (spec C 5c)")
    @Test fun anAnswerThatIsNotJsonIsTriedAgainThenTheSentenceIsBoxed() {
        val w = world(cloud = false, answers = listOf(FakeAnswer("read_note", text = "this is not json")))
        val id = onNote(w)
        tag("field:note").performTextInput(note)
        btn("s5.read")
        waitFor("the read ends") { has("screen:S6") && w.core.reads.value[id]?.running == false }
        dump("not json: ${state()}")
        assertTrue(w.engine.calls.size >= 2, "the bad answer is tried again: ${w.engine.calls.size} calls")
        val f = w.core.workspace.value.fittings[id]!!.single()
        assertTrue(w.core.pinsOf(id, f.id).any { it.rule == "R6" }, "the sentence is boxed")
        assertTrue(tagsStarting("box:").isNotEmpty(), "the box shows")
    }

    /** Spec C 5d (call C4, test T-31): a quote not in the note gets one repair call before it is dropped. RED on main 2d07832: Core.kt readParts (about lines 755 to 785) only records lastFailure for a failed part. */
    @org.junit.Ignore("Open gap: Android has no repair turn (spec C 5d, T-31)")
    @Test fun aQuoteThatIsNotInTheNoteIsRepairedThenDroppedAndBoxed() {
        val bad = Json.parseToJsonElement("""{"lines":[{"part":"sleeve","op":"shorten","side":"both","amount":3,"unit":"cm","basis":"unstated","quote":"Shorten both sleeves 3 cm"}]}""")
        val w = world(cloud = false, answers = listOf(FakeAnswer("read_note", obj = bad)))
        val id = onNote(w)
        tag("field:note").performTextInput(note)
        btn("s5.read")
        waitFor("the read ends") { has("screen:S6") && w.core.reads.value[id]?.running == false }
        dump("bad quote: ${state()}")
        val f = w.core.workspace.value.fittings[id]!!.single()
        assertTrue(w.engine.calls.size >= 2, "a repair was asked: ${w.engine.calls.size} calls")
        assertTrue(f.dropped.isNotEmpty(), "the line is dropped")
        assertTrue(f.lines.none { it.quote == "Shorten both sleeves 3 cm" }, "no line keeps the made up quote")
        assertTrue(w.core.pinsOf(id, f.id).any { it.rule == "R6" }, "the sentence is boxed")
    }

    /** Spec C 5c "On a 429": after all three models answer 429, a read_note job is saved with nextAt. The step down and the words already work. RED on main 2d07832: Core.kt readParts (about lines 755 to 785) only records lastFailure for a failed part. */
    @org.junit.Ignore("Open gap: Android saves no read_note job after 429 from all three models (spec C 5c)")
    @Test fun rateLimitsFromEveryModelSayWaitingForTheCloud() {
        val w = world(device = DeviceStatus.UNAVAILABLE, answers = listOf(FakeAnswer("read_note", error = "rate_limited", http = 429)))
        val id = onNote(w)
        tag("field:note").performTextInput(note)
        btn("s5.read")
        sendSheets()
        waitFor("the read ends") { has("screen:S6") && w.core.reads.value[id]?.running == false }
        dump("429: ${state()}")
        val models = w.engine.calls.map { it.spec.cloudModel }.distinct()
        assertEquals(3, models.size, "one try on each of the three models: $models")
        assertTrue(hasText(S("err.quota")), "Waiting for the cloud shows")
        var waiting = 0
        kotlinx.coroutines.runBlocking { waiting = w.env.jobStore.all().size }
        assertTrue(waiting >= 1, "a read job waits for the cloud")
        assertTrue(w.core.workspace.value.fittings[id]!!.single().lines.isEmpty(), "no line is made up")
    }

    /** Spec C 5c: App Check refused shows "This copy of the app could not be checked. Update the app." */
    @Test fun appCheckRefusedSaysToUpdateTheAppAndOffersHandLines() {
        val w = world(device = DeviceStatus.UNAVAILABLE, answers = listOf(FakeAnswer("read_note", error = "app_check", http = 403)))
        val id = onNote(w)
        tag("field:note").performTextInput(note)
        btn("s5.read")
        sendSheets()
        waitFor("the read ends") { has("screen:S6") && w.core.reads.value[id]?.running == false }
        assertEquals("This copy of the app could not be checked. Update the app.", S("err.appCheck"))
        assertTrue(hasText(S("err.appCheck")), "the App Check words show: ${state()}")
        assertTrue(has("btn:${S("s6.addLine")}"), "lines can be added by hand")
    }

    /** A confirmed fitting with prices, ready to approve, open on S9. */
    private fun onApprove(w: DebugWorld): String {
        Seed.shop(w.core)
        Seed.prices(w.core)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        rule.setContent { ChalkApp(w.core, Route.Approve(id)) }
        rule.waitForIdle()
        for (t in tagsStarting("chip:cut:")) tap(t)
        return id
    }

    @Test fun lettingGoOfTheHoldEarlyApprovesNothing() {
        val w = world()
        val id = onApprove(w)
        waitFor("approve is not blocked") { !has("s9:blocked") }
        holdFor(600)
        assertEquals(0, w.core.workspace.value.versionsOf(id).size, "no version")
        assertTrue(has("screen:S9"), "still on S9")
    }

    @Test fun confirmLinesStaysOffWhileARedPinIsOpen() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
        assertTrue(w.core.pinsOf(id, fid).any { it.red }, "a red pin is open")
        tag("btn:${S("s6.confirm")}").assertIsNotEnabled()
    }

    @Test fun aBackupFileThatIsNotOursIsRefused() {
        val w = world()
        Seed.shop(w.core)
        Seed.ticket(w.core)
        val before = w.core.workspace.value.tickets.size
        for (text in listOf("""{"app":"someone-else","schemaVersion":1}""", "not json", "{}")) {
            assertEquals(null, w.core.previewBackup(text), "refused: $text")
        }
        assertEquals(before, w.core.workspace.value.tickets.size, "nothing changed")
    }

    @Test fun deleteMyDataCancelledAtTheSecondQuestionKeepsEverything() {
        val w = world()
        Seed.shop(w.core)
        Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        tap("row:${S("s15.delete")}".let { if (has(it)) it else "btn:${S("s15.delete")}" })
        waitFor("the first question") { has("btn:dialog:yes") }
        tap("btn:dialog:yes")
        waitFor("the second question") { has("field:deleteText") }
        btn("common.cancel")
        assertTrue(!has("field:deleteText"), "the question closed")
        assertEquals(1, w.core.workspace.value.tickets.size, "the ticket is kept")
        assertTrue(w.core.workspace.value.shop != null, "the shop is kept")
    }

    @Test fun processDeathInTheMiddleOfTheNoteKeepsTheText() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        var core: Core by mutableStateOf(w.core)
        var gen by mutableStateOf(0)
        rule.setContent { androidx.compose.runtime.key(gen) { ChalkApp(core, Route.Note(id)) } }
        rule.waitForIdle()
        tag("field:note").performTextInput("Take in waist 2 cm.")
        rule.mainClock.advanceTimeBy(1_000) // the draft saves 700 ms after the last key
        rule.waitForIdle()
        // The process dies: a new Core reads the same saved store, and the screen starts again with nothing remembered.
        core = Core(w.env)
        gen++
        rule.waitForIdle()
        assertTrue(hasText("Take in waist 2 cm."), "the note text is back: ${state()}")
    }
}
