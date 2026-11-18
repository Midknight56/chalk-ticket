package com.midknightltd.chalkticket

import com.midknightltd.chalkticket.data.Usage
import com.midknightltd.chalkticket.logic.TestShared
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Spec 4h: every usage count in events.json is checked on its own path by an assertCounted in some test. */
class EventsPathsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun everyEventNameHasAPathCheck() {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (!File(dir, "android/app/src/test/java").isDirectory) dir = dir.parentFile ?: error("no repo root")
        val src = File(dir, "android/app/src/test/java")
        val re = Regex("""assertCounted\([^,]+,\s*"(\w+)"""")
        val checked = src.walk().filter { it.isFile && it.name.endsWith(".kt") && it.name != "EventsPathsTest.kt" && it.name != "Counts.kt" }
            .flatMap { f -> re.findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(emptyList(), Usage.NAMES.filter { it !in checked }, "events.json names with no path check")
        assertEquals(emptyList(), checked.filter { it !in Usage.NAMES }, "checks for names not in events.json")
    }
}
