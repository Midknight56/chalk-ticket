package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec 16.A6 (line 3383): the fixed Spanish and French dictionaries have no language review yet ("reviewed": false), so
 * S18 labels them "Check this translation." and the copy itself carries the same line in its own language.
 */
@RunWith(RobolectricTestRunner::class)
class CheckTranslationTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    @Test fun spanishAndFrenchSayCheckThisTranslationEnglishDoesNot() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        waitFor("the copy") { has("copy") }
        assertFalse(hasText("Check this translation."), "English is the source, not a translation")
        tap("chip:lang:es")
        waitFor("the label") { hasText("Check this translation.") }
        assertTrue(hasText("Revise esta traducción."), "the Spanish copy carries it")
        if (has("btn:${S("s17.notThisTime")}")) tap("btn:${S("s17.notThisTime")}") // the copy, not the What goes up sheet
        waitFor("the label stays") { hasText("Check this translation.") }
        CaptureKit.save(rule, "check-translation/S18-copy-es")
        tap("chip:lang:fr")
        waitFor("the French line") { hasText("Vérifiez cette traduction.") }
        assertTrue(hasText("Check this translation."))
    }
}
