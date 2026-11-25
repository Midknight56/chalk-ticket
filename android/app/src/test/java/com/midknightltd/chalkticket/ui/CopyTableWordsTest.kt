package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals

/**
 * The customer copy's table in Spanish and French wraps at word ends only. At 390 dp the side column broke "izquierdo"
 * into "izquierd" and "o" (25 Nov).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class CopyTableWordsTest(private val width: Int, private val scale: Float, private val lang: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} dp, text {1}, {2}")
        fun cases(): List<Array<Any>> = listOf(390 to 1f, 360 to 1f, 320 to 1f, 320 to 1.25f, 320 to 2f)
            .flatMap { (w, s) -> listOf("es", "fr").map { arrayOf<Any>(w, s, it) } }
    }

    @get:Rule val rule = createComposeRule()

    @org.junit.Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        // A tall screen, so the whole table is drawn.
        RuntimeEnvironment.setQualifiers("w${width}dp-h2400dp-xxhdpi")
        RuntimeEnvironment.setFontScale(scale)
        LinearFont.on(scale)
    }

    @After fun tearDown() = LinearFont.off()

    @Test fun noWordBreaksInsideItself() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        w.core.whatGoesUp.presenter = com.midknightltd.hybridkit.preview.PreviewPresenter { com.midknightltd.hybridkit.preview.Decision.SEND }
        Seed.shop(w.core)
        runBlocking { w.core.start() }
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        rule.waitForIdle()
        rule.onNodeWithTag("chip:lang:$lang").performClick()
        rule.waitForIdle()
        CaptureKit.save(rule, "copy-words/$width-$scale-$lang")
        assertEquals(emptyList(), CaptureKit.brokenWords(rule))
    }
}
