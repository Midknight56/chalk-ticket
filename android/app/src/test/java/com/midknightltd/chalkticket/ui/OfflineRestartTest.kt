package com.midknightltd.chalkticket.ui

import android.app.Activity
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Acceptance row R-46 (spec C: "App restart with network off after full preparation. Fonts, rules, drawings, templates
 * and required ticket history available locally."). After a shop is set up and a ticket approved, the app starts again
 * with no network:
 * - every shared file the app reads at run time (rules, prompts, schemas, the ticket page, the fonts) opens from the
 *   app's own packed assets, not the network;
 * - the ticket page links nothing on the web (no web font, no remote picture), so it prints offline;
 * - the tickets, versions and fittings are all there, and the approved ticket's page fills;
 * - the garment drawings are code (ui/Garments.kt), so they need no file at all.
 */
@RunWith(RobolectricTestRunner::class)
class OfflineRestartTest {
    @Before fun setUp() = TestShared.install()

    /** The shared folder as the app packs it (app/build.gradle.kts syncShared leaves out only fixtures/ and logic/). */
    private fun packedFiles(): List<String> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "shared") }.first { File(it, "rules").isDirectory }
        return root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }
            .filter { !it.startsWith("fixtures/") && !it.startsWith("logic/") }.toList()
    }

    @Test fun afterARestartWithNoNetworkEverythingTheShopNeedsIsOnTheDevice() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val needed = packedFiles()
        for (dir in listOf("rules/", "prompts/", "schemas/", "ticket-template/", "fonts/"))
            assertTrue(needed.any { it.startsWith(dir) }, "the shared folder has $dir files")
        for (path in needed) {
            val bytes = runCatching { activity.assets.open("shared/$path").use { it.readBytes() } }.getOrNull()
            assertTrue(bytes != null && bytes.isNotEmpty(), "shared/$path is packed in the app")
        }
        for (font in listOf("ZillaSlab-SemiBold.ttf", "Inter-Regular.ttf", "Inter-SemiBold.ttf", "IBMPlexMono-Medium.ttf"))
            assertTrue("fonts/$font" in needed, "the app font $font is packed")

        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        Seed.shop(w.core)
        val (id, vid) = Seed.approved(w.core)
        val before = w.core.workspace.value

        // The network goes away and the app starts again over the same saved shop.
        w.signal.set(false)
        w.world.online = false
        val core = Core(w.env)
        val after = core.workspace.value
        assertEquals(before.tickets, after.tickets, "every ticket is there")
        assertEquals(before.versions, after.versions, "every version is there")
        assertEquals(before.fittings, after.fittings, "every fitting is there")
        val t = after.tickets.getValue(id)
        val v = after.versions.getValue(id).first { it.id == vid }
        val page = TicketPaper.html(core, t, v, includeName = false)
        assertTrue(t.number in page, "the ticket page fills with the ticket number")
        val template = com.midknightltd.chalkticket.logic.Shared.text("ticket-template/ticket.html")
        for (web in listOf("http://", "https://", "//fonts.", "@import"))
            assertFalse(web in template || web in page, "the ticket page links nothing on the web: $web")
    }
}
