package com.midknightltd.chalkticket.data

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A queued cloud job sends only with the person's yes (kit 882ee5a). Spec C asks before every read, second reading and
 * price list (the sheet with alwaysAsk), so there is no standing yes: only a job made after Send runs. A yes taken back
 * after queueing (Keep on this device) stops it.
 */
class QueueNeedsYesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val prices = FakeAnswer(Features.PRICES, text = """{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"}]}""")

    private suspend fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(prices))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        return w
    }

    @Test fun aJobWithNoYesNeverSends() = runBlocking {
        val w = world()
        // A price list job with no Send behind it (left by an older build, or written by a bug).
        w.env.jobStore.put(CloudJob(id = w.core.newId(), kind = "price_list", payload = "Hem trousers \$15", createdAt = 1, updatedAt = 1))
        w.core.onSignal()
        assertNull(w.core.queuedPrices.value, "nothing came back")
        assertEquals(0, w.engine.calls.size, "no model call")
        val job = w.env.jobStore.all().single()
        assertEquals(JobStatus.WAITING to 0, job.status to job.tries, "the job waits untouched")
    }

    @Test fun aPriceListSentWithSendCarriesTheYesAndRuns() = runBlocking {
        val w = world()
        (w.signal as FixedSignal).set(false)
        assertIs<ImportResult.Queued>(w.core.importPrices("Hem trousers \$15"))
        assertTrue(w.env.jobStore.all().single().approved, "Send approves this job")
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        assertEquals(listOf("Hem trousers"), w.core.queuedPrices.value?.rows?.map { it.row.label })
    }

    @Test fun aYesTakenBackAfterQueueingStopsAPriceList() = runBlocking {
        val w = world()
        (w.signal as FixedSignal).set(false)
        assertIs<ImportResult.Queued>(w.core.importPrices("Hem trousers \$15"))
        w.core.updateShop { it.copy(deviceOnly = true) } // Keep on this device
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        assertNull(w.core.queuedPrices.value)
        assertEquals(0, w.engine.calls.size, "no model call")
    }

    @Test fun aYesTakenBackAfterQueueingStopsANoteRead() = runBlocking {
        val w = world()
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        (w.signal as FixedSignal).set(false)
        val f = w.core.readNote(id, "Shorten left leg 2 cm.")!!
        withTimeout(10_000) { while (w.env.jobStore.all().none { it.kind == "read_note" }) delay(20) }
        assertTrue(w.env.jobStore.all().single { it.kind == "read_note" }.approved, "Send approves the queued read")
        w.core.updateShop { it.copy(deviceOnly = true) }
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        delay(300)
        assertEquals(0, w.engine.calls.size, "no model call")
        assertTrue(w.core.workspace.value.fittingsOf(id).single { it.id == f.id }.lines.isEmpty())
    }

    @Test fun theYesSurvivesARestart() = runBlocking {
        val dir = Files.createTempDirectory("jobs").toFile()
        val file = File(dir, "local/jobs.json")
        FileJobStore(file).put(CloudJob(id = "01JD0000000000000000000000", kind = "price_list", payload = "x", createdAt = 1, updatedAt = 1, approved = true))
        assertTrue(FileJobStore(file).all().single().approved, "a new start still has the yes")
        file.delete(); File(dir, "local").delete(); dir.delete()
        Unit
    }
}
