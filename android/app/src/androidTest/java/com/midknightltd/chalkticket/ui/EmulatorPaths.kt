package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.chalkticket.data.FileStore
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shared folder on a phone: the app's own assets (shared/...), and the fixtures in the test APK's assets. */
private object DeviceShared {
    fun install() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.assets
        Shared.reader = { path -> app.open("shared/$path").use { it.readBytes().toString(Charsets.UTF_8) } }
    }

    fun fixture(name: String): JsonObject {
        val test = InstrumentationRegistry.getInstrumentation().context.assets
        return Json.parseToJsonElement(test.open(name).use { it.readBytes().toString(Charsets.UTF_8) }).jsonObject
    }
}

/** Spec C 9e E-A1 on the emulator: the same happy journey as AndroidPathHappyTest, on a real Android system. */
@RunWith(AndroidJUnit4::class)
class EmulatorHappyTest : HappyJourney() {
    override fun installShared() = DeviceShared.install()
    override fun fixture(name: String): JsonObject = DeviceShared.fixture(name)
}

/** Spec C 9e E-A2 on the emulator: the same bad journey as AndroidPathBadTest, on a real Android system. */
@RunWith(AndroidJUnit4::class)
class EmulatorBadTest : BadJourney() {
    override fun installShared() = DeviceShared.install()
    override fun fixture(name: String): JsonObject = DeviceShared.fixture(name)
}

/**
 * Spec C 9e E-A2, last step, with a real process death: the app is killed in the middle of S5 and opened again, and the
 * note text is still there. Two runs of `am instrument`, with `am force-stop` between them, so the second run is a new
 * process (android/tools/process_death.sh runs all three). The shop is kept in a FileStore, as in the real app.
 */
@RunWith(AndroidJUnit4::class)
class EmulatorProcessDeathTest : PathKit() {
    override fun installShared() = DeviceShared.install()
    override fun fixture(name: String): JsonObject = DeviceShared.fixture(name)

    private val dir get() = File(InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir, "e-a2-process-death")
    private val text = "Take in waist 2 cm."

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), deviceStore = FileStore(dir)).also { cur = it }

    /** Run 1: a new shop and ticket on disk, the note typed on S5, then the run ends with the screen still open. */
    @Test fun step1TypeTheNote() {
        dir.deleteRecursively()
        dir.mkdirs()
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        tag("field:note").performTextInput(text)
        rule.mainClock.advanceTimeBy(1_000) // the draft saves 700 ms after the last key
        rule.waitForIdle()
        Thread.sleep(1_500) // let the file write finish before the process is killed
        assertTrue(hasText(text), "the note is typed")
    }

    /** Run 2, in a new process after `am force-stop`: the same store opens on S5 with the note text. */
    @Test fun step2TheNoteIsStillThere() {
        assertTrue(dir.exists(), "run 1 left its store at $dir")
        val w = world()
        val id = w.core.workspace.value.tickets.keys.single()
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        rule.waitForIdle()
        assertTrue(hasText(text), "the note text is back after the process died: ${state()}")
        assertEquals(1, w.core.workspace.value.tickets.size)
    }
}
