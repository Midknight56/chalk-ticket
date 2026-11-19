package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec 16.A6 (line 3418): the fixed translated instructions stay visible at full size; only the optional explanation can
 * fail, and then S18 shows "The explanation is not ready. The instructions are ready."
 */
@RunWith(RobolectricTestRunner::class)
class ExplainNotReadyTest : AndroidPathKit() {
    /** The cloud answers the copy with changed numbers, so the number check fails it and no copy is made. */
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
        config = mutableMapOf("cloud_enabled" to "true"),
        answers = listOf(FakeAnswer(feature = Features.COPY, text = """{"sentences":["Acortar 99 cm.","Tomar 99 cm."]}""", times = 0)),
    ).also { cur = it; it.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }; Seed.shop(it.core) }

    @Test fun aFailedExplanationKeepsTheTranslatedTableAndSaysTheSpecWords() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        waitFor("the copy") { has("copy") }
        tap("chip:lang:es")
        waitFor("the explanation is given up") { !has("s18:writing") && (hasText("Could not make") || hasText("The explanation is not ready")) }
        assertTrue(hasText("The explanation is not ready. The instructions are ready."), "the spec's words")
        assertFalse(hasText("Could not make"), "not the old words")
        assertTrue(has("copy:row:0"), "the fixed translated instructions stay")
    }
}
