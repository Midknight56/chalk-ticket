package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Spec C R-15 (16.A11 step 6), kit 0f0a83a: the queue reads the app's cloud state at each run. With Device model only
 * on, a waiting job is not claimed, tried or failed when signal comes back; it waits untouched and runs once the
 * switch is off again.
 */
class QueueCloudOffTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val prices = FakeAnswer(Features.PRICES, text = """{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"}]}""")

    private suspend fun queuedPriceList(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(prices))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        (w.signal as FixedSignal).set(false)
        assertIs<ImportResult.Queued>(w.core.importPrices("Hem trousers \$15"))
        return w
    }

    @Test fun deviceModelOnlyLeavesAWaitingJobUntouchedWhenSignalReturns() = runBlocking {
        val w = queuedPriceList()
        val before = w.env.jobStore.all().single()
        w.core.updateShop { it.copy(deviceOnly = true) }
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        val job = w.env.jobStore.all().single()
        assertEquals(JobStatus.WAITING, job.status)
        assertEquals(before.tries, job.tries, "not tried")
        assertEquals(before.updatedAt, job.updatedAt, "not touched")
        assertEquals(0L, job.leaseUntil, "not claimed")
        assertNull(w.core.queuedPrices.value)
        assertEquals(0, w.engine.calls.size, "no model call")
    }

    @Test fun theJobRunsOnceDeviceModelOnlyIsOffAgain() = runBlocking {
        val w = queuedPriceList()
        w.core.updateShop { it.copy(deviceOnly = true) }
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        w.core.updateShop { it.copy(deviceOnly = false) }
        w.core.onSignal()
        assertEquals(listOf("Hem trousers"), w.core.queuedPrices.value?.rows?.map { it.row.label })
    }
}
