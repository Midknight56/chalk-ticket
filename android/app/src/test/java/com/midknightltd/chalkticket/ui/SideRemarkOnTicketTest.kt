package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.Check
import com.midknightltd.chalkticket.logic.CheckChunk
import com.midknightltd.chalkticket.logic.CheckInput
import com.midknightltd.chalkticket.logic.Clause
import com.midknightltd.chalkticket.logic.Garment
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.WireLine
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

// A waist read from "take in the waist both sides 2 cm" carries "both sides" through the real read check to the approved
// job ticket, where the line says it.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class SideRemarkOnTicketTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
    }

    @Test fun theTicketLineSaysBothSides() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            config = mutableMapOf("cloud_enabled" to "true"),
        ).also { Seed.shop(it.core) }
        val core = w.core
        val id = Seed.ticket(core)
        val note = "take in the waist both sides 2 cm"
        val f = core.newFitting(id, note, "device")!!
        val read = Check.checkRead(
            CheckInput(
                answer = listOf(WireLine(part = "waist", op = "take_in", side = "none", amount = 2.0, unit = "cm", basis = "unstated", quote = note)),
                chunk = CheckChunk(text = note, start = 0), note = note, clauses = f.review!!.clauses.map { Clause(it.id, it.start, it.end) },
                garment = Garment.trousers, origin = LineOrigin.device, newId = { core.newId() },
            ),
        )
        core.upsertLine(id, f.id, read.lines.single().copy(basis = Basis.total))
        core.confirmLines(id, f.id)
        val version = core.approve(id, core.newId(), emptyMap(), emptyMap(), customerAgreed = true, secondReader = "off")!!
        rule.setContent { ChalkApp(core, Route.JobTicket(id, version.id)) }
        rule.waitForIdle()
        CaptureKit.save(rule, "side-remark/job-ticket")
        assertTrue(rule.onAllNodesWithText("(both sides)", substring = true).fetchSemanticsNodes().isNotEmpty(), "the ticket line says (both sides)")
    }
}
