package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * S14 jobs (spec C 4048) with C 3747, as web superseded-read.test.tsx: a superseded read is listed on its own, never
 * with "Run now"; "Review returned lines" opens the fitting's review when an answer came back; Remove takes it away.
 */
@RunWith(RobolectricTestRunner::class)
class SupersededLedgerTest : AndroidPathKit() {
    private val note = "Take in waist 2 cm."

    /** A queued read whose draft gets a line by hand while the answer is on its way. Returns the world and the fitting. */
    private fun superseded(): Pair<DebugWorld, Pair<String, String>> = runBlocking {
        val answer = FakeAnswer(Features.READ, delayMs = 1_000,
            text = """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unstated","quote":"Take in waist 2 cm"}]}""")
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), FakeDeviceControl(DeviceStatus.UNAVAILABLE), answers = listOf(answer))
        cur = w
        w.scope.launch { w.core.sheet.collect { r -> r?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        (w.signal as FixedSignal).set(false)
        val f = w.core.readNote(id, note)!!
        withTimeout(10_000) { while (w.env.jobStore.all().none { it.kind == "read_note" }) delay(20) }
        (w.signal as FixedSignal).set(true)
        val run = w.scope.launch { w.core.onSignal() }
        withTimeout(10_000) { while (w.engine.calls.none { it.spec.feature == Features.READ }) delay(10) }
        w.core.upsertLine(id, f.id, Seed.line(w.core, note, "Take in waist 2 cm", Part.waist, Op.take_in, Side.none, 2, LineOrigin.manual))
        run.join()
        assertEquals(JobStatus.SUPERSEDED, w.env.jobStore.all().single().status)
        w to (id to f.id)
    }

    @Test fun aSupersededReadIsListedOnItsOwnWithReviewAndRemove() {
        val (w, ids) = superseded()
        val job = runBlocking { w.env.jobStore.all().single() }
        rule.setContent { ChalkApp(w.core, Route.Ledger) }
        waitFor("the superseded card") { has("superseded:${job.id}") }
        assertTrue(hasText(S("s14.superseded")), "it says why")
        assertTrue(!has("btn:s14:runNow:${job.id}"), "a superseded read never runs again")
        tap("btn:s14:review:${job.id}")
        waitFor("Review returned lines opens the fitting's review") { has("screen:S6") }
        assertTrue(hasText(S("s6.useNew")), "the answer waits for Use new lines")
        assertEquals(ids.second, w.core.workspace.value.fittings[ids.first]!!.single().id)
    }

    @Test fun removeTakesASupersededReadAway() {
        val (w, _) = superseded()
        val job = runBlocking { w.env.jobStore.all().single() }
        rule.setContent { ChalkApp(w.core, Route.Ledger) }
        waitFor("the superseded card") { has("superseded:${job.id}") }
        tap("btn:s14:remove:${job.id}")
        waitFor("gone") { !has("superseded:${job.id}") }
        assertTrue(runBlocking { w.env.jobStore.all().isEmpty() })
    }
}
