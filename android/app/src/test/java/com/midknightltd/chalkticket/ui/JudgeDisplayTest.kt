package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.semantics.SemanticsActions
import com.midknightltd.chalkticket.data.SentRecord
import com.midknightltd.chalkticket.data.answerPin
import com.midknightltd.chalkticket.data.pinsOf
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.ledger.LedgerEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class JudgeDisplayTest : AndroidPathKit() {
    private fun world(): DebugWorld = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.UNAVAILABLE),
        FakeWorld(deviceAvailable = false),
    ).also { Seed.shop(it.core) }

    @Test fun compareShowsEachUnitOnce() {
        val core = world().core
        val id = Seed.ticket(core)
        for ((measurement, nm) in listOf("2 cm" to 20_000_000L, "1 in" to 25_400_000L)) {
            val note = "Take in waist $measurement"
            val f = core.newFitting(id, note, "manual")!!
            val line = Seed.line(core, note, note, Part.waist, Op.take_in, Side.none, 2,
                clauses = f.review!!.clauses.map { it.id })
            val inInches = measurement == "1 in"
            core.upsertLine(id, f.id, line.copy(amount = if (inInches) 1.0 else 2.0,
                inputText = measurement.substringBefore(' '), nm = nm, unit = if (inInches) LineUnit.`in` else LineUnit.cm,
                basis = Basis.total))
            if (inInches) {
                val pin = core.pinsOf(id, f.id).first { it.rule == "R5" }
                core.answerPin(id, f.id, pin, "keep_unit")
            }
            assertTrue(core.confirmLines(id, f.id))
        }
        rule.setContent { ChalkApp(core, Route.Compare(id)) }
        assertTrue(hasText("2 cm, now 1 in (2.54 cm)"))
    }

    @Test fun shorthandUsesTheCursorAndSeparatesWords() {
        val core = world().core
        val id = Seed.ticket(core)
        rule.setContent { ChalkApp(core, Route.Note(id)) }
        tag("field:note").performTextInput("Take in waist")
        tap("chip:short:left")
        assertTrue(hasText("Take in waist left "))
        tag("field:note").performSemanticsAction(SemanticsActions.SetSelection) { it(8, 14, false) }
        tap("chip:short:right")
        assertTrue(hasText("Take in right left"))
    }

    @Test fun notePreviewUsesTheCurrentUnsentEdit() {
        val core = world().core
        val id = Seed.ticket(core)
        core.saveRaw({ it.copy(lastSent = SentRecord("read_note", "Previous fitting only", 21, core.now())) })
        rule.setContent { ChalkApp(core, Route.Note(id)) }
        tag("field:note").performTextInput("Current fitting only")
        btn("s5.who.cloudLink")
        tag("payload").assertTextContains("Current fitting only", substring = true)
        assertFalse(hasText("Previous fitting only"))
        assertFalse(has("btn:${S("s17.send")}"))
        btn("common.close")
        assertTrue(hasText("Current fitting only"))
    }

    @Test fun ticketAndPrintUseTheShortCode() {
        val core = world().core
        val (id, vid) = Seed.approved(core)
        val t = core.workspace.value.tickets.getValue(id)
        val v = core.workspace.value.versionsOf(id).first()
        rule.setContent { ChalkApp(core, Route.JobTicket(id, vid)) }
        assertTrue(hasText(v.code))
        val html = TicketPaper.html(core, t, v, includeName = false)
        assertTrue(html.contains(v.code))
        assertFalse(hasText(vid))
        assertFalse(html.contains(vid))
    }

    @Test fun aboutShowsPlainUsageNames() {
        val core = world().core
        rule.setContent { ChalkApp(core, Route.About) }
        assertTrue(hasText("Started reading a note"))
        assertFalse(hasText("note_read_start"))
    }

    @Test fun settingsShowsTheNumberOfCloudModels() {
        val w = world()
        val models = w.core.config.allowList.sorted().take(2)
        w.config["model_step_down"] = models.joinToString(",")
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        assertTrue(hasText("2 cloud models configured."))
        for (model in models) assertFalse(hasText(model))
    }

    @Test fun ledgerShowsTheCallLabelWithoutTheModelId() {
        val w = world()
        runBlocking {
            w.env.ledgerStore.add(LedgerEntry("read_note", com.midknightltd.hybridkit.core.Side.CLOUD, true,
                null, null, 1000, "internal-model-one", 0, w.clock.nowMs()))
        }
        rule.setContent { ChalkApp(w.core, Route.Ledger) }
        waitFor("the call is listed") { has("call") }
        assertTrue(hasText(S("s14.f.read")))
        assertFalse(hasText("internal-model-one"))
    }
}
