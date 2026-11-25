package com.midknightltd.chalkticket.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.graphics.Insets
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.getModel
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.midknightltd.hybridkit.preview.Decision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A 320 x 568 dp phone at a true 200% text size, with its own bars (24 dp above, 48 dp below), the model download
 * running and a 260 dp keyboard: on every screen and sheet with a text field, each field with focus shows whole (as tall
 * on screen as it is) inside the part the keyboard leaves, nothing pinned on it, every area that scrolls keeps a quarter
 * of the screen, and the main button can be brought there, whole. The tab screen with no field keeps that quarter too.
 * A box shrunk to nothing is still "inside" its scroll area, so the shown height is held against the real one.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollRoomKeyboardTest(private val name: String) {
    companion object {
        const val KEYBOARD = 260f

        /** Screens and sheets with a text field, each with its main button's words (a string key); "" has no main button. */
        private val FORMS = mapOf(
            "queue" to "s2.new", "newTicket" to "s3.saveAndWrite", "editTicket" to "common.save", "note" to "s5.read",
            "lineEdit" to "common.save", "pickup" to "s11.now", "history" to "", "priceAdd" to "common.save",
            "pricePaste" to "s13.read", "settings" to "", "customerEdit" to "common.save",
        )
        private val NO_FIELD = listOf("prices", "more")

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun screens(): List<Array<Any>> = (FORMS.keys + NO_FIELD + "control").map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var view: android.view.View? = null

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xxhdpi")
        RuntimeEnvironment.setFontScale(2f)
        LinearFont.on(2f)
    }

    @After fun tearDown() = LinearFont.off()

    private fun start(w: DebugWorld): Route {
        val core = w.core
        return when (name) {
            "queue" -> Route.Queue.also { Seed.ticket(core, customer = "Dana Reyes") }
            "newTicket" -> Route.NewTicket()
            "editTicket" -> Route.NewTicket(Seed.ticket(core))
            "note" -> Route.Note(Seed.ticket(core))
            "lineEdit" -> Seed.ticket(core).let { Route.LineEdit(it, Seed.readFitting(core, it, false)) }
            "pickup" -> Route.Pickup(Seed.approved(core).first)
            "history" -> Route.History
            "priceAdd", "pricePaste", "prices" -> Route.Prices.also { Seed.prices(core) }
            "settings" -> Route.Settings
            "customerEdit" -> Route.Customers.also { Seed.ticket(core, customer = "Dana Reyes") }
            "more" -> Route.More
            else -> error(name)
        }
    }

    /** The taps that open a sheet over the first screen. */
    private fun openSheet(w: DebugWorld) {
        val tap = when (name) {
            "priceAdd" -> hasText(S("s13.add")) and hasClickAction()
            "pricePaste" -> hasText(S("s13.paste")) and hasClickAction()
            "customerEdit" -> hasTestTag("customer:${w.core.customers.value.customers.values.first().id}")
            else -> return
        }
        rule.onNode(tap).apply { runCatching { performScrollTo() } }.performClick()
        rule.waitForIdle()
    }

    /** The phone's bars (and the keyboard) reach every window on the screen: a bottom sheet is a window of its own. */
    private fun bars(keyboard: Boolean) {
        val sheets = rule.onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view }
        (listOf(view!!) + sheets).distinctBy { it.rootView }.forEach { SystemBars.show(rule, it, if (keyboard) KEYBOARD else 0f) }
        val d = rule.density.density
        rule.runOnUiThread {
            val b = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (24 * d).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * d).toInt()))
            if (keyboard) b.setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (KEYBOARD * d).toInt())).setVisible(WindowInsetsCompat.Type.ime(), true)
            sheets.filter { it.rootView != view!!.rootView }.forEach { ViewCompat.dispatchApplyWindowInsets(it.rootView, b.build()) }
        }
        rule.waitForIdle()
    }

    private fun SemanticsNode.viewport(): Rect? {
        var p = parent
        while (p != null) {
            if (p.config.contains(SemanticsProperties.VerticalScrollAxisRange)) return p.boundsInRoot
            p = p.parent
        }
        return null
    }

    private fun SemanticsNode.inside(tag: String): Boolean {
        var p: SemanticsNode? = this
        while (p != null) {
            if (p.config.getOrNull(SemanticsProperties.TestTag) == tag) return true
            p = p.parent
        }
        return false
    }

    /** What hides [node]: the keyboard, the edge of its scroll area, or a pinned footer. Empty when it shows whole. */
    private fun covers(node: SemanticsNode, what: String): List<String> {
        val d = rule.density.density
        val shown = 568f * d - KEYBOARD * d
        val r = node.boundsInRoot
        val out = mutableListOf<String>()
        fun dp(v: Float) = (v / d).toInt()
        // Shown whole: what is on screen is as tall as the thing itself. A box taller than the room over the keyboard
        // (a long note) cannot be, so a quarter of the screen of it is enough.
        val tall = node.size.height > shown - 24 * d
        val whole = if (tall) r.height / d >= 568f / 4f else r.height + 1f >= node.size.height && node.size.height > 0
        if (!whole) out += "$what shows ${dp(r.height)} of ${dp(node.size.height.toFloat())} dp"
        if (r.bottom > shown + 0.5f) out += "$what ends at ${dp(r.bottom)} dp, under the keyboard (from ${dp(shown)})"
        node.viewport()?.let { v ->
            if (r.top < v.top - 0.5f || r.bottom > v.bottom + 0.5f) out += "$what ${dp(r.top)} to ${dp(r.bottom)} dp, its scroll area shows ${dp(v.top)} to ${dp(v.bottom)}"
        }
        if (!node.inside("footer")) {
            rule.onAllNodes(hasTestTag("footer"), useUnmergedTree = true).fetchSemanticsNodes().filter { it.root == node.root }.forEach { bar ->
                if (bar.boundsInRoot.overlaps(r)) out += "$what ${dp(r.top)} to ${dp(r.bottom)} dp, the pinned footer covers it from ${dp(bar.boundsInRoot.top)}"
            }
        }
        return out
    }

    private fun smallAreas(how: String): List<String> {
        val d = rule.density.density
        val areas = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { !it.config.contains(SemanticsProperties.EditableText) }.map { it.boundsInRoot.height / d }
        if (areas.isEmpty()) return listOf("$name $how: nothing scrolls")
        return areas.filter { it < 568f / 4f }.map { "$name $how: the page is ${it.toInt()} dp (needs 142)" }
    }

    @Test fun fieldsAndTheMainButtonShowWholeAndThePageKeepsRoom() {
        if (name == "control") {
            // The check itself: a field in a page squeezed to 4 dp is "inside" its scroll area, and must still be reported.
            rule.setContent {
                view = androidx.compose.ui.platform.LocalView.current
                Column(Modifier.height(4.dp).verticalScroll(rememberScrollState())) { InkField("", {}, "Name") }
            }
            rule.waitForIdle()
            val field = covers(rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).fetchSemanticsNode(), "the field")
            assertTrue(field.any { it.startsWith("the field shows") }, "a squeezed field is reported: $field")
            assertTrue(smallAreas("squeezed").isNotEmpty(), "a squeezed page is reported")
            return
        }
        // The model download is running, held at 60 percent, so its words show.
        val hold = CompletableDeferred<Unit>()
        val device = FakeDeviceControl(DeviceStatus.DOWNLOADABLE).apply { downloadPercents = listOf(25, 60); holdAfterProgress = hold }
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device, config = mutableMapOf("cloud_enabled" to "true"))
            .also {
                Seed.shop(it.core)
                // A cloud ask that starts by itself (the second reader on a sample ticket) is answered "not this time": the
                // forms are what is measured here, and the consent sheet has no field.
                it.core.whatGoesUp.presenter = PreviewPresenter { Decision.NOT_NOW }
                runBlocking { it.core.start(); it.core.gate.refresh() }
            }
        val first = start(w)
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            ChalkApp(w.core, first)
        }
        rule.waitForIdle()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch { w.core.getModel() }
        var i = 0
        while (i++ < 40 && (w.core.gate.state.value as? GateState.Downloading)?.percent != 60) { Thread.sleep(25); rule.waitForIdle() }
        assertTrue(w.core.gate.state.value is GateState.Downloading, "the download is running")
        bars(keyboard = false)
        openSheet(w)
        val faults = mutableListOf<String>()

        val editable = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)
        val count = rule.onAllNodes(editable).fetchSemanticsNodes().size
        val button = FORMS[name]
        if (button == null) {
            assertEquals(0, count, "$name is listed as a screen with no field")
            faults += smallAreas("with the bars")
        } else {
            assertTrue(count > 0, "$name: text fields")
            for (at in 0 until count) {
                bars(keyboard = false)
                val field = rule.onAllNodes(editable)[at]
                runCatching { field.performScrollTo() }
                field.performClick()
                rule.waitForIdle()
                bars(keyboard = true)
                runCatching { field.performScrollTo() }
                rule.waitForIdle()
                faults += covers(field.fetchSemanticsNode(), "field ${at + 1}")
                if (at == 0) {
                    CaptureKit.save(rule, "keyboard/$name")
                    faults += smallAreas("with the keyboard")
                }
            }
            if (button.isNotEmpty()) {
                bars(keyboard = true)
                // The whole button (its frame, not only its words), as one node of the merged tree.
                val b = rule.onAllNodes(hasText(S(button)) and hasClickAction())[0]
                if (b.fetchSemanticsNode().viewport() != null) runCatching { b.performScrollTo() }
                rule.waitForIdle()
                faults += covers(b.fetchSemanticsNode(), "the ${S(button)} button")
                CaptureKit.save(rule, "keyboard/$name-button")
            }
        }
        hold.complete(Unit)
        assertEquals(emptyList(), faults, name)
    }
}
