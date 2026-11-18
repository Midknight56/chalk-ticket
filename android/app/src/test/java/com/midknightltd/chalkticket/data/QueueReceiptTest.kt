package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import com.midknightltd.hybridkit.core.FixedSignal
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C 16.A7 (line 3441): the yes at Send is bound to the exact text shown. A saved job keeps that text's receipt;
 * when the job runs and its text is no longer the same (the garment changed, an earlier fitting changed), the sheet
 * shows again before anything goes up. Kit ac38d71: a queued note read refused by App Check twice ends BLOCKED.
 */
class QueueReceiptTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val sheets = AtomicInteger(0)

    private suspend fun world(answers: List<FakeAnswer>): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = answers)
        w.scope.launch { w.core.sheet.collect { r -> if (r != null) { sheets.incrementAndGet(); r.answer.complete(Decision.SEND) } } }
        w.core.start()
        w.core.startShop("cm", "USD")
        return w
    }

    /** A note read with no signal: the sheet shows once, Send queues the read. Returns the ticket id. */
    private suspend fun queuedRead(w: DebugWorld): String {
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        (w.signal as FixedSignal).set(false)
        w.core.readNote(id, "Shorten left leg 2 cm.")!!
        withTimeout(10_000) { while (w.env.jobStore.all().none { it.kind == "read_note" }) delay(20) }
        assertEquals(1, sheets.get(), "asked once at Send")
        return id
    }

    private val read = FakeAnswer(Features.READ, text = """{"lines":[]}""")

    @Test fun theSameTextRunsWithNoSecondSheet() = runBlocking {
        val w = world(listOf(read))
        queuedRead(w)
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        assertEquals(1, sheets.get(), "the text did not change: no new sheet")
        assertTrue(w.engine.calls.isNotEmpty(), "the read went up")
    }

    @Test fun aChangedTextShowsTheSheetAgainBeforeItGoesUp() = runBlocking {
        val w = world(listOf(read))
        val id = queuedRead(w)
        w.core.updateTicket(id) { it.copy(garment = "skirt") } // the prompt names the garment
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        assertEquals(2, sheets.get(), "the new text is shown before it goes up")
        assertTrue(w.engine.calls.isNotEmpty(), "Send on the new sheet sends it")
    }

    @Test fun theSheetShowsTheExactTextThatGoesUp() = runBlocking {
        // An earlier fitting with 6 lines: the small prompt lists 4 of them and the whole note prompt lists 12.
        val shown = mutableListOf<String>()
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(read))
        w.scope.launch { w.core.sheet.collect { r -> if (r != null) { if (r.payload.feature == Features.READ) shown += r.payload.text; r.answer.complete(Decision.SEND) } } }
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        val note = "Take in waist 1 cm. Let out seat 1 cm. Take in hip 1 cm. Take in thigh 1 cm. Take in knee 1 cm. Lower rise 1 cm."
        val f = w.core.newFitting(id, note, "manual")!!
        for ((q, part) in listOf("Take in waist 1 cm" to Part.waist, "Let out seat 1 cm" to Part.seat, "Take in hip 1 cm" to Part.hip,
            "Take in thigh 1 cm" to Part.thigh, "Take in knee 1 cm" to Part.knee, "Lower rise 1 cm" to Part.rise)) {
            w.core.upsertLine(id, f.id, Seed.line(w.core, f.noteText, q, part, Op.take_in, Side.none, 1, LineOrigin.manual))
        }
        w.core.workspace.value.fittings[id]!!.first { it.id == f.id }.review!!.clauses.forEach { w.core.markRemark(id, f.id, it.id) }
        w.core.confirmLines(id, f.id)
        w.core.readNote(id, "Shorten left leg 2 cm.")!!
        withTimeout(10_000) { while (w.engine.calls.none { it.spec.feature == Features.READ }) delay(20) }
        assertEquals(w.engine.calls.first { it.spec.feature == Features.READ }.prompt, shown.single())
        // Spec line 1315: one row per line as `part op side amount unit`, the unit written once.
        assertTrue(shown.single().lines().contains("waist take_in none 1 cm"), shown.single())
        assertTrue(!shown.single().contains("cm cm"), "the unit once")
    }

    @Test fun aQueuedReadRefusedTwiceByAppCheckEndsBlocked() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.READ, error = "app_check")))
        queuedRead(w)
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        val job = w.env.jobStore.all().single { it.kind == "read_note" }
        assertEquals(JobStatus.BLOCKED, job.status)
        assertEquals(1, w.authRefreshes)
    }
}
