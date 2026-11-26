package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.ReadProgress
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * While a note is being read, Review lines shows the reading line only: no part of the note is called unread, and no
 * count, before the model has had its turn. A read that is stopped, fails or runs out of time shows every unread part
 * at once. As web (web/tests/e2e/read-pins.spec.ts).
 */
@RunWith(RobolectricTestRunner::class)
class ReadPinsTest : AndroidPathKit() {
    private val note = "Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm."

    private fun open(): Triple<DebugWorld, String, String> {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
        ).also { cur = it; Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val f = w.core.newFitting(id, note, "mixed")!!
        rule.setContent { ChalkApp(w.core, Route.Review(id, f.id)) }
        waitFor("the review") { has("S6") || has("screen:S6") }
        return Triple(w, id, f.id)
    }

    private fun unreadCards() = rule.onAllNodes(
        androidx.compose.ui.test.SemanticsMatcher("an unread part's card") { n ->
            n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith("box:") == true
        },
        useUnmergedTree = true,
    ).fetchSemanticsNodes().size

    private fun running(w: DebugWorld, id: String, fid: String) {
        w.core.setRead(id, ReadProgress(fid, 1, 1, running = true))
        rule.waitForIdle()
        waitFor("the reading line") { has("s6:reading") }
    }

    private fun assertAllUnreadShow(parts: Int) {
        rule.waitForIdle()
        waitFor("the unread parts") { unreadCards() == parts }
        assertTrue(hasText(S("pin.R6")), "the unread words")
        assertTrue(has("s6:footer"), "the count")
    }

    private fun assertReadingOnly() {
        assertEquals(0, unreadCards(), "no unread part while the read runs")
        assertTrue(!hasText(S("pin.R6")), "no unread words while the read runs")
        assertTrue(!has("s6:footer"), "no count while the read runs")
    }

    @Test fun duringAReadNoPartIsCalledUnreadAndStopShowsThemAll() {
        val (w, id, fid) = open()
        waitFor("the unread parts before a read") { unreadCards() > 0 }
        val parts = unreadCards()
        running(w, id, fid)
        assertReadingOnly()
        w.core.stopReading(id)
        assertAllUnreadShow(parts)
    }

    @Test fun aReadThatFailsOrRunsOutOfTimeShowsThemAll() {
        val (w, id, fid) = open()
        waitFor("the unread parts before a read") { unreadCards() > 0 }
        val parts = unreadCards()
        for (kind in listOf(FailureKind.OTHER, FailureKind.TIMEOUT)) {
            running(w, id, fid)
            assertReadingOnly()
            w.core.setRead(id, ReadProgress(fid, 1, 1, running = false, lastFailure = kind))
            assertAllUnreadShow(parts)
        }
    }
}
