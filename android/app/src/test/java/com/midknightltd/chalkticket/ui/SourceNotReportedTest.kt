package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.StoreJson
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * R40 parity (CH-IOS-GAPS 27.1), as web tests/unit/source-not-reported.test.tsx. A read on web or iPhone whose SDK reply
 * named no side saves its lines with origin "unknown" and readBy "unknown". Android reads such a record, shows "Source not
 * reported" on S6 and S4, never "In the cloud" or "On this device", and its record still fits the shared schema. Old rows
 * (device, cloud) read as they were: the value is only added to the enums.
 */
@RunWith(RobolectricTestRunner::class)
class SourceNotReportedTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun unknownFitting(): Triple<DebugWorld, String, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        // As the record arrives from another device: every line and the fitting say the side was not reported.
        w.core.updateFitting(id, fid) { f -> f.copy(readBy = "unknown", lines = f.lines.map { it.copy(origin = LineOrigin.valueOf("unknown")) }) }
        return Triple(w, id, fid)
    }

    @Test fun aLineWithAnUnknownOriginIsReadFromTheStore() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        val line = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.first()
        val old = StoreJson.encodeToString(Line.serializer(), line)
        assertEquals(line.origin, StoreJson.decodeFromString(Line.serializer(), old).origin, "an old row reads as it was")
        val sent = old.replace("\"origin\":\"${line.origin.name}\"", "\"origin\":\"unknown\"")
        assertEquals("unknown", StoreJson.decodeFromString(Line.serializer(), sent).origin.name)
    }

    @Test fun s6SaysSourceNotReportedOnEachLine() {
        val (w, id, fid) = unknownFitting()
        assertEquals("Source not reported", readSourceWords(setOf("unknown")))
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
        assertEquals(2, rule.onAllNodesWithTag("source:unknown", useUnmergedTree = true).fetchSemanticsNodes().size, "one chip per line on S6")
        assertEquals(0, rule.onAllNodesWithTag("source:cloud", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("source:device", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun s4SaysSourceNotReportedOnTheFitting() {
        val (w, id, _) = unknownFitting()
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
        rule.onNodeWithTag("fitting:1").assertExists()
        assertEquals(1, rule.onAllNodesWithTag("source:unknown", useUnmergedTree = true).fetchSemanticsNodes().size, "S4 fitting row")
        assertEquals(0, rule.onAllNodesWithTag("source:cloud", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun theRecordStillFitsTheSharedSchema() {
        val (w, id, fid) = unknownFitting()
        assertIs<Core.CloudRecord.Ok>(w.core.cloudRecord("uid-test", "fitting/$id/$fid"))
    }
}
