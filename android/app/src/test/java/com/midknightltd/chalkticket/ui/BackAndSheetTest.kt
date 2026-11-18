package com.midknightltd.chalkticket.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The phone's own Back: it goes back one screen and closes the app only on the first screen (the Queue). Back on an
 * open sheet closes the sheet and stays on the screen (the 0bd7b83 emulator walk: Back on More and Settings closed the
 * app or did nothing).
 */
@RunWith(RobolectricTestRunner::class)
class BackAndSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(DeviceStatus.UNAVAILABLE), config = mutableMapOf("cloud_enabled" to "true"))
        .also { Seed.shop(it.core) }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun on(tag: String) = rule.onNodeWithTag("screen:$tag").assertExists("on screen $tag")

    @Test fun backOnAnotherTabGoesToTheQueue() {
        rule.setContent { ChalkApp(world().core, Route.Queue) }
        rule.waitForIdle()
        for (tab in listOf("prices", "more")) {
            rule.onNodeWithTag("tab:$tab").performClick(); rule.waitForIdle()
            back()
            assertFalse(rule.activity.isFinishing, "Back on the $tab tab must not close the app")
            on("S2")
        }
    }

    @Test fun backGoesBackOneScreenAndClosesOnlyOnTheQueue() {
        rule.setContent { ChalkApp(world().core, Route.Queue) }
        rule.waitForIdle()
        rule.onNodeWithTag("tab:more").performClick(); rule.waitForIdle()
        rule.onNodeWithText(S("s15.title")).performScrollTo().performClick(); rule.waitForIdle()
        on("S15")
        back(); on("More")
        back(); on("S2")
        assertFalse(rule.activity.isFinishing)
        back()
        assertTrue(rule.activity.isFinishing, "Back on the Queue closes the app")
    }

    @Test fun backOnThePriceSheetClosesTheSheet() {
        rule.setContent { ChalkApp(world().core, Route.Prices) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s13.add")).performClick(); rule.waitForIdle()
        val sheet = assertNotNull(ShadowDialog.getLatestDialog(), "the price sheet opened")
        assertTrue(sheet.isShowing)
        rule.runOnUiThread { sheet.onBackPressed() }
        rule.waitForIdle()
        assertFalse(sheet.isShowing, "Back closed the sheet")
        assertFalse(rule.activity.isFinishing)
        on("S13")
    }
}
