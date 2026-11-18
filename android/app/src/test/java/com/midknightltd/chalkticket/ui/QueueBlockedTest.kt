package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.data.ImportResult
import com.midknightltd.chalkticket.data.importPrices
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Kit ac38d71 (spec B V48): an App Check or sign in failure refreshes both once (refreshAuth); a second one ends the
 * job as BLOCKED, with no try counted. S14 lists BLOCKED jobs with "Try now" and FAILED jobs with "Run now" (spec
 * line 1801), each with Remove.
 */
@RunWith(RobolectricTestRunner::class)
class QueueBlockedTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private val refused = FakeAnswer(Features.PRICES, error = "app_check", times = 2)
    private val prices = FakeAnswer(Features.PRICES, text = """{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"}]}""")

    private fun blockedPriceList(): DebugWorld = runBlocking {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(refused, prices))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        (w.signal as FixedSignal).set(false)
        assertIs<ImportResult.Queued>(w.core.importPrices("Hem trousers \$15"))
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        w
    }

    @Test fun aSecondAppCheckFailureAfterOneRefreshEndsBlocked() {
        val w = blockedPriceList()
        val job = runBlocking { w.env.jobStore.all() }.single()
        assertEquals(JobStatus.BLOCKED, job.status)
        assertEquals(0, job.tries, "no try counted")
        assertEquals(1, w.authRefreshes, "App Check and sign in refreshed once")
        assertEquals(1, w.core.queue.counts.value.blocked)
    }

    @Test fun s14ListsTheBlockedJobAndTryNowRunsIt() {
        val w = blockedPriceList()
        rule.setContent { ChalkApp(w.core, Route.Ledger) }
        rule.waitForIdle()
        val id = runBlocking { w.env.jobStore.all() }.single().id
        rule.onNodeWithTag("job:$id").performScrollTo()
        rule.onNodeWithText(S("s14.blocked")).assertExists()
        rule.onNodeWithTag("btn:s14:tryNow:$id").performScrollTo().performClick()
        rule.waitUntil(5_000) { w.core.queuedPrices.value != null }
        assertEquals(listOf("Hem trousers"), w.core.queuedPrices.value?.rows?.map { it.row.label })
    }

    @Test fun s14ListsAFailedJobWithRunNowAndRemove() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        runBlocking { w.env.jobStore.put(CloudJob(id = "01JD0000000000000000000001", kind = "price_list", payload = "x", status = JobStatus.FAILED, tries = 5, createdAt = 1, updatedAt = 1, approved = true)) }
        rule.setContent { ChalkApp(w.core, Route.Ledger) }
        rule.waitForIdle()
        rule.onNodeWithTag("job:01JD0000000000000000000001").performScrollTo()
        rule.onNodeWithText(S("s14.failed")).assertExists()
        rule.onNodeWithTag("btn:s14:runNow:01JD0000000000000000000001").assertExists()
        rule.onNodeWithTag("btn:s14:remove:01JD0000000000000000000001").performScrollTo().performClick()
        rule.waitUntil(5_000) { runBlocking { w.env.jobStore.all().isEmpty() } }
        assertEquals(0, rule.onAllNodesWithTag("job:01JD0000000000000000000001").fetchSemanticsNodes().size)
    }
}
