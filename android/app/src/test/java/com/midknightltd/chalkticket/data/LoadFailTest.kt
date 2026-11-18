package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Data safety: a saved file that exists but cannot be read (damaged, or a read error) must never be taken as an empty
 * shop and saved over. The core says the load failed and writes nothing until the file can be read.
 */
class LoadFailTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun coreOn(dir: File): Core {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val e = w.env
        return Core(Env(
            store = FileStore(dir), account = e.account, engine = e.engine, deviceControl = e.deviceControl, prefs = e.prefs,
            signal = e.signal, configValue = e.configValue, refreshConfig = e.refreshConfig, ledgerStore = e.ledgerStore,
            jobStore = e.jobStore, clock = e.clock, deviceId = e.deviceId, scope = e.scope, today = e.today,
        ))
    }

    private fun goodShop(dir: File): String {
        val c = coreOn(dir)
        assertTrue(c.startShop("cm", "USD"))
        assertTrue(c.createTicket(Core.TicketDraft(c.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false)) != null)
        return File(dir, "local/workspace.json").readText()
    }

    @Test fun aDamagedWorkspaceFileIsNotSavedOver() {
        val dir = Files.createTempDirectory("chalk-load").toFile()
        val good = goodShop(dir)
        val file = File(dir, "local/workspace.json")
        val damaged = good.take(good.length / 2) // cut off part way, as a power cut might leave it
        file.writeText(damaged)
        val c = coreOn(dir)
        assertTrue(c.loadFailed, "the load failure is known")
        assertFalse(c.startShop("cm", "USD"), "nothing is written while the file cannot be read")
        assertNull(c.createTicket(Core.TicketDraft(c.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false)))
        assertEquals(damaged, file.readText(), "the saved file is untouched")
        assertEquals(damaged, File(dir, "local/workspace.json.damaged").readText(), "a copy is kept beside it")
    }

    @Test fun aWorkspaceFileThatCannotBeReadIsNotSavedOver() {
        val dir = Files.createTempDirectory("chalk-load").toFile()
        goodShop(dir)
        val file = File(dir, "local/workspace.json")
        val kept = File(dir, "kept.json")
        assertTrue(file.renameTo(kept))
        assertTrue(file.mkdirs(), "a folder where the file should be: any read of it fails")
        val c = coreOn(dir)
        assertTrue(c.loadFailed, "the load failure is known")
        assertFalse(c.startShop("cm", "USD"))
        assertTrue(file.isDirectory, "nothing replaced it")
    }

    @Test fun aDamagedCustomerFileIsNotSavedOver() {
        val dir = Files.createTempDirectory("chalk-load").toFile()
        goodShop(dir)
        val book = File(dir, "local/customers.json")
        book.parentFile!!.mkdirs()
        book.writeText("{\"customers\": [")
        val c = coreOn(dir)
        assertTrue(c.loadFailed)
        assertEquals("{\"customers\": [", book.readText())
        assertEquals("{\"customers\": [", File(dir, "local/customers.json.damaged").readText(), "a copy is kept beside it")
    }

    @Test fun noFileYetIsANewShopNotAFailure() {
        val dir = Files.createTempDirectory("chalk-load").toFile()
        val c = coreOn(dir)
        assertFalse(c.loadFailed)
        assertTrue(c.startShop("cm", "USD"))
    }
}
