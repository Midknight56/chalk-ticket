package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.telemetry.TelemetryRefused
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Usage counts (spec 4h), as web: only the 48 names, whole counts, the month id only, nothing while sharing is off. */
class UsageTest {
    @Before fun setUp() = TestShared.install()

    private val src = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val callRx = Regex("""usage\.count\(([^)]*)\)""")
    private fun calls(): List<Pair<File, String>> = src.walkTopDown().filter { it.isFile && it.extension == "kt" }
        .flatMap { f -> callRx.findAll(f.readText()).map { f to it.groupValues[1].trim() } }.toList()

    @Test fun theTableHas48NamesAndTheSchemaAgrees() {
        assertEquals(48, Usage.NAMES.size)
        val schema = Shared.json("schemas/usage-counts.schema.json").getValue("properties").jsonObject.keys
        assertEquals(schema.sorted(), Usage.NAMES.sorted())
    }

    @Test fun everyNameCountedIsInTheTableAndEveryNameInTheTableIsCounted() {
        val named = calls().map { (f, arg) -> Regex("""^"([a-z0-9_]+)"$""").find(arg)?.groupValues?.get(1) ?: "NOT A NAME: $arg in ${f.name}" }
        assertEquals(emptyList(), named.filter { it !in Usage.NAMES })
        assertEquals(emptyList(), Usage.NAMES.filter { it !in named })
    }

    @Test fun aNameNotInTheTableIsRefused() {
        val u = Usage(enabled = { true }, strict = true)
        assertFailsWith<TelemetryRefused> { u.count("Avery Stone") }
        u.count("tour_start")
        assertEquals(mapOf("tour_start" to 1), u.pending())
    }

    @Test fun nothingIsCountedOrSentWhileSharingIsOff() = runBlocking {
        var on = false
        val u = Usage(enabled = { on }, strict = true)
        u.count("tour_start")
        assertEquals(emptyMap(), u.pending())
        on = true
        u.count("tour_start")
        on = false
        val sent = mutableListOf<Map<String, Int>>()
        u.flush { _, incs -> sent += incs; true }
        assertEquals(emptyList(), sent)
        assertEquals(emptyMap(), u.pending())
    }

    @Test fun aFlushSendsTheMonthOnlyCappedAt999AndKeepsCountsWhenTheWriteFails() = runBlocking {
        val u = Usage(enabled = { true }, strict = true, month = { "2026-11" })
        repeat(1200) { u.count("pin_shown") }
        assertEquals(999, u.pending()["pin_shown"])
        assertEquals(false, u.flush { _, _ -> false })
        assertEquals(999, u.pending()["pin_shown"])
        var month = ""
        val sent = mutableListOf<Map<String, Int>>()
        assertTrue(u.flush { m, incs -> month = m; sent += incs; true })
        assertEquals("2026-11", month)
        assertEquals(listOf(mapOf("pin_shown" to 999)), sent)
        assertEquals(emptyMap(), u.pending())
    }
}
