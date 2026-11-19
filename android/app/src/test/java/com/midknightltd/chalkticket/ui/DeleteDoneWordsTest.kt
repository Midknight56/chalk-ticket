package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.data.clearDevice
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C 4232 (C11): when "Delete my data" has finished every step, the app says "Your shop data was deleted. A minimal
 * deletion marker prevents old devices from restoring it." on S1, and never claims exported copies were erased. The
 * words go once the tour is done.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteDoneWordsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun shown(s: String) = rule.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun afterAFinishedDeleteS1SaysTheShopDataWasDeleted() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also { Seed.shop(it.core) }
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        rule.onNodeWithTag("row:${S("s15.delete")}").performScrollTo().performClick()
        rule.onNodeWithText(S("common.yes")).performClick()
        rule.onNodeWithTag("field:deleteText").performTextInput("DELETE")
        rule.onNodeWithTag("btn:${S("s15.delete")}").performClick()
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("screen:S1").assertExists() }.isSuccess }
        assertTrue(shown(S("s15.deleted")), "the final words show on S1")
        assertEquals("Your shop data was deleted. A minimal deletion marker prevents old devices from restoring it.", S("s15.deleted"))
        assertTrue(!S("s15.deleted").contains("export", ignoreCase = true), "no claim about exported copies")

        // The tour ends: the words are gone, and a later start does not show them again.
        rule.onNodeWithText(S("common.skip")).performClick()
        rule.onNodeWithTag("btn:unit:cm").performClick()
        rule.onNodeWithText(S("s1.start")).performClick()
        rule.waitForIdle()
        assertTrue(w.core.env.prefs.getString("deleted.notice") == null, "the notice is cleared after the tour")
    }

    @Test fun clearingThisDeviceIsNotADeleteAndSaysNothingAboutAMarker() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        w.core.clearDevice()
        rule.setContent { ChalkApp(w.core) }
        rule.waitForIdle()
        assertTrue(!shown(S("s15.deleted")))
    }
}
