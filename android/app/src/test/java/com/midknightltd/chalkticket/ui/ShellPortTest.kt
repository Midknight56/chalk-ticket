package com.midknightltd.chalkticket.ui

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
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

// The kit's screen fixes (kit 236e572), ported to this app's own screens, and this app's three tab bar.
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

    // Three tabs share one row at every text size. At 200% each label grows as large as fits whole in its third of the
    // width (up to full size), and the bar keeps under a quarter of a 568 high screen. Two rows of two (the kit's shape for
    // four tabs) took a third of the height and hid the search field.
    @Test @Config(qualifiers = "w320dp-h568dp", fontScale = 2f)
    fun largeTextTabsShareOneRowWithWholeLabelsAsLargeAsFit() {
        LinearFont.on(2f)
        rule.setContent { androidx.compose.foundation.layout.Box(Modifier.testTag("bar")) { BottomTabs(current = Tab.QUEUE, onTab = {}) } }
        val tabs = listOf("queue", "prices", "more").map { rule.onNodeWithTag("tab:$it").fetchSemanticsNode().boundsInRoot }
        assertTrue(tabs[0].top == tabs[1].top && tabs[1].top == tabs[2].top, "three tabs in one row")
        val height = rule.onNodeWithTag("bar").fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue(height < 568f / 4f, "the tab bar takes $height dp of 568")
        var widest = 0f
        val sizes = mutableSetOf<Float>()
        for (key in listOf("nav.queue", "nav.prices", "nav.more")) {
            val r = layouts(S(key)).single()
            assertTrue(r.lineCount == 1 && !r.hasVisualOverflow && !cut(r), "\"$key\" is not whole on one line")
            val density = r.layoutInput.density
            sizes += with(density) { r.layoutInput.style.fontSize.toPx() } / density.density
            widest = maxOf(widest, (r.getLineRight(0) - r.getLineLeft(0)) / density.density)
        }
        assertEquals(1, sizes.size, "the three labels share one size: $sizes")
        // The room for a label in its third: (320 less two 16 edges and two 12 gaps) / 3, less 8 of padding each side.
        val room = (320f - 32f - 24f) / 3f - 16f
        assertTrue(widest <= room + 0.5f, "the widest label is $widest dp in $room")
        assertTrue(sizes.single() >= 25.9f || widest >= room * 0.93f, "the labels are ${sizes.single()} dp and the widest uses $widest of $room: not the largest that fits")
    }

    @Test fun normalTextTabsStayInOneRow() {
        rule.setContent { BottomTabs(current = Tab.QUEUE, onTab = {}) }
        val b = listOf("queue", "prices", "more").map { rule.onNodeWithTag("tab:$it").fetchSemanticsNode().boundsInRoot }
        assertTrue(b[0].top == b[1].top && b[1].top == b[2].top, "three tabs in one row")
    }

    // A title of at most three lines steps down before it ends in an ellipsis (kit 236e572).
    @Test @Config(fontScale = 1.3f)
    fun aLongTitleStepsDownBeforeItIsCut() {
        val title = "Alterations for the Henderson wedding party on Birch Lane, Dartmouth"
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

    // The control for the input box word check (ScreensTest, narrow phone): a hint a small box cuts is found, so a
    // green run on every screen means the hints show.
    @Test @Config(fontScale = 2f)
    fun theInputWordCheckFindsACutHint() {
        LinearFont.on(2f)
        rule.setContent {
            androidx.compose.material3.OutlinedTextField(
                value = "", onValueChange = {}, singleLine = true,
                placeholder = { androidx.compose.material3.Text("Number, label or garment and a few more words") },
                modifier = Modifier.width(120.dp).height(56.dp),
            )
        }
        rule.waitForIdle()
        assertTrue(CaptureKit.cutHints(rule).isNotEmpty(), "the cut hint is found")
    }
}
