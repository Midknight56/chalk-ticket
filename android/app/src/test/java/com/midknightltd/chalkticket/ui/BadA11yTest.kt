package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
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

/** The accessibility checks must fail a screen that breaks each rule, or a green screen test proves nothing. */
@RunWith(RobolectricTestRunner::class)
class BadA11yTest {
    @get:Rule val rule = createComposeRule()

    @Test fun eachBrokenRuleIsNamed() {
        RuntimeEnvironment.setQualifiers("w360dp-h640dp-xxhdpi")
        RuntimeEnvironment.setFontScale(2f)
        // The app's real fonts: Robolectric's default font has fake sizes, so text never looks cut with it.
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        rule.setContent {
            Box {
                // Read first but drawn lower: focus would go back up to the next one.
                Box(Modifier.offset(16.dp, 300.dp).size(120.dp, 48.dp).clickable {}.testTag("lower")) { Text("Lower") }
                Box(Modifier.offset(16.dp, 40.dp).size(120.dp, 48.dp).clickable {}.testTag("upper")) { Text("Upper") }
                // A control with nothing for TalkBack to say.
                Box(Modifier.offset(200.dp, 300.dp).size(48.dp, 48.dp).clickable {})
                // At the largest font this no longer fits on one line.
                Box(Modifier.offset(16.dp, 400.dp).width(120.dp)) { Text("Not saved to your account yet", style = Type.body, maxLines = 1) }
                // A tile too narrow for one word: the word breaks in the middle.
                Box(Modifier.offset(16.dp, 500.dp).width(60.dp)) { Text("Trousers", style = Type.body) }
                // A string shown before its value was put in (kit bc8c337).
                Box(Modifier.offset(16.dp, 560.dp).width(300.dp)) { Text("Copy in {language}", style = Type.body) }
            }
        }
        val p = CaptureKit.layoutProblems(rule, 360, rule.density.density)
        assertTrue(p.any { it.contains("no TalkBack name") }, p.toString())
        assertTrue(p.any { it.startsWith("focus goes back up: upper after lower") }, p.toString())
        assertTrue(p.any { it.startsWith("cut text") }, p.toString())
        assertTrue(p.any { it.startsWith("word split across lines: \"Trousers\"") }, p.toString())
        assertTrue(p.any { it.contains("shows the unfilled slot \"{language}\"") }, p.toString())
    }
}
