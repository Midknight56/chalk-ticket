package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.onAllNodesWithText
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
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec 16.A15 "Storage quota": "This device cannot save more data. Export a backup or free space." The edit stays in
 * memory (a backup still holds it), every screen says so, and the band offers the backup.
 */
@RunWith(RobolectricTestRunner::class)
class StorageFullTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it }

    @Test fun aFullDeviceKeepsTheEditInMemoryAndOffersTheBackup() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
        assertFalse(has("storage-full"), "no band before")
        w.store.onSave = { throw IOException("write failed: ENOSPC (No space left on device)") }
        val f = w.core.addByHand(id, "Shorten left leg 2 cm.")
        assertNotNull(f, "the edit is kept")
        assertTrue(w.core.workspace.value.fittings[id].orEmpty().any { it.id == f.id }, "in memory")
        assertTrue(w.core.storageFull.value, "the store is full")
        waitFor("the band") { has("storage-full") }
        assertTrue(rule.onAllNodesWithText(S("err.storage"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the words")
        btn("s15.backup")
        waitFor("settings, where the backup is") { has("screen:S15") }
    }

    @Test fun anyOtherWriteErrorStillDropsTheEdit() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        w.store.onSave = { throw IllegalStateException("write failed") }
        assertNull(w.core.addByHand(id, "Shorten left leg 2 cm."))
        assertFalse(w.core.storageFull.value)
        assertEquals(0, w.core.workspace.value.fittings[id].orEmpty().size)
    }
}
