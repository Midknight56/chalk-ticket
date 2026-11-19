package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.core.FixedSignal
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
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Spec C 3747 and S14 jobs (4048), as web superseded-read.test.tsx: a read that waited for signal must not land on a
 * draft the tailor changed in the meantime. Edited or confirmed since it was queued: the job is SUPERSEDED, its lines
 * stay off the draft, an answer that came back waits for "Use new lines", and S14 lists the job on its own.
 */
class SupersededReadTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val note = "Take in waist 2 cm."
    private fun answer(delayMs: Long = 0) = FakeAnswer(
        Features.READ, delayMs = delayMs,
        text = """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unstated","quote":"Take in waist 2 cm"}]}""",
    )

    private class Rig(val w: DebugWorld, val id: String, val fid: String) {
        fun fitting() = w.core.workspace.value.fittings[id]!!.first { it.id == fid }
        suspend fun job() = w.env.jobStore.all().single { it.kind == "read_note" }
        fun byHand() {
            assertTrue(w.core.upsertLine(id, fid, Seed.line(w.core, note(), "Take in waist 2 cm", Part.waist, Op.take_in, Side.none, 2, LineOrigin.manual)))
        }
        private fun note() = fitting().noteText
        fun reads() = w.engine.calls.count { it.spec.feature == Features.READ }
    }

    /** No device model, no signal: the read is queued after one Send. */
    private suspend fun queued(a: FakeAnswer = answer()): Rig {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), FakeDeviceControl(DeviceStatus.UNAVAILABLE), answers = listOf(a))
        w.scope.launch { w.core.sheet.collect { r -> r?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        (w.signal as FixedSignal).set(false)
        val f = w.core.readNote(id, note)!!
        withTimeout(10_000) { while (w.env.jobStore.all().none { it.kind == "read_note" }) delay(20) }
        return Rig(w, id, f.id)
    }

    private suspend fun signalBack(r: Rig) {
        (r.w.signal as FixedSignal).set(true)
        r.w.core.onSignal()
    }

    @Test fun aLineByHandWhileTheReadWaitsReadsOnceAndKeepsTheAnswerApart() = runBlocking {
        val r = queued()
        r.byHand()
        signalBack(r)
        assertEquals(JobStatus.SUPERSEDED, r.job().status)
        assertEquals(1, r.reads(), "it read once")
        assertEquals(listOf(LineOrigin.manual), r.fitting().lines.map { it.origin }, "only the tailor's line on the draft")
        assertEquals(1, r.w.core.proposals.value[r.fid]?.lines?.size, "the answer waits for Use new lines")
    }

    @Test fun aDraftConfirmedWhileTheReadWaitsSupersedesIt() = runBlocking {
        val r = queued()
        r.byHand()
        r.fitting().review!!.clauses.filter { c -> r.fitting().lines.none { c.id in it.sourceClauseIds.orEmpty() } }.forEach { r.w.core.markRemark(r.id, r.fid, it.id) }
        assertTrue(r.w.core.confirmLines(r.id, r.fid), "confirmed")
        signalBack(r)
        assertEquals(JobStatus.SUPERSEDED, r.job().status)
        assertEquals(0, r.reads(), "nothing went up")
    }

    @Test fun aLineByHandWhileTheAnswerIsOnItsWayKeepsTheAnswerForUseNewLines() = runBlocking {
        val r = queued(answer(delayMs = 1_500))
        (r.w.signal as FixedSignal).set(true)
        val run = r.w.scope.launch { r.w.core.onSignal() }
        withTimeout(10_000) { while (r.reads() == 0) delay(10) }
        r.byHand()
        run.join()
        val job = r.job()
        assertEquals(JobStatus.SUPERSEDED, job.status)
        assertNotNull(job.result, "the answer is kept on the job")
        assertEquals(listOf(LineOrigin.manual), r.fitting().lines.map { it.origin }, "the answer did not land on the draft")
        assertEquals(1, r.w.core.proposals.value[r.fid]?.lines?.size, "the answer waits for Use new lines")
    }

    @Test fun noChangeWhileTheReadWaitsPutsTheLinesOnTheDraftAsBefore() = runBlocking {
        val r = queued()
        signalBack(r)
        assertEquals(listOf(LineOrigin.cloud), r.fitting().lines.map { it.origin })
        assertTrue(r.w.env.jobStore.all().none { it.status == JobStatus.SUPERSEDED }, "nothing superseded")
    }

    @Test fun aSavedJobKeepsItsSourceVersionAcrossARestart() = runBlocking {
        val file = File(Files.createTempDirectory("jobs").toFile(), "jobs.json")
        val a = FileJobStore(file)
        a.put(com.midknightltd.hybridkit.queue.CloudJob("j1", "read_note", JobStatus.WAITING, sourceVersion = "v1"))
        assertEquals("v1", FileJobStore(file).all().single().sourceVersion)
    }
}
