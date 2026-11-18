package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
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

/** S7 rounded amounts, as web: a value that is not a whole number of nm needs "Use this value" before Save. */
@RunWith(RobolectricTestRunner::class)
class UseValueTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun open(): Triple<DebugWorld, String, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, false)
        rule.setContent { ChalkApp(w.core, Route.LineEdit(id, fid)) }
        rule.onNodeWithTag("chip:part:waist").performScrollTo().performClick()
        rule.onNodeWithTag("chip:op:take_in").performScrollTo().performClick()
        rule.onAllNodesWithTag("chip:side:none").fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let { rule.onNodeWithTag("chip:side:none").performScrollTo().performClick() }
        return Triple(w, id, fid)
    }

    private fun type(amount: String) {
        rule.onNodeWithTag("field:amount").performScrollTo().performTextClearance()
        rule.onNodeWithTag("field:amount").performTextInput(amount)
        rule.onNodeWithTag("chip:unit:cm").performScrollTo().performClick()
    }

    @Test fun aRoundedFractionNeedsUseThisValueBeforeSave() {
        val (w, id, fid) = open()
        val before = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.size
        type("1/3")
        rule.onNodeWithTag("btn:Save").assertIsNotEnabled()
        rule.onNodeWithTag("btn:" + S("s7.useValue")).performScrollTo().performClick()
        rule.onNodeWithTag("btn:Save").assertIsEnabled().performClick()
        rule.waitForIdle()
        val lines = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines
        assertEquals(before + 1, lines.size)
        assertEquals(3333333L, lines.last().nm)
        assertEquals(true, lines.last().valueConfirmed)
    }

    @Test fun anExactAmountNeedsNoExtraTap() {
        open()
        type("2")
        assertEquals(0, rule.onAllNodesWithTag("btn:" + S("s7.useValue")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("btn:Save").assertIsEnabled()
    }

    @Test fun changingTheAmountAfterTheTapAsksAgain() {
        open()
        type("1/3")
        rule.onNodeWithTag("btn:" + S("s7.useValue")).performScrollTo().performClick()
        type("2/3")
        rule.onNodeWithTag("btn:Save").assertIsNotEnabled()
    }
}
