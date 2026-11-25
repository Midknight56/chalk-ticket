package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/**
 * Drawn text stands out from what is behind it, measured on the pixels (CaptureKit.contrastProblems, part of
 * layoutProblems, which ScreensTest runs on every screen). A palette test checks only the pairs it lists.
 */
@RunWith(RobolectricTestRunner::class)
class ContrastCheckTest {
    @get:Rule val rule = createComposeRule()

    /** The check catches what it is for: pale words on white are named, dark words on white are not. */
    @Test fun aPlantedPaleTextIsNamed() {
        rule.setContent {
            Column(Modifier.background(Color.White)) {
                Text("Pale words", color = Color(0xFFCDEFE6))
                Text("Dark words", color = Color(0xFF0B2233))
                Text("Gone words", color = Color.White)
                Text("!", color = Color(0xFF0B2233))
            }
        }
        val named = CaptureKit.contrastProblems(rule)
        assertTrue(named.size == 2 && "Pale words" in named[0] && "Gone words" in named[1],
            "the pale and the white on white words are named, the dark words and the dark \"!\" are not: $named")
    }

    /** A hold button that is off says so, as every other button does: the screen reader hears it, and the contrast
     *  rule leaves its faint words alone. It said nothing, so it read as a button with words at 2.04 to 1. */
    @Test fun theHoldButtonThatIsOffSaysSo() {
        com.midknightltd.chalkticket.logic.TestShared.install()
        val on = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { HoldToApprove(enabled = on.value) {} }
        rule.onNodeWithTag("btn:hold").assertIsNotEnabled()
        rule.runOnIdle { on.value = true }
        rule.onNodeWithTag("btn:hold").assertIsEnabled()
    }
}
