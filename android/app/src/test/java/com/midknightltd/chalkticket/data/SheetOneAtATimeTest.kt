package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The What goes up sheet shows one request at a time. The second reader starts by itself after Confirm, so it can ask
 * while the person asks for a customer copy: the second ask waits its turn and is never dropped.
 */
class SheetOneAtATimeTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun twoAsksAtOnceBothGetAnAnswer() = runBlocking {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val seen = java.util.Collections.synchronizedList(mutableListOf<String>())
        // The person answers whatever the screen shows, a moment after it shows.
        w.scope.launch {
            w.core.sheet.collect { req -> if (req != null) { delay(50); seen += req.payload.feature; req.answer.complete(Decision.SEND) } }
        }
        val presenter = w.core.whatGoesUp.presenter!!
        val answers = withTimeout(5_000) {
            listOf(Features.SECOND, Features.COPY).map { f -> async(Dispatchers.Default) { presenter.present(Payload(f, "text for $f")) } }.awaitAll()
        }
        assertEquals(listOf(Decision.SEND, Decision.SEND), answers)
        assertEquals(setOf(Features.SECOND, Features.COPY), seen.toSet(), "each ask was shown")
    }
}
