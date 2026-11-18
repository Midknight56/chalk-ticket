package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp

/**
 * S15 Delete my data that stops part way: "Deletion is not finished" shows right under the Delete row (where the
 * owner is looking), with Try again, as web S15Settings does. Before, the words went to the top of the page, off
 * screen, so a failed delete looked like nothing happened.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteNoticeTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun aStoppedDeleteSaysSoUnderTheRowAndTryAgainFinishesIt() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also { Seed.shop(it.core) }
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        w.account.acceptWrites = false

        rule.onNodeWithTag("row:Delete my data").performScrollTo().performClick()
        rule.onNodeWithText("Yes").performClick()
        rule.onNodeWithTag("field:deleteText").performTextInput("DELETE")
        rule.onNodeWithTag("btn:Delete my data").performClick()
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("delete-not-done").assertExists() }.isSuccess }

        rule.onNodeWithTag("delete-not-done").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Deletion is not finished").assertIsDisplayed()
        // Right under the Delete row, not at the top of the page.
        val row = rule.onNodeWithTag("row:Delete my data").getBoundsInRoot()
        val band = rule.onNodeWithTag("delete-not-done").getBoundsInRoot()
        val gap = band.top - row.bottom
        assertTrue(gap >= 0.dp && gap <= 32.dp, "the notice is $gap below the Delete row")

        w.account.acceptWrites = true
        rule.onNodeWithTag("btn:Try again").performScrollTo().performClick()
        rule.waitUntil(10_000) { w.core.workspace.value.shop == null }
        assertNull(w.core.workspace.value.shop)
    }

    @Test fun theDeleteRowIsOffWhileADeleteRuns() {
        val src = java.io.File("src/main/java/com/midknightltd/chalkticket/ui/ScreensMore.kt").takeIf { it.exists() }
            ?: java.io.File("app/src/main/java/com/midknightltd/chalkticket/ui/ScreensMore.kt")
        val settings = src.readText().substringAfter("fun SettingsScreen(").substringBefore("\n@Composable")
        kotlin.test.assertTrue(Regex("""NavRow\(S\("s15.delete"\)[^\n]*deleteState != "working"""").containsMatchIn(settings), "the Delete row must be off while a delete runs")
    }
}
