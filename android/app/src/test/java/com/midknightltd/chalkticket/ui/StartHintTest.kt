package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Pixel walk: "Start" on the first run is off until a unit is picked, with no word saying why; the tester tapped it three
 * times. While no unit is picked a line under the button says what to do; once cm or in is picked the line goes.
 */
@RunWith(RobolectricTestRunner::class)
class StartHintTest : AndroidPathKit() {
    @Test fun startSaysWhyItIsOffUntilAUnitIsPicked() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = false, signedIn = false).also { cur = it }
        rule.setContent { ChalkApp(w.core) }
        waitFor("the first screen") { has("screen:S1") }
        tap("btn:${S("common.skip")}")
        waitFor("the unit choices") { has("btn:unit:cm") }
        assertTrue(has("s1:unitHint"), "a line under Start says why it is off")
        assertTrue(hasText(S("s1.pickUnit")), "the line says to pick cm or in")
        tap("btn:unit:cm")
        rule.waitForIdle()
        assertFalse(has("s1:unitHint"), "the line goes once a unit is picked")
    }
}
