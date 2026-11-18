package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Chunk
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.preview.Decision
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
import kotlin.test.assertNull

/**
 * Spec 6c step 4, as web (web/tests/unit/read-rest.test.ts): in small shape a chunk is one sentence or two (joined
 * 280 or less), at most 12 chunks are read in one go, and if more remain S6 offers "Read the rest" for the next 12.
 * Boundary (T-03): 25 one word sentences give 13 chunks.
 */
class ReadRestTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val note = List(25) { "Hem." }.joinToString(" ")

    private fun world(): DebugWorld {
        val w = DebugWorld(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            device = FakeDeviceControl(status = DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true, online = true),
            answers = listOf(FakeAnswer(Features.READ, text = """{"lines":[]}""")),
        )
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        runBlocking { w.core.start(); w.core.gate.refresh() }
        w.core.startShop("cm", "USD")
        return w
    }

    private fun calls(w: DebugWorld) = synchronized(w.engine) { w.engine.calls.count { it.spec.feature == Features.READ } }

    private suspend fun done(w: DebugWorld, id: String, n: Int) =
        withTimeout(10_000) { while (calls(w) < n || w.core.reads.value[id]?.running != false) delay(20) }

    private fun ticket(w: DebugWorld) = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!

    @Test fun twentyFiveSentencesAreThirteenChunks() {
        assertEquals(13, Chunk.smallChunks(note).size)
    }

    @Test fun aReadStopsAfterTwelveChunksAndReadTheRestReadsTheThirteenth() = runBlocking {
        val w = world()
        val id = ticket(w)
        val f = w.core.readNote(id, note)!!
        done(w, id, 12)
        delay(200)
        assertEquals(12, calls(w), "12 chunks in one go")
        assertEquals(12, w.core.restOf(f.id))
        w.core.readRest(id, f.id)
        done(w, id, 13)
        delay(200)
        assertEquals(13, calls(w))
        assertNull(w.core.restOf(f.id))
    }

    @Test fun aShortNoteOffersNoRest() = runBlocking {
        val w = world()
        val id = ticket(w)
        val f = w.core.readNote(id, "Take in waist 2 cm. Shorten left leg 3 cm.")!!
        done(w, id, 1)
        delay(200)
        assertEquals(1, calls(w), "two short sentences are one chunk")
        assertNull(w.core.restOf(f.id))
    }
}
