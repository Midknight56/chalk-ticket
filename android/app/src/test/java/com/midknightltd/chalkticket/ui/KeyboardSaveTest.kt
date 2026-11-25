package com.midknightltd.chalkticket.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertTrue

/**
 * A 320 x 568 dp phone at a normal text size with the keyboard up (42% of the height), the app's own fonts: after a tap in a
 * text field of the Note and Line screens, the field shows (a touch row of it at least) above the keyboard, and the screen's
 * main button (Read note on the Note, which saves by itself; Save on the Line) shows whole, with no scrolling by hand.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class KeyboardSaveTest(private val screen: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun screens(): List<Array<Any>> = listOf("note", "line-first-field", "line-last-field").map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xxhdpi")
    }

    @Test fun theFieldAndTheMainButtonShowAboveTheKeyboard() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            config = mutableMapOf("cloud_enabled" to "true"),
        ).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val start: Route = if (screen == "note") Route.Note(id) else Route.LineEdit(id, Seed.readFitting(w.core, id, false))
        rule.setContent { ChalkApp(w.core, start) }
        rule.waitForIdle()
        val fields = rule.onAllNodes(hasSetTextAction())
        val at = if (screen == "line-last-field") fields.fetchSemanticsNodes().size - 1 else 0
        fields[at].performScrollTo().performClick()
        rule.waitForIdle()
        val high = rule.onRoot().fetchSemanticsNode().size.height
        val px = (high * 0.42f).toInt()
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<ViewGroup>(android.R.id.content), insets)
        }
        rule.waitForIdle()
        // A picture for the review; the keyboard would cover everything under the line at 58% of the height.
        CaptureKit.save(rule, "keyboard/$screen")
        val d = rule.density.density
        val top = (high - px).toFloat()
        val field = rule.onAllNodes(hasSetTextAction())[at].fetchSemanticsNode().boundsInRoot
        val label = if (screen == "note") S("s5.readLater").takeIf { has("btn:$it") } ?: S("s5.read") else S("common.save")
        val button = rule.onNodeWithTag("btn:$label").fetchSemanticsNode()
        val shown = button.boundsInRoot
        val measured = "field shows ${field.height / d} dp (to ${field.bottom / d}), button shows ${shown.height / d} of ${button.size.height / d} dp (to ${shown.bottom / d}), keyboard top ${top / d}"
        assertTrue(field.height / d >= 47.5f && field.bottom <= top + 1f, "$screen: the field does not show: $measured")
        assertTrue(shown.height >= button.size.height - 1f && shown.height > 0f && shown.bottom <= top + 1f, "$screen: \"$label\" does not show: $measured")
    }

    private fun has(tag: String) = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
}
