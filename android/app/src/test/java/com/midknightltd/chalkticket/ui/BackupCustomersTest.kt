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
 * Spec 16.A7 (line 3441): "Include customers from this device" is off by default. When it is on, S15 shows "This file
 * contains names and contact details. Anyone with the file can read them." and the file is saved only after a yes.
 */
@RunWith(RobolectricTestRunner::class)
class BackupCustomersTest : AndroidPathKit() {
    private val warn = "This file contains names and contact details. Anyone with the file can read them."

    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    @Test fun offByDefaultNoWarningAndNoQuestion() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        waitFor("settings") { has("switch:${S("s15.backupCustomers")}") }
        assertFalse(hasText(warn))
        tap("row:${S("s15.backup")}")
        rule.waitForIdle()
        assertFalse(has("btn:dialog:yes"), "no question when customers are not in the file")
    }

    @Test fun onTheWarningShowsAndSaveAsksFirst() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        waitFor("settings") { has("switch:${S("s15.backupCustomers")}") }
        tap("switch:${S("s15.backupCustomers")}")
        waitFor("the warning") { hasText(warn) }
        tap("row:${S("s15.backup")}")
        waitFor("the question") { has("btn:dialog:yes") }
        tap("btn:dialog:no")
        waitFor("the question closes") { !has("btn:dialog:yes") }
        assertTrue(hasText(warn), "the warning stays while the switch is on")
    }
}
