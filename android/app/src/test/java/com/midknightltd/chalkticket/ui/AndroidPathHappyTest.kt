package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.midknightltd.chalkticket.data.backupJson
import com.midknightltd.chalkticket.data.pinsOf
import com.midknightltd.chalkticket.data.previewBackup
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C 9e E-A1, the happy path on Android, through the real screens with real taps from a fresh install (Robolectric;
 * the fake model answers from shared/fixtures/model-answers).
 */
@RunWith(RobolectricTestRunner::class)
class AndroidPathHappyTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
        answers = listOf(answer("g01", 0, "Take in waist 2 cm"), answer("g02", 1, "Waist now 1 in total")),
        signedIn = true, // spec step 10 reads "All saved", which needs an account to save to
    )

    @Test fun freshInstallThroughTwoFittingsToPickup() {
        val w = world().also { cur = it }
        rule.setContent { ChalkApp(w.core) }
        rule.waitForIdle()
        // First run: the tour, then cm, then S0 opens once.
        assertTrue(has("screen:S1"), "a fresh install opens the tour")
        btn("common.skip")
        tap("btn:unit:cm")
        btn("s1.start")
        waitFor("S0 opens after the tour") { has("screen:S0") }
        tap("btn:back")
        waitFor("back on S0 goes to the queue") { has("screen:S2") }

        // New ticket, Trousers, label "grey suit trousers", Save and write the note.
        btn("s2.new")
        tap("garment:trousers")
        tag("field:${S("s3.label")}").performTextInput("grey suit trousers")
        btn("s3.saveAndWrite")
        waitFor("the note screen") { has("screen:S5") }
        tag("field:note").performTextInput("Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.")
        tag("btn:${S("s5.read")}").assertIsEnabled()

        // Read note: the device model reads it; three lines show, with the blue R10 pin and the red R21 pin.
        btn("s5.read")
        // S17: the first cloud send shows "What goes up"; Send.
        waitFor("the What goes up sheet") { has("screen:S17sheet") }
        assertEquals("read_note", w.core.sheet.value!!.payload.feature, "the first sheet is the read")
        // Spec line 3439: the read sheet shows the repair content a cloud read may send, and counts its bytes.
        rule.onAllNodesWithText(S("s17.repair"), useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "the repair line shows") }
        val p = w.core.sheet.value!!.payload
        val appText = S("s17.appText", "n" to p.textBytes + w.core.repairShown(p.feature)!!.toByteArray().size)
        rule.onAllNodesWithText(appText, useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "the bytes count the repair: $appText") }
        btn("s17.send")
        waitFor("the review screen with 3 lines") { has("screen:S6") && tagsStarting("line:").size >= 3 }
        val ticketId = w.core.workspace.value.tickets.keys.single()
        val fit = w.core.workspace.value.fittings[ticketId]!!.single()
        assertEquals(3, fit.lines.size, "three lines read")
        tag("btn:${S("s6.confirm")}").assertIsNotEnabled()
        for (pin in w.core.pinsOf(ticketId, fit.id)) dump("pin ${pin.rule} red=${pin.red} answers=${pin.answers.map { it.id }}")
        // R10 shows on both legs; one Yes answers the pair. Tap the first answer chip until none is left (at most 6).
        for (t in pinAnswers().distinct().sortedDescending()) { // R21 (red) first, then R10
            val nodes = rule.onAllNodesWithTag(t, useUnmergedTree = true)
            if (nodes.fetchSemanticsNodes().isEmpty()) continue
            runCatching { nodes[0].performScrollTo() }
            nodes[0].performClick()
            rule.waitForIdle()
            dump("tapped $t, pins now ${w.core.pinsOf(ticketId, fit.id).map { "${it.rule}${if (it.red) "!" else ""}" }}")
        }
        waitFor("no red pin left") { w.core.pinsOf(ticketId, fit.id).none { it.red } }
        tag("btn:${S("s6.confirm")}").assertIsEnabled()
        btn("s6.confirm")
        waitFor("the fitting is confirmed and S4 shows") { has("screen:S4") && w.core.workspace.value.fittings[ticketId]!!.single().confirmed }

        // Approve v1: Cut on each shortened side, then hold 1.8 s.
        approveWithHold(w, ticketId)
        val v1 = w.core.workspace.value.versionsOf(ticketId).first()
        assertEquals(1, v1.n, "version 1 approved")
        assertEquals(2, v1.lines.count { it.cut == "cut" }, "both hems marked cut on the ticket")
        btn("common.print")
        assertTrue(!hasText(S("s10.error")), "print gives no error")
        assertEquals(1, printed, "one ticket went to the print system")

        // Fitting 2: "Waist now 1 in total." R5 is red (2 cm before, 1 in now), Confirm stays off until it is answered.
        tap("btn:back")
        waitFor("S4 again") { has("screen:S4") }
        btn("s4.newFitting")
        waitFor("the second note screen") { has("screen:S5") }
        tag("field:note").performTextInput("Waist now 1 in total. Left hem as before.")
        btn("s5.read")
        // The second reader for fitting 1 asks first, then the read of the new note (spec C 16.A7: each yes is for one payload).
        val asked = mutableListOf<String>()
        repeat(2) {
            waitFor("a What goes up sheet (${asked.size + 1} of 2)") { has("screen:S17sheet") }
            asked += w.core.sheet.value!!.payload.feature
            btn("s17.send")
        }
        assertEquals(listOf("second_read", "read_note"), asked, "the sheets asked for the second reader, then the new read")
        waitFor("fitting 2 read") { has("screen:S6") && w.core.workspace.value.fittings[ticketId]!!.any { it.seq == 2 && it.lines.isNotEmpty() } }
        val fit2 = w.core.workspace.value.fittings[ticketId]!!.first { it.seq == 2 }
        val pins2 = w.core.pinsOf(ticketId, fit2.id)
        dump("fitting 2 pins ${pins2.map { "${it.rule}${if (it.red) "!" else ""} ${it.text} ${it.answers.map { a -> a.id }}" }}")
        assertTrue(pins2.any { it.rule == "R5" && it.red }, "R5 red pin on the waist")
        assertTrue(hasText("Last time: 2 cm. Now: 1 in"), "the R5 words show")
        tag("btn:${S("s6.confirm")}").assertIsNotEnabled()
        // Golden g02: R5 is answered "Make it 1 cm"; R21 is then answered with the line's own op (take in).
        val r5 = pins2.first { it.rule == "R5" }
        dump("R5 answers ${r5.answers.map { "${it.id}=${it.label}" }}")
        val make1cm = r5.answers.first { it.label == "Make it 1 cm" }
        tap("chip:R5:${make1cm.id}")
        w.core.pinsOf(ticketId, fit2.id).firstOrNull { it.rule == "R21" && it.red }?.let { tap("chip:R21:op:take_in") }
        waitFor("no red pin on fitting 2") { w.core.pinsOf(ticketId, fit2.id).none { it.red } }
        btn("s6.confirm")
        waitFor("fitting 2 confirmed") { has("screen:S4") && w.core.workspace.value.fittings[ticketId]!!.first { it.seq == 2 }.confirmed }

        // Approve v2, then the work states and pickup.
        approveWithHold(w, ticketId)
        assertEquals(2, w.core.workspace.value.versionsOf(ticketId).first().n, "version 2 approved")
        btn("s10.startWork")
        waitFor("in work") { w.core.workspace.value.tickets[ticketId]!!.state == "in_work" }
        btn("s10.markReady")
        waitFor("ready") { w.core.workspace.value.tickets[ticketId]!!.state == "ready" }
        btn("s10.pickedUp")
        waitFor("S11") { has("screen:S11") }
        btn("s11.now")
        waitFor("picked up, back on the queue") { has("screen:S2") && w.core.workspace.value.tickets[ticketId]!!.state == "picked_up" }

        // History lists it; the ledger counts the reads; the sync chip reads All saved.
        tap("tab:more")
        tap("btn:${S("s12.title")}".let { if (has(it)) it else "row:${S("s12.title")}" })
        waitFor("history shows the ticket") { has("screen:S12") && has("ticket:${w.core.workspace.value.tickets[ticketId]!!.number}") }
        tap("btn:back")
        tap("btn:${S("s14.title")}".let { if (has(it)) it else "row:${S("s14.title")}" })
        waitFor("the ledger counts the reads") { has("screen:S14") && has("count:read_note") }
        val chipText = rule.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("chip:sync")), useUnmergedTree = true)
            .fetchSemanticsNodes().joinToString { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }.orEmpty().joinToString { it.text } }
        dump("sync chip: $chipText")
        assertTrue(chipText.contains(S("chip.sync.allSaved")), "the sync chip reads All saved, not '$chipText'")
    }

    /** Spec C 9e E-A1 last step: the backup file passes shared/schemas/backup.schema.json, and the app reads it back. */
    @Test fun theBackupFilePassesTheSharedSchema() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        // A backup file the app writes has the schema's top level keys and no other, and the app reads it back.
        val backup = kotlinx.serialization.json.Json.parseToJsonElement(w.core.backupJson(includeCustomers = false)).jsonObject
        val schema = TestShared.fixture("../schemas/backup.schema.json")
        val allowed = schema.getValue("properties").jsonObject.keys
        val required = schema.getValue("required").jsonArray.map { it.toString().trim('"') }
        assertTrue(backup.keys.containsAll(required), "backup has every required key: missing ${required - backup.keys}")
        assertTrue(allowed.containsAll(backup.keys), "backup has no key the schema forbids: extra ${backup.keys - allowed}")
        assertEquals(emptyList(), com.midknightltd.chalkticket.logic.SchemaGuard.problems("backup.schema.json", backup), "every record fits its schema")
        assertTrue(w.core.previewBackup(backup.toString()) != null, "the app reads its own backup")
    }

    private fun approveWithHold(w: DebugWorld, ticketId: String) {
        btn("s4.approve")
        waitFor("S9") { has("screen:S9") }
        for (t in tagsStarting("chip:cut:")) tap(t)
        waitFor("approve is not blocked") { !has("s9:blocked") }
        val before = w.core.workspace.value.versionsOf(ticketId).size
        holdFor(1_800)
        waitFor("a new version and S10") { has("screen:S10") && w.core.workspace.value.versionsOf(ticketId).size == before + 1 }
    }
}
