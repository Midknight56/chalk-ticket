package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.KitFailure
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec 5d (call C4): the repair prompt is the C1 prompt, a blank line, then repair.txt with {N} and {LIST} filled. */
class ReadRepairTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun theRepairTurnSendsTheReadPromptThenTheFailedQuotes() = runBlocking {
        val bad = Json.parseToJsonElement("""{"lines":[{"part":"sleeve","op":"shorten","side":"both","amount":3,"unit":"cm","basis":"unstated","quote":"Shorten both sleeves 3 cm"}]}""")
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(FakeAnswer(Features.READ, obj = bad)))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        val id = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", false, null))!!
        w.core.readNote(id, "Shorten left leg 2 cm.")!!
        withTimeout(10_000) { while (w.core.reads.value[id]?.running != false || w.core.reads.value[id]?.of == 0) delay(20) }
        val calls = w.engine.calls.filter { it.spec.feature == Features.READ }
        assertEquals(2, calls.size, "one read, one repair")
        val repair = "1 of your lines failed a check. These quotes are not in the note:\n" +
            "- \"Shorten both sleeves 3 cm\"\n" +
            "Answer again with every line. Copy each quote letter for letter from the note. If the words are not in the note, leave that line out."
        assertEquals(calls[0].prompt + "\n\n" + repair, calls[1].prompt)
        // Only what the sheet showed (spec line 3439) plus the model's own quote goes up.
        val shown = com.midknightltd.chalkticket.logic.Shared.text("prompts/repair.txt").trimEnd()
        assertEquals(calls[0].prompt + "\n\n" + shown.replace("{N}", "1").replace("{LIST}", "- \"Shorten both sleeves 3 cm\""), calls[1].prompt)
    }

    /** Spec line 3439: the read's What goes up sheet shows the repair template; other features have none. */
    @Test fun onlyTheReadShowsTheRepairTemplate() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        // The slots show as plain words: the person never sees braces (the kit's unfilled slot check).
        val template = com.midknightltd.chalkticket.logic.Shared.text("prompts/repair.txt").trimEnd()
        val shown = w.core.repairShown(Features.READ)!!
        val S = com.midknightltd.chalkticket.ui.S
        assertEquals(template.replace("{N}", S("s17.repairCount")).replace("{LIST}", S("s17.repairList")), shown)
        assertFalse(shown.contains('{') || shown.contains('}'), shown)
        for (f in listOf(Features.SECOND, Features.PRICES, Features.COPY)) assertEquals(null, w.core.repairShown(f), f)
    }

    /** The answer Firebase AI throws when it stops generating; the kit reads the class name and the reason. */
    private class ResponseStoppedException(m: String) : RuntimeException(m)

    /** A thrown error as the router hands it on: classified by the kit (Failures.classify), then mapped by the app. */
    private fun failed(error: Throwable) =
        RunResult.Failed(com.midknightltd.hybridkit.core.Failures.classify(error), emptyList()).map { it } as Mapped.Failed

    /** Spec line 3815: a safety refusal or unsupported input opens manual work. It is not asked again or repaired. */
    @Test fun aRefusalIsNotAskedAgainButABrokenAnswerIs() {
        for (reason in listOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION", "LANGUAGE")) {
            val stop = failed(ResponseStoppedException("Content generation stopped. Reason: $reason"))
            assertEquals(FailureKind.GUARDRAIL, stop.kind, reason)
            assertFalse(stop.askAgain, reason)
        }
        val wrapped = failed(RuntimeException("wrapped", ResponseStoppedException("Content generation stopped. Reason: SAFETY")))
        assertEquals(FailureKind.GUARDRAIL, wrapped.kind, "found in the cause")
        val cut = failed(ResponseStoppedException("Content generation stopped. Reason: MAX_TOKENS"))
        assertEquals(FailureKind.BAD_OUTPUT, cut.kind, "a cut off answer is broken, not refused")
        assertTrue(cut.askAgain)
        for (m in listOf("the answer is not JSON", "the answer does not fit the type")) {
            val bad = RunResult.Failed(KitFailure(FailureKind.BAD_OUTPUT, m, null), emptyList()).map { it } as Mapped.Failed
            assertTrue(bad.askAgain, m)
        }
    }
}
