package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Acceptance row R-48 (spec C: "Expected fallback writes an error log. Test requires the expected source and recovery.
 * It does not fail solely for the known fallback log."). The app's error log is RunTrace (a debug build writes it to
 * logcat, tag ChalkRun). A broken model answer is a known fallback: Core's result mapping logs it ("bad_output ..."),
 * and the read asks once more (spec 5c). This test:
 * - names each known fallback log by its source and the recovery that must follow it ([KNOWN]);
 * - passes with that log present when the recovery happened (the second ask made the line);
 * - fails on any log line no known source explains, and on a known log with no recovery.
 */
class ExpectedFallbackLogTest {
    private class Known(val source: String, val pattern: Regex, val recovery: String)

    private val KNOWN = listOf(
        Known("Core RunResult.map: a broken model answer", Regex("""^bad_output http=\S+ tried=.*"""), "the read asks once more and keeps the second answer"),
    )

    private val log = mutableListOf<String>()

    @BeforeTest fun setUp() { TestShared.install(); RunTrace.sink = { synchronized(log) { log += it } } }
    @AfterTest fun tearDown() { RunTrace.sink = null }

    @Test fun aBrokenAnswerIsLoggedAsItsKnownSourceAndTheReadRecovers() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val note = "Take in waist 2 cm."
        val w = DebugWorld(scope, FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(
                FakeAnswer("read_note", match = "Take in waist", text = """{"lines":[{"part":"waist","op":"take_in""", times = 1),
                FakeAnswer("read_note", match = "Take in waist", obj = Json.parseToJsonElement(
                    """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unstated","quote":"Take in waist 2 cm"}]}""")),
            ),
            config = mutableMapOf("cloud_enabled" to "false"))
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.readNote(id, note)!!
        advanceUntilIdle()
        val read = core.workspace.value.fittings[id]!!.first { it.id == f.id }

        val lines = synchronized(log) { log.toList() }
        val unknown = lines.filter { l -> KNOWN.none { it.pattern.matches(l) } }
        assertEquals(emptyList(), unknown, "every error log line has a known source")
        val badOutput = KNOWN.single { it.source.startsWith("Core RunResult.map") }
        assertEquals(1, lines.count { badOutput.pattern.matches(it) }, "the broken answer is logged once, from ${badOutput.source}: $lines")
        // The recovery the known log promises: asked once more, and the second answer made the line.
        assertEquals(2, w.engine.calls.count { it.spec.feature == "read_note" }, "recovery: ${badOutput.recovery}")
        assertEquals(1, read.lines.size, "recovery: the line is made from the second answer")
        scope.cancel()
    }
}
