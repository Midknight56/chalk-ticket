package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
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

/** S6 shows "Read the rest" only while a read that stopped at 12 chunks has more to read (spec 6c step 4). */
@RunWith(RobolectricTestRunner::class)
class ReadRestScreenTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun open(rest: String?) {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        w.env.prefs.putString("read.rest.$fid", rest)
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
    }

    @Test fun theButtonShowsWhileMoreRemain() {
        open("12")
        rule.onNodeWithTag("btn:s6:readRest").assertExists()
    }

    @Test fun noButtonWhenNothingRemains() {
        open(null)
        assertEquals(0, rule.onAllNodesWithTag("btn:s6:readRest").fetchSemanticsNodes().size)
    }
}
