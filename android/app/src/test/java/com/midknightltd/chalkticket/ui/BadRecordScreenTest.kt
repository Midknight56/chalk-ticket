package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.BadRecord
import com.midknightltd.chalkticket.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Spec C 3655: S2 shows "Cannot open this record" when an account record failed its schema; its view exports the JSON. */
@RunWith(RobolectricTestRunner::class)
class BadRecordScreenTest : AndroidPathKit() {
    @Test fun theQueueOpensTheBadRecordViewAndExportSendsItsJson() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }
        val sent = mutableListOf<String>()
        val old = exportRecord
        exportRecord = { _, json -> sent += json }
        try {
            rule.setContent { ChalkApp(w.core, Route.Queue) }
            waitFor("S2") { has("screen:S2") }
            assertTrue(!has("btn:bad-records"), "nothing to show yet")
            val path = "shops/u/tickets/remote-bad"
            w.core.noteBadRecords(listOf(BadRecord(path, "ticket", "{\"id\":\"remote-bad\"}", listOf("state"))))
            waitFor("the band") { has("btn:bad-records") }
            assertTrue(hasText(S("err.cannotOpen")))
            tap("btn:bad-records")
            waitFor("the view") { has("screen:BadRecords") }
            assertTrue(has("bad:$path"))
            tap("btn:export:$path")
            assertEquals(listOf("{\"id\":\"remote-bad\"}"), sent, "Export sends the record's JSON")
        } finally {
            exportRecord = old
        }
    }
}
