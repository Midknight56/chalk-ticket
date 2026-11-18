package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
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

    /** Spec line 4034: every screen has a local save failure state. A failed save is never silent. */
    @Test fun aFailedSaveSaysSoOnEveryScreenUntilASaveWorks() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
        assertFalse(has("save-failed"))
        w.store.onSave = { throw IllegalStateException("write failed") }
        assertNull(w.core.addByHand(id, "Shorten left leg 2 cm."))
        waitFor("the band") { has("save-failed") }
        assertTrue(rule.onAllNodesWithText(S("err.notSaved"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the words")
        w.store.onSave = null
        assertNotNull(w.core.addByHand(id, "Shorten left leg 2 cm."))
        waitFor("the band goes once a save works") { !has("save-failed") }
    }

    /** The customer editor keeps the typed words on screen when its save fails, so the tailor can try again. */
    @Test fun theCustomerEditorStaysOpenWhenItsSaveFails() {
        val w = world()
        Seed.shop(w.core)
        Seed.ticket(w.core, customer = "Dana Reyes")
        val cid = w.core.customers.value.customers.keys.single()
        rule.setContent { ChalkApp(w.core, Route.Customers) }
        rule.waitForIdle()
        tag("customer:$cid").performTouchInput { click(androidx.compose.ui.geometry.Offset(24f, 24f)) } // the top edge: the middle holds Remove
        waitFor("the editor") { has("editCustomer") }
        w.store.failWrites = true
        btn("common.save")
        rule.waitForIdle()
        assertTrue(has("editCustomer"), "the editor stays open")
        waitFor("the band") { has("save-failed") }
        w.store.failWrites = false
        btn("common.save")
        waitFor("the editor closes once saved") { !has("editCustomer") }
    }

    /** Spec 16.A15 "Service quota": "Account sync is busy. Work is saved on this device." The record keeps waiting. */
    @Test fun aBusyAccountSaysSoAndKeepsTheRecordWaiting() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true), signedIn = true,
        ).also { cur = it }
        w.account.quotaBusy = true // before the shop exists, so no background sync can send it first
        Seed.shop(w.core)
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        rule.waitForIdle()
        kotlinx.coroutines.runBlocking { w.core.syncNow() }
        assertTrue(w.core.syncBusy.value, "busy")
        assertTrue("shop" in w.core.workspace.value.unsynced, "the shop still waits on the device")
        waitFor("the band says busy") { has("sync-busy") && rule.onAllNodesWithText(S("err.serviceQuota"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText(S("s15.backup"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the export stays open")
        w.account.quotaBusy = false
        kotlinx.coroutines.runBlocking { w.core.syncNow() }
        assertFalse(w.core.syncBusy.value, "not busy once a write goes through")
        assertFalse("shop" in w.core.workspace.value.unsynced, "sent")
        waitFor("the band goes") { !has("sync-busy") }
    }
}
