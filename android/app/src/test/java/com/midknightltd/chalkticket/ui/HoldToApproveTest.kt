package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.debug.DebugWorld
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

/**
 * T-48 (spec 9a, S9 controls), as web tests/unit/hold-to-approve.test.tsx: "Hold to approve" is a press held for
 * 1.2 seconds. Let go at 1.0 s: no version. Held 1.2 s: exactly one version, even when the press fires twice.
 */
@RunWith(RobolectricTestRunner::class)
class HoldToApproveTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private lateinit var w: DebugWorld
    private lateinit var id: String

    private fun atApprove() {
        w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        rule.setContent { ChalkApp(w.core, Route.Approve(id)) }
        rule.waitForIdle()
        val key = w.core.sheetLines(id).first { it.isShorten }.key
        rule.onNodeWithTag("chip:turn:$key").performScrollTo().performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun versions() = w.core.workspace.value.versionsOf(id).size

    private fun settle() { rule.mainClock.autoAdvance = true; rule.waitForIdle() }

    @Test fun letGoAtOneSecondGivesNoVersion() {
        atApprove()
        rule.onNodeWithTag("btn:hold").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithTag("btn:hold").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1000)
        settle()
        assertEquals(0, versions())
    }

    @Test fun heldOnePointTwoSecondsGivesExactlyOneVersion() {
        atApprove()
        rule.onNodeWithTag("btn:hold").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1300)
        rule.onNodeWithTag("btn:hold").performTouchInput { up() }
        settle()
        assertEquals(1, versions())
    }

    @Test fun aPressThatFiresTwiceHeldOnePointTwoSecondsStillGivesOneVersion() {
        atApprove()
        rule.onNodeWithTag("btn:hold").performTouchInput { down(0, center); down(1, center) }
        rule.mainClock.advanceTimeBy(1300)
        rule.onNodeWithTag("btn:hold").performTouchInput { up(1); up(0) }
        settle()
        assertEquals(1, versions())
    }
}
