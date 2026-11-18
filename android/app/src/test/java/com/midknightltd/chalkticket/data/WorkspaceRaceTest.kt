package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A save on the screen and the background sync both write the workspace. The sync's last step must not put back an
 * older copy: a ticket saved while the sync is writing its result stays on the device and in the device file.
 */
class WorkspaceRaceTest {
    @Before fun setUp() = TestShared.install()

    @Test fun aTicketSavedWhileTheSyncWritesItsResultIsNotLost() = runBlocking {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = true)
        w.core.startShop("cm", "USD")
        w.core.syncNow()
        // Hold the sync's own write of its result (the only save made off this thread) for half a second.
        val me = Thread.currentThread()
        val held = CountDownLatch(1)
        var armed = true
        w.store.onSave = { if (armed && Thread.currentThread() !== me) { armed = false; held.countDown(); Thread.sleep(500) } }

        w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "First", "2026-11-20", false))!!
        assertTrue(held.await(5, TimeUnit.SECONDS), "the sync did not reach its write")
        w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "jacket", "Second", "2026-11-21", false))!!
        w.core.syncNow()

        assertEquals(listOf("First", "Second"), w.core.workspace.value.tickets.values.map { it.label }.sorted())
        assertEquals(listOf("First", "Second"), w.store.workspace.tickets.values.map { it.label }.sorted())
    }
}
