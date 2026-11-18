package com.midknightltd.chalkticket.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.PrefsKeyValueStore
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.ledger.FileLedgerStore
import com.midknightltd.hybridkit.preview.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Delete my data leaves nothing of the shop on the device: no saved work, no .damaged copy, no archive, no ledger,
 * no job queue, no payload log, no consent receipts, no install id, no drawn ticket PDFs. Built with the same file
 * stores and key-value file as MainActivity, on a real (Robolectric) app folder.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteWipesDeviceTest {
    @Before fun setUp() = TestShared.install()

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    /** Every file the app keeps, and every key in its key-value file. */
    private fun leftovers(): List<String> {
        val files = listOf(ctx.noBackupFilesDir, File(ctx.cacheDir, "tickets"))
            .flatMap { root -> root.walk().filter { it.isFile }.map { it.relativeTo(ctx.dataDir).path.replace('\\', '/') }.toList() }
        val keys = ctx.getSharedPreferences("hybrid_kit", Context.MODE_PRIVATE).all.keys.map { "prefs:$it" }
        return (files + keys).sorted()
    }

    @Test fun afterDeleteMyDataTheAppKeepsNothingOnTheDevice() = runBlocking {
        val dbg = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = true,
            answers = listOf(FakeAnswer(Features.READ, text = """{"lines":[]}""")),
        )
        val e = dbg.env
        val local = ctx.noBackupFilesDir
        val prefs = PrefsKeyValueStore(ctx)
        prefs.putString("device.id", "install-1")
        var cacheCleared = 0
        val core = Core(Env(
            store = FileStore(local), account = e.account, engine = e.engine, deviceControl = e.deviceControl, prefs = prefs,
            signal = e.signal, configValue = e.configValue, refreshConfig = e.refreshConfig,
            ledgerStore = FileLedgerStore(File(local, "local/ledger.json")), jobStore = FileJobStore(File(local, "local/jobs.json")),
            clock = e.clock, deviceId = "install-1", scope = e.scope, today = e.today,
            wipeDevice = { DeviceWipe.run(ctx) },
            localCache = com.midknightltd.hybridkit.core.LocalCache { cacheCleared++ },
        ))
        dbg.scope.launch { core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        core.start()

        // Plant one of everything the app can keep.
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        core.readNote(id, "Take in waist 2 cm.")
        withTimeout(10_000) { while (core.env.ledgerStore.all().isEmpty() || core.whatGoesUp.log.entries().isEmpty()) delay(20) }
        assertTrue(core.archiveWorkspace())
        File(local, "local/workspace.json.damaged").writeText("{\"half")
        File(ctx.cacheDir, "tickets").apply { mkdirs() }.resolve("T-1.pdf").writeText("%PDF")
        val before = leftovers()
        for (part in listOf("local/workspace.json", "local/ledger.json", "workspace.json.damaged", "archive/", "tickets/T-1.pdf", "prefs:device.id", "prefs:kit.payload_log"))
            assertTrue(before.any { part in it }, "planted $part: $before")

        assertTrue(core.deleteMyData())
        assertEquals(emptyList(), leftovers(), "what Delete my data left on the device")
        assertEquals(1, cacheCleared, "the Firestore offline cache is cleared")
    }
}
