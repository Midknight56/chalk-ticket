package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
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

// Every shorthand chip under the note shows whole on a 320 dp phone at 200% text: a row that scrolls sideways showed the
// last one cut, with nothing to say it scrolls. As on the web, the chips wrap.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp-xxhdpi", fontScale = 2f)
class NoteChipsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        LinearFont.on(2f)
    }

    @After fun tearDown() = LinearFont.off()

    @Test fun theNoteOffersTheDownload() {
        val world = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(DeviceStatus.DOWNLOADABLE))
        Seed.shop(world.core)
        world.core.updateShop { it.copy(deviceOnly = true) }
        val id = Seed.ticket(world.core)
        kotlinx.coroutines.runBlocking { world.core.gate.refresh() }
        rule.setContent { ChalkApp(world.core, Route.Note(id)) }
        rule.onNodeWithText("Get the model").assertExists()
    }

    @Test fun everyShorthandChipShowsWhole() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(DeviceStatus.UNAVAILABLE)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        val wide = 320f * rule.density.density
        val cut = S.list("s5.chips").mapNotNull { c ->
            val chip = rule.onNodeWithTag("chip:short:$c")
            // Only up and down: a chip off to the side must be a fault, not something this test drags into view.
            val node = chip.fetchSemanticsNode()
            if (node.positionInRoot.x >= -0.5f && node.positionInRoot.x + node.size.width <= wide + 0.5f) null
            else "$c from ${(node.positionInRoot.x / rule.density.density).toInt()} to ${((node.positionInRoot.x + node.size.width) / rule.density.density).toInt()} dp"
        }
        assertEquals(emptyList<String>(), cut, "shorthand chips off the side of a 320 dp screen")
        rule.onNodeWithTag("chip:short:${S.list("s5.chips").last()}").let { runCatching { it.performScrollTo() } }
        rule.waitForIdle()
        CaptureKit.save(rule, "note-chips/note")
    }
}
