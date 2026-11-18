package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rules take shops/{uid}/usage/{month} only once shops/{uid} exists, and Firestore drops a refused write.
 * So counts made before the shop record is in the account (the tour's Skip, a refused cloud call) wait, and go up after it.
 */
class UsageAfterShopTest {
    @Before fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = true)

    @Test fun countsFromBeforeTheShopWaitForTheShopRecord() = runBlocking {
        val w = world()
        w.core.usage.count("cloud_429")
        w.core.syncNow()
        w.core.flushUsage(force = true)
        assertTrue(w.account.counts.isEmpty(), "usage went up before shops/{uid}: ${w.account.counts}")
        assertEquals(1, w.core.usage.pending()["cloud_429"])

        w.core.startShop("cm", "USD")
        w.core.syncNow()
        w.core.flushUsage(force = true)
        assertEquals(1, w.account.counts.values.sumOf { it["cloud_429"] ?: 0 })
        assertEquals(emptyMap(), w.core.usage.pending())
    }

    @Test fun countsWaitWhileTheShopRecordIsStillUnsent() = runBlocking {
        val w = world()
        w.account.acceptWrites = false
        w.core.startShop("cm", "USD")
        w.core.usage.count("cloud_429")
        w.core.syncNow()
        w.account.acceptWrites = true
        w.core.flushUsage(force = true)
        assertTrue(w.account.counts.isEmpty(), "usage went up while the shop record was unsent: ${w.account.counts}")
        w.core.syncNow()
        w.core.flushUsage(force = true)
        assertEquals(1, w.account.counts.values.sumOf { it["cloud_429"] ?: 0 })
    }
}
