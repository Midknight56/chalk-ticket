package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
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
    }
}
