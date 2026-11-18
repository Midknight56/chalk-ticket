package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertTrue

/** The layout check must fail a layout that breaks each rule, or a green screen test proves nothing. */
@RunWith(RobolectricTestRunner::class)
class BadLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun eachBrokenRuleIsNamed() {
        RuntimeEnvironment.setQualifiers("w360dp-h640dp-xxhdpi")
        rule.setContent {
            Box(Modifier.padding(start = 40.dp, top = 200.dp).width(20.dp)) {
                Text("Not saved to your account yet", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(start = 4.dp, top = 40.dp)) {
                Box(Modifier.size(80.dp, 30.dp).clickable {}.testTag("short")) { Text("Short") }
                Box(Modifier.padding(start = 4.dp).size(80.dp, 48.dp).clickable {}.testTag("close")) { Text("Close", Modifier.width(78.dp)) }
                Text("2025-11-17")
            }
        }
        val p = CaptureKit.layoutProblems(rule, 360, rule.density.density)
        kotlin.test.assertTrue(p.any { it.startsWith("raw date on screen") }, p.toString())
        assertTrue(p.any { it.startsWith("short: touch size") }, p.toString())
        assertTrue(p.any { it.startsWith("short: 4 / ") }, p.toString())
        assertTrue(p.any { it.startsWith("close: text") }, p.toString())
        assertTrue(p.any { it.contains("apart on one row") }, p.toString())
        assertTrue(p.any { it.startsWith("cut text") }, p.toString())
    }
}
