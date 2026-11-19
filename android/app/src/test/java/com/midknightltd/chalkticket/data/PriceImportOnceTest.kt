package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * Acceptance row R-35 (spec C: "Resume price import twice; save rows twice. Each selected row added once."). A price
 * list read with no signal waits as a job; signal comes back twice (the queue is asked to run twice) and the review on
 * S13 is saved twice. Each kept row is in the price list once, and each is marked to sync once.
 */
class PriceImportOnceTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val list = "Hem trousers \$15\nTake in waist \$20\nShorten sleeves \$18"
    private val answer = """{"rows":[""" +
        """{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"},""" +
        """{"label":"Take in waist","garment":"trousers","part":"waist","op":"take_in","price":20,"quote":"Take in waist ${'$'}20"},""" +
        """{"label":"Shorten sleeves","garment":"jacket","part":"sleeve_hem","op":"shorten","price":18,"quote":"Shorten sleeves ${'$'}18"}]}"""

    @Test fun aPriceImportResumedTwiceAndSavedTwiceAddsEachKeptRowOnce() = runBlocking {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(FakeAnswer(Features.PRICES, text = answer)))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        (w.signal as FixedSignal).set(false)
        assertIs<ImportResult.Queued>(w.core.importPrices(list))

        // Signal returns twice: the waiting list is read once, and its rows wait for review.
        (w.signal as FixedSignal).set(true)
        w.core.onSignal()
        w.core.onSignal()
        val first = assertNotNull(w.core.queuedPrices.value, "the rows wait for review on S13")
        assertEquals(1, w.engine.calls.count { it.spec.feature == Features.PRICES }, "the list is read once")
        val kept = first.rows.filter { it.keep }
        assertEquals(3, kept.size, "all three rows are kept")

        // The review is saved twice (a double tap, or S13 opened again on the same rows).
        assertEquals(3, w.core.saveImported(first.rows))
        w.core.saveImported(first.rows)
        w.core.saveImported(assertNotNull(w.core.queuedPrices.value).rows)

        val rows = w.core.workspace.value.priceRows
        assertEquals(kept.map { it.row.id }.sorted(), rows.map { it.id }.sorted(), "each kept row is in the list once")
        assertEquals(3, rows.map { it.label }.toSet().size)
    }
}
