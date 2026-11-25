package com.midknightltd.chalkticket.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The kit's screen fixes (kit 236e572, 51d88c6), ported to this app's own screens.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h1600dp")
class ShellPortTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
    }

    @After fun tearDown() = LinearFont.off()

    private fun layouts(text: String): List<TextLayoutResult> =
        rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n ->
            val out = mutableListOf<TextLayoutResult>()
            n.config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }?.action?.invoke(out)
            out.firstOrNull()
        }

    private fun breaksInside(r: TextLayoutResult): Boolean {
        val text = r.layoutInput.text.text
        return (0 until r.lineCount - 1).any { line ->
            val end = r.getLineEnd(line, visibleEnd = false)
            end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
        }
    }

    private fun cut(r: TextLayoutResult) = (0 until r.lineCount).any { r.isLineEllipsized(it) }

    // Above 1.3 times the text size the tab labels draw at full size, in rows of two (kit 51d88c6).
    @Test @Config(fontScale = 2f)
    fun largeTextTabsAreFullSizeInRowsOfTwo() {
        LinearFont.on(2f)
        rule.setContent { BottomTabs(current = Tab.QUEUE, onTab = {}) }
        val b = listOf("queue", "prices", "more").map { rule.onNodeWithTag("tab:$it").fetchSemanticsNode().boundsInRoot }
        assertEquals(b[0].top, b[1].top, "Queue and Prices share a row")
        assertTrue(b[2].top > b[0].top, "More is on the second row")
        for (key in listOf("nav.queue", "nav.prices", "nav.more")) {
            val r = layouts(S(key)).single()
            val density = r.layoutInput.density
            val drawn = with(density) { r.layoutInput.style.fontSize.toPx() } / density.density
            assertTrue(drawn >= 25.9f, "\"$key\" is drawn at $drawn dp, full size is 26")
            assertTrue(!cut(r) && !breaksInside(r), "\"$key\" is cut or broken")
        }
    }

    @Test fun normalTextTabsStayInOneRow() {
        rule.setContent { BottomTabs(current = Tab.QUEUE, onTab = {}) }
        val b = listOf("queue", "prices", "more").map { rule.onNodeWithTag("tab:$it").fetchSemanticsNode().boundsInRoot }
        assertTrue(b[0].top == b[1].top && b[1].top == b[2].top, "three tabs in one row")
    }

    // A title of at most three lines steps down before it ends in an ellipsis (kit 236e572).
    @Test @Config(fontScale = 1.3f)
    fun aLongTitleStepsDownBeforeItIsCut() {
        val title = "Ticket for the wedding party alterations of the Henderson family on Birch Lane"
        rule.setContent { TopBar(title = title, bar = BarState("Saved", false, "Cloud only", {}), onBack = null) }
        val r = layouts(title).single()
        assertTrue(!cut(r), "the title ends in an ellipsis")
        assertTrue(!breaksInside(r), "the title breaks inside a word")
    }

    // A customer name with one long word stays whole on the queue card at the largest text (kit 236e572, row names).
    @Test @Config(fontScale = 2f)
    fun aLongCustomerNameStaysWholeOnTheTicketCard() {
        LinearFont.on(2f)
        val name = "Counterrevolutionaries"
        val core = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(DeviceStatus.UNAVAILABLE)).also { Seed.shop(it.core) }.core
        val id = Seed.ticket(core, customer = name)
        rule.setContent { TicketCard(core.workspace.value.tickets.getValue(id), overdue = false, outOfDate = false, customer = name) {} }
        val r = layouts(name).single()
        assertTrue(!breaksInside(r), "the customer name breaks inside the word")
        assertTrue(!cut(r), "the customer name is cut")
    }
}
