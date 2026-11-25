package com.midknightltd.chalkticket.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.chalkticket.data.getModel
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertTrue

/**
 * Every screen with the tab bar, on a 320 x 568 dp phone at 200% text with the phone's status and navigation bars and the
 * model download running, and again with the keyboard over the lower 42% where there is a text field: the area that
 * scrolls keeps at least a quarter of the screen. Squeezed under that, rows are out of reach though every button keeps
 * its size.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ScrollRoomKeyboardTest(private val name: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun screens(): List<Array<Any>> = listOf("queue", "prices", "more").map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() {
        TestShared.install()
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xxhdpi")
        RuntimeEnvironment.setFontScale(2f)
        LinearFont.on(2f)
    }

    @After fun tearDown() = LinearFont.off()

    @Test fun theScrollAreaKeepsAQuarterOfTheScreen() {
        // The model download is running, held at 60 percent, so its line shows.
        val hold = kotlinx.coroutines.CompletableDeferred<Unit>()
        val device = FakeDeviceControl(status = DeviceStatus.DOWNLOADABLE).apply { downloadPercents = listOf(25, 60); holdAfterProgress = hold }
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device,
            config = mutableMapOf("cloud_enabled" to "true"),
        ).also { Seed.shop(it.core); Seed.ticket(it.core, customer = "Dana Reyes"); kotlinx.coroutines.runBlocking { it.core.start(); it.core.gate.refresh() } }
        val dest = when (name) {
            "queue" -> Route.Queue
            "prices" -> Route.Prices
            else -> Route.More
        }
        var view: android.view.View? = null
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            ChalkApp(w.core, dest)
        }
        rule.waitForIdle()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch { w.core.getModel() }
        var i = 0
        while (i++ < 40 && (w.core.gate.state.value as? GateState.Downloading)?.percent != 60) { Thread.sleep(25); rule.waitForIdle() }
        assertTrue(w.core.gate.state.value is GateState.Downloading, "the download is running")
        areasKeepAQuarter(view!!, 0f, "with the bars")
        // A screen with no text field never has a keyboard over it.
        if (rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) return
        // The person taps a field: it takes the focus, then the keyboard rises. The whole field then sits between the
        // status bar and the keyboard, not only some room to scroll to it.
        val field = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = false)[0]
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        areasKeepAQuarter(view!!, 568f * 0.42f, "with the bars and the keyboard")
        val node = field.fetchSemanticsNode()
        val density = rule.density.density
        val top = node.boundsInRoot.top / density
        val bottom = node.boundsInRoot.bottom / density
        val whole = node.size.height / density
        val keyboardTop = 568f - 568f * 0.42f
        assertTrue(node.config.getOrElseNullable(SemanticsProperties.Focused) { null } == true, "$name: the field has the focus")
        assertTrue(bottom - top >= whole - 0.5f && top >= 24f - 0.5f && bottom <= keyboardTop + 0.5f, "$name: the focused field shows $top to $bottom dp of its $whole dp; the room is 24 to $keyboardTop")
        hold.complete(Unit)
    }

    private fun areasKeepAQuarter(view: android.view.View, keyboard: Float, how: String) {
        SystemBars.show(rule, view, keyboard)
        CaptureKit.save(rule, "scroll-room/$name${if (keyboard > 0f) "-keyboard" else ""}")
        val areas = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { !it.config.contains(SemanticsProperties.EditableText) }
            .map { it.boundsInRoot.height / rule.density.density }
        assertTrue(areas.isNotEmpty(), "$name has an area that scrolls")
        assertTrue(areas.all { it >= 568f / 4f }, "$name $how: scroll areas of $areas dp, under a quarter of 568")
    }
}
