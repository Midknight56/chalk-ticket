package com.midknightltd.chalkticket.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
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
 * With the keyboard up on a small phone (the keyboard 42% of the height) the page of a screen must still have room: a
 * fixed header and a fixed footer together once took all of it, so the page had no height and a person could not see
 * what they typed. The header and the footer then go into the scrolling page.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class KeyboardRoomTest(private val phone: Phone) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun phones(): List<Array<Any>> = listOf(Phone("small-360x640", 360, 640), Phone("narrow-320x568", 320, 568), Phone("tall-390x844-font200", 390, 844, fontScale = 2f)).map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() {
        TestShared.install()
        // The phone's own fonts, as MainActivity loads them: they are taller than the test runner's, and the loaded fonts stay
        // for the whole test run, so without this the answer depended on which test ran before.
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        RuntimeEnvironment.setQualifiers("w${phone.w}dp-h${phone.h}dp-xxhdpi")
        RuntimeEnvironment.setFontScale(phone.fontScale)
    }

    @Test fun theApprovePageKeepsRoomWithTheKeyboardUp() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            config = mutableMapOf("cloud_enabled" to "true"),
        ).also { Seed.shop(it.core) }
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true)
        Seed.readFitting(w.core, id, confirm = true)
        rule.setContent { ChalkApp(w.core, Route.Approve(id)) }
        rule.waitForIdle()
        val high = rule.onRoot().fetchSemanticsNode().size.height
        val d = rule.density.density
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (high * 0.42f).toInt()))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<ViewGroup>(android.R.id.content), insets)
        }
        rule.waitForIdle()
        // The page keeps room for a field and a line under it: two touch targets of 48 dp.
        val page = rule.onNode(hasTestTagStartingWith("body:")).fetchSemanticsNode().boundsInRoot.height
        val need = 96f * d
        assertTrue(page >= need, "${phone.name}: the page is ${page / d} dp high with the keyboard up, it needs ${need / d} dp (screen ${high / d} dp)")
    }
}

private fun hasTestTagStartingWith(prefix: String) =
    SemanticsMatcher("test tag starts with $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }
