package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Env
import com.midknightltd.chalkticket.data.FileStore
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals

/** Data safety: with saved work that cannot be read, the app shows only the load error, with nothing to tap. */
@RunWith(RobolectricTestRunner::class)
class LoadFailScreenTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun aDamagedFileShowsOnlyTheLoadError() {
        val dir = Files.createTempDirectory("chalk-load").toFile()
        File(dir, "local").mkdirs()
        File(dir, "local/workspace.json").writeText("{\"shop\": {\"unit\":")
        val e = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).env
        val core = Core(Env(
            store = FileStore(dir), account = e.account, engine = e.engine, deviceControl = e.deviceControl, prefs = e.prefs,
            signal = e.signal, configValue = e.configValue, refreshConfig = e.refreshConfig, ledgerStore = e.ledgerStore,
            jobStore = e.jobStore, clock = e.clock, deviceId = e.deviceId, scope = e.scope, today = e.today,
        ))
        rule.setContent { ChalkApp(core) }
        rule.onNodeWithTag("load-failed").assertIsDisplayed()
        rule.onNodeWithText(S("s2.error")).assertIsDisplayed() // spec S2 Error (line 137), with Try again
        assertEquals(0, rule.onAllNodesWithText(S("s1.start")).fetchSemanticsNodes().size, "no first run screen to start a new shop")
        assertEquals("{\"shop\": {\"unit\":", File(dir, "local/workspace.json").readText())
    }
}
