package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C 5c "On a 429" (line 1396): one try on each model in model_step_down; when all answer 429 the read shows
 * "Waiting for the cloud", no line is made up, and a read_note job is saved so the note reads when the cloud is free.
 * A queued read that meets 429 again stays the same one job.
 */
class ReadQuotaTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun spentRead(): Pair<DebugWorld, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(FakeAnswer(Features.READ, error = "rate_limited", http = 429)))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        w.core.readNote(id, "Shorten left leg 2 cm.")!!
        withTimeout(10_000) { while (w.core.reads.value[id]?.running != false || w.core.reads.value[id]?.of == 0) delay(20) }
        return w to id
    }

    @Test fun allModelsSpentSavesAReadJobAndMakesUpNoLine() = runBlocking {
        val (w, id) = spentRead()
        assertEquals(3, w.engine.calls.map { it.spec.cloudModel }.distinct().size, "one try on each model")
        assertEquals(com.midknightltd.hybridkit.core.FailureKind.RATE_LIMITED, w.core.reads.value[id]?.lastFailure)
        val job = w.env.jobStore.all().single { it.kind == "read_note" }
        assertTrue(job.approved, "the Send on the sheet is its yes")
        assertTrue(w.core.workspace.value.fittingsOf(id).single().lines.isEmpty(), "no line is made up")
    }

    @Test fun aQueuedReadThatMeetsAnother429StaysOneJob() = runBlocking {
        val (w, _) = spentRead()
        val job = w.env.jobStore.all().single { it.kind == "read_note" }
        w.core.queue.runNow(job.id)
        w.core.onSignal()
        val jobs = w.env.jobStore.all().filter { it.kind == "read_note" }
        assertEquals(1, jobs.size)
        assertTrue(jobs.single().status == JobStatus.WAITING || jobs.single().status == JobStatus.WAITING_QUOTA, "${jobs.single().status}")
    }
}
