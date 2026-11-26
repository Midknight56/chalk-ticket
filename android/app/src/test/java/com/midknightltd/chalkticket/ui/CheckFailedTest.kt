package com.midknightltd.chalkticket.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
class CheckFailedTest {
    @get:Rule val rule = createComposeRule()

    @Test fun failedCheckOffersRetryAndManualEntry() {
        TestShared.install()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val device = FakeDeviceControl().apply { failStatusCheck = true }
        val world = DebugWorld(scope, device)
        val nav = Nav(Route.Queue).apply { go(Route.Gate) }
        try {
            runBlocking { world.core.gate.refresh() }
            rule.setContent { GateScreen(world.core, nav) }
            rule.onNodeWithText("Could not check the model. Try again.").assertExists()
            val checks = device.statusChecks
            rule.onNodeWithText("Try again").performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            assertTrue(device.statusChecks > checks)
            rule.onNodeWithText("Could not check the model. Try again.").assertExists()
            rule.onNodeWithText("Type it in").performSemanticsAction(SemanticsActions.OnClick)
            rule.runOnIdle { assertEquals(Route.Queue, nav.top) }
        } finally {
            scope.cancel()
        }
    }
}
