package com.midknightltd.chalkticket.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A test reads the fake account while the background sync still writes to it (AccountShopFlowTest line 100 threw
 * ConcurrentModificationException once). Every read is a copy taken under the fake's lock, so it never breaks.
 */
class FakeAccountReadsTest {
    @Test fun readingWhatWasWrittenWhileTheSyncWritesNeverBreaks() = runBlocking {
        val a = LocalOnlyAccount(acceptWrites = true)
        val writer = launch(Dispatchers.Default) {
            for (i in 0 until 20_000) { a.write("shops/u/tickets/t$i", JsonObject(emptyMap())); if (i % 3 == 0) a.delete("shops/u/tickets/t${i - 1}") }
        }
        var reads = 0
        while (writer.isActive) {
            a.written.keys.none { it.endsWith("/x") }
            a.log.count { it.op == "set" }
            a.listIds("shops/u/tickets")
            reads++
        }
        writer.join()
        assertEquals(20_000, a.log.count { it.op == "set" })
        println("reads during the writes: $reads")
    }
}
