package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.hybridkit.fake.FakeAnswer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import kotlin.test.assertTrue

/**
 * The taps, waits and fake answers the Android path journeys share (spec C 9e E-A1 and E-A2). Runner free: the same
 * journeys run under Robolectric on the PC (src/test, AndroidPathKit) and on an emulator (src/androidTest).
 */
abstract class PathKit {
    @get:Rule val rule = createComposeRule()

    private val realPrinter = TicketPaper.sendToPrinter
    protected var printed = 0

    // The print system step is a stand-in that counts pages handed to it (Robolectric cannot load a page; on a phone the
    // system print dialog would stop the journey). The real page to PDF step is proved by androidTest TicketPdfTest.
    /** Points Shared at the shared folder: files on the PC, the app's assets on a phone. */
    protected abstract fun installShared()

    /** A file under shared/fixtures, as JSON. */
    protected abstract fun fixture(name: String): JsonObject

    @Before fun setUpPath() {
        installShared()
        TicketPaper.sendToPrinter = { _, _, _, done -> printed++; done(true) }
    }

    @After fun tearDownPath() { TicketPaper.sendToPrinter = realPrinter }

    protected fun answer(g: String, i: Int, match: String): FakeAnswer {
        val lines = fixture("model-answers/$g.json").getValue("fittings").jsonArray[i].jsonObject.getValue("lines")
        return FakeAnswer("read_note", match = match, obj = buildJsonObject { put("lines", lines) })
    }

    protected var cur: DebugWorld? = null

    /**
     * Presses the hold bar for [ms] and lets go. The test clock stops moving by itself while the finger is down, or
     * waiting for idle would run the 1.2 s chalk stroke to its end however short the press.
     */
    protected fun holdFor(ms: Long) {
        runCatching { tag("btn:hold").performScrollTo() }
        rule.mainClock.autoAdvance = false
        try {
            tag("btn:hold").performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(ms)
            tag("btn:hold").performTouchInput { up() }
            rule.mainClock.advanceTimeBy(2_000)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
    }

    protected fun tag(t: String): SemanticsNodeInteraction = rule.onNodeWithTag(t, useUnmergedTree = true)
    protected fun tap(t: String) {
        rule.waitForIdle()
        runCatching { tag(t).performScrollTo() } // a node outside a scrolling list has nothing to scroll
        tag(t).performClick()
        rule.waitForIdle()
    }
    protected fun btn(key: String) = tap("btn:${S(key)}")
    /** The What goes up sheet's yes: "Send if needed" for a read with the device model ready (spec C 1256), else "Send". */
    protected fun sendSheet() = if (has("btn:${S("s17.sendIfNeeded")}")) btn("s17.sendIfNeeded") else btn("s17.send")
    protected fun has(t: String) = rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    protected fun hasText(s: String) = rule.onAllNodesWithText(s, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    protected fun waitFor(what: String, ok: () -> Boolean) {
        runCatching { rule.waitUntil(10_000) { rule.waitForIdle(); ok() } }
        assertTrue(ok(), "$what. state: ${state()}")
    }

    protected fun state(): String {
        val w = cur ?: return "no world"
        val ws = w.core.workspace.value
        val screens = tagsStarting("screen:")
        return "screens=$screens fittings=${ws.fittings.values.flatten().map { "${it.id} readBy=${it.readBy} lines=${it.lines.size} dropped=${it.dropped.map { d -> d.reason }}" }} " +
            "reads=${w.core.reads.value} calls=${w.engine.calls.map { it.spec }} gate=${w.core.gate.state.value} sheet=${w.core.sheet.value}"
    }
    protected fun dump(s: String) = println("PATH: $s")
    protected fun tagOf(n: androidx.compose.ui.semantics.SemanticsNode): String? =
        n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }
    protected fun tagsStarting(prefix: String): List<String> =
        rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("tag starts $prefix") { tagOf(it)?.startsWith(prefix) == true }, useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { tagOf(it) }
    protected fun pinAnswers(): List<String> = tagsStarting("chip:R")
        .filter { it == "chip:R10:asym_yes" || it == "chip:R21:op:shorten" }

}
