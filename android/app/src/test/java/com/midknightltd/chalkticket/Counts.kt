package com.midknightltd.chalkticket

import com.midknightltd.chalkticket.debug.DebugWorld
import kotlin.test.assertEquals

/**
 * A usage count check (spec 4h), waiting or already sent. Every events.json name needs at least one of these in a test
 * that drives the real act; EventsPathsTest reads the test files and fails on a name with none.
 */
fun assertCounted(w: DebugWorld, name: String, n: Int = 1) {
    val got = kotlinx.coroutines.runBlocking { w.core.usage.settled { (w.core.usage.pending()[name] ?: 0) + w.account.counts.values.sumOf { it[name] ?: 0 } } }
    assertEquals(n, got, "usage count $name")
}
