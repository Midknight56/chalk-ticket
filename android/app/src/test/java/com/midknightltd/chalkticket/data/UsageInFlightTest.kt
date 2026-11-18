package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A count on its way to the account is still a count: while the write runs, pending() shows it. Without this a test
 * (or a screen) that reads counts during a background sync sees the count nowhere (AccountShopFlowTest's link_fail).
 */
class UsageInFlightTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aCountBeingSentIsStillSeen() = runBlocking {
        val usage = Usage(enabled = { true }, strict = true)
        usage.count("link_fail")
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val flush = async(Dispatchers.Default) { usage.flush { _, _ -> writing.complete(Unit); release.await(); true } }
        writing.await()
        assertEquals(1, usage.pending()["link_fail"], "seen while the write runs")
        release.complete(Unit)
        flush.await()
        assertEquals(null, usage.pending()["link_fail"], "gone once the account has it")
    }

    @Test fun aFailedSendKeepsTheCountOnce() = runBlocking {
        val usage = Usage(enabled = { true }, strict = true)
        usage.count("link_fail")
        usage.flush { _, _ -> false }
        assertEquals(1, usage.pending()["link_fail"])
    }
}
