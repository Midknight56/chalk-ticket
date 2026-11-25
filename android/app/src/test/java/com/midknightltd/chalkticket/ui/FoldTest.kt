package com.midknightltd.chalkticket.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertTrue

/**
 * Every screen with pinned parts on a 320 x 568 dp phone with the app's own fonts. At a true 200% text size the page keeps
 * at least a third of the screen, and a screen's footer scrolls with the page (a pinned header, footer and tabs left the
 * page almost nothing). At a normal text size the footer stays pinned under the page.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class FoldTest(private val screen: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun screens(): List<Array<Any>> = listOf(
            "gate", "tour", "queue", "new-ticket", "ticket", "note", "line-editor", "approve", "job-ticket", "pickup", "prices", "sent", "copy",
        ).map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
    }

    @After fun tearDown() = LinearFont.off()

    private fun open(scale: Float) {
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xxhdpi")
        RuntimeEnvironment.setFontScale(scale)
        LinearFont.on(scale)
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            config = mutableMapOf("cloud_enabled" to "true"),
        )
        if (screen != "tour") Seed.shop(w.core)
        val c = w.core
        val start: Route = when (screen) {
            "gate" -> Route.Gate
            "tour" -> Route.Tour
            "queue" -> { Seed.ticket(c, rush = true, customer = "Dana Reyes"); Route.Queue }
            "new-ticket" -> Route.NewTicket()
            "ticket" -> Route.Ticket(Seed.approved(c).first)
            "note" -> Route.Note(Seed.ticket(c))
            "line-editor" -> Seed.ticket(c).let { Route.LineEdit(it, Seed.readFitting(c, it, false)) }
            "approve" -> { Seed.prices(c); Seed.ticket(c, rush = true).also { Seed.readFitting(c, it, confirm = true) }.let { Route.Approve(it) } }
            "job-ticket" -> Seed.approved(c).let { (id, v) -> Route.JobTicket(id, v) }
            "pickup" -> Route.Pickup(Seed.approved(c).first)
            "prices" -> { Seed.prices(c); Route.Prices }
            "sent" -> Route.Sent
            else -> Route.Copy(Seed.approved(c).first)
        }
        rule.setContent { ChalkApp(c, start) }
        rule.waitForIdle()
        if (screen == "tour") {
            repeat(3) { rule.onNodeWithText(S("common.next")).performClick(); rule.waitForIdle() }
        }
    }

    private val body = SemanticsMatcher("the page of a screen") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("body:") == true }
    private fun footers() = rule.onAllNodes(hasTestTag("footer")).fetchSemanticsNodes().size
    private fun footersInPage() = rule.onAllNodes(hasTestTag("footer") and hasAnyAncestor(body)).fetchSemanticsNodes().size

    @Test fun atLargeTextThePageKeepsAThirdAndTheFooterScrolls() {
        open(2f)
        val d = rule.density.density
        CaptureKit.save(rule, "fold/$screen")
        val page = rule.onNode(body).fetchSemanticsNode().boundsInRoot.height / d
        assertTrue(page >= 568f / 3f, "$screen at 200%: the page has $page dp of 568 (footers ${footers()}, in the page ${footersInPage()})")
        assertTrue(footers() == footersInPage(), "$screen at 200%: the footer is pinned (the page has $page dp of 568)")
        assertTrue(cutTexts().isEmpty(), "$screen at 200%: text cut off at the foot of its box: ${cutTexts()}")
        if (footers() > 0) {
            rule.onNodeWithTag("footer").performScrollTo()
            rule.waitForIdle()
            CaptureKit.save(rule, "fold/$screen-end")
        }
    }

    /** Texts whose box is lower than their lines need, so a part of the words does not show. */
    private fun cutTexts(): List<String> = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().mapNotNull { n ->
            val layouts = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.firstOrNull()?.takeIf { it.didOverflowHeight }?.layoutInput?.text?.text
        }

    @Test fun atNormalTextTheFooterStaysPinned() {
        open(1f)
        assertTrue(footersInPage() == 0, "$screen at 100%: the footer left its place under the page")
    }
}
