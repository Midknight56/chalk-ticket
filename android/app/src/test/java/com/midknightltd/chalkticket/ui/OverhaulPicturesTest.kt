package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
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
import java.io.File
import kotlin.test.assertTrue

/**
 * The five screens the overhaul draws (Queue, Note, Review, Approve, Ticket) as pictures, light and dark, at 390 x 844 dp
 * with normal text and at 320 x 568 dp with the text at 200%, written to build/captures/overhaul/<variant>/<screen>.png;
 * tools/dev/android_overhaul_receipts.py puts each beside the board's picture. The font scale is read back from the running
 * configuration, so a picture that did not render at the scale it names fails here instead of passing as a normal one.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class OverhaulPicturesTest(private val variant: Variant) {
    data class Variant(val name: String, val w: Int, val h: Int, val fontScale: Float, val dark: Boolean) {
        override fun toString() = name
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = listOf(
            Variant("390-light", 390, 844, 1f, false),
            Variant("390-dark", 390, 844, 1f, true),
            Variant("320-text200-light", 320, 568, 2f, false),
            Variant("320-text200-dark", 320, 568, 2f, true),
        ).map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        Tokens.dark = variant.dark
        // A true 200%, as on the board: every size doubles (Android 14 and newer grow large text less than that).
        LinearFont.on(variant.fontScale)
    }

    @After fun tearDown() {
        Tokens.dark = false
        LinearFont.off()
    }

    /** A tall screen shows a scrolling page from top to bottom in one picture, as the board's picture does. */
    private fun screenSize(tall: Boolean) {
        val h = if (!tall) variant.h else if (variant.fontScale > 1f) 3600 else 1500
        RuntimeEnvironment.setQualifiers("w${variant.w}dp-h${h}dp-${if (variant.dark) "night" else "notnight"}-xxhdpi")
        RuntimeEnvironment.setFontScale(variant.fontScale)
    }

    private fun shop() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.UNAVAILABLE),
        online = true,
        config = mutableMapOf("cloud_enabled" to "true"),
    ).also { Seed.shop(it.core) }

    /** Touch mode and no ripple: Robolectric never ends a press ripple, so a tab would show a grey patch. */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun TouchMode(content: @Composable () -> Unit) {
        val modes = LocalInputModeManager.current
        SideEffect { modes.requestInputMode(InputMode.Touch) }
        CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) { content() }
    }

    private fun shoot(screen: String, w: DebugWorld, start: Route, tall: Boolean = true) {
        screenSize(tall)
        rule.setContent { TouchMode { ChalkApp(w.core, start) } }
        rule.waitForIdle()
        val scale = rule.density.fontScale
        assertTrue(scale == variant.fontScale, "the picture ${variant.name}/$screen rendered at font scale $scale, not ${variant.fontScale}")
        CaptureKit.save(rule, "overhaul/${variant.name}/$screen")
        assertTrue(File(CaptureKit.dir, "overhaul/${variant.name}/$screen.png").exists(), "no picture written for ${variant.name}/$screen")
    }

    @Test fun queue() = shop().let { w ->
        Seed.ticket(w.core, rush = true, customer = "Dana Reyes")
        Seed.ticket(w.core, "jacket", "Grey tweed", due = "2026-11-12")
        Seed.ticket(w.core, "dress", "Green silk", due = "2026-11-30").also { Seed.readFitting(w.core, it, confirm = false) }
        Seed.approved(w.core)
        shoot("queue", w, Route.Queue, tall = false)
    }

    @Test fun note() = shop().let { w -> shoot("note", w, Route.Note(Seed.ticket(w.core))) }

    @Test fun review() = shop().let { w ->
        val id = Seed.ticket(w.core)
        shoot("review", w, Route.Review(id, Seed.readFitting(w.core, id, false)))
    }

    @Test fun approve() = shop().let { w ->
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true)
        Seed.readFitting(w.core, id, confirm = true)
        shoot("approve", w, Route.Approve(id))
    }

    @Test fun ticket() = shop().let { w ->
        val (id, v) = Seed.approved(w.core)
        shoot("ticket", w, Route.JobTicket(id, v))
    }
}
