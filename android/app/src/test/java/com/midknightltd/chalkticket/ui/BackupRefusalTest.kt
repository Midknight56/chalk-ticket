package com.midknightltd.chalkticket.ui

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import com.midknightltd.chalkticket.data.backupJson
import com.midknightltd.chalkticket.data.previewBackup
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Rule
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** T-26 on S15: a file with app "other" says "This is not a Chalk Ticket backup." (spec 4g), not the mismatch report. */
@RunWith(RobolectricTestRunner::class)
class BackupRefusalTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun aFileWithAppOtherSaysItIsNotAChalkTicketBackup() {
        val w = DebugWorld(CoroutineScope(SupervisorJob())).also { Seed.shop(it.core); Seed.ticket(it.core) }
        val o = Json.parseToJsonElement(w.core.backupJson(false)).jsonObject
        val other = JsonObject(o + ("app" to JsonPrimitive("other"))).toString()
        assertEquals("This is not a Chalk Ticket backup.", backupRefusalKey(w.core.previewBackup(other))?.let { S(it) })
        assertEquals("This is not a Chalk Ticket backup.", backupRefusalKey(w.core.previewBackup("not json"))?.let { S(it) })
        assertNull(backupRefusalKey(w.core.previewBackup(w.core.backupJson(false))))
    }

    /** S15 with a file picker that hands back [text] as the picked file. */
    @Test fun s15SaysItIsNotAChalkTicketBackupForAFileOfAnotherApp() {
        val w = DebugWorld(CoroutineScope(SupervisorJob())).also { Seed.shop(it.core); Seed.ticket(it.core) }
        val o = Json.parseToJsonElement(w.core.backupJson(false)).jsonObject
        val file = File.createTempFile("other", ".json").apply { writeText(JsonObject(o + ("app" to JsonPrimitive("other"))).toString()); deleteOnExit() }
        val picker = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Uri.fromFile(file))
                }
            }
        }
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) { ChalkApp(w.core, Route.Settings) } }
        rule.waitForIdle()
        rule.onNodeWithText(S("s15.openBackup")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("This is not a Chalk Ticket backup.").assertExists()
    }
}
