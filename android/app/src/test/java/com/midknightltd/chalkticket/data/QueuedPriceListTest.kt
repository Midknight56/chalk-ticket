package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.assertCounted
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

/** A price list read with no signal waits as a job, and when signal returns it runs and its rows wait for review (S13), as web. */
class QueuedPriceListTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aPriceListThatWaitedForSignalRunsAndItsRowsWaitForReview() = runBlocking {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
            answers = listOf(FakeAnswer(Features.PRICES, text = """{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"}]}""")),
        )
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        w.core.start()
        w.core.startShop("cm", "USD")
        (w.signal as FixedSignal).set(false) // the shop opened with signal, then lost it
        assertIs<ImportResult.Queued>(w.core.importPrices("Hem trousers \$15"))
        assertEquals(1, w.env.jobStore.all().count { it.kind == "price_list" })

        (w.signal as FixedSignal).set(true)
        w.core.onSignal()

        val waiting = assertNotNull(w.core.queuedPrices.value, "the rows wait for review on S13")
        assertEquals(listOf("Hem trousers"), waiting.rows.map { it.row.label })
        assertEquals(listOf(com.midknightltd.hybridkit.queue.JobStatus.DONE), w.env.jobStore.all().filter { it.kind == "price_list" }.map { it.status }, "the job is done, not waiting forever")
        assertCounted(w, "prices_import_start")
        assertCounted(w, "prices_import_end")
    }
}
