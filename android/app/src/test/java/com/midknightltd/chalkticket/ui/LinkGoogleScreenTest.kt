package com.midknightltd.chalkticket.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.assertCounted
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.base.LinkResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** S15 Link Google: in every build (the release key's sign in client is registered), with the Activity for the picker. */
@RunWith(RobolectricTestRunner::class)
class LinkGoogleScreenTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun linkGoogleIsNotADebugOnlyButton() {
        val src = File("src/main/java/com/midknightltd/chalkticket/ui/ScreensMore.kt").takeIf { it.exists() }
            ?: File("app/src/main/java/com/midknightltd/chalkticket/ui/ScreensMore.kt")
        val settings = src.readText().substringAfter("fun SettingsScreen(").substringBefore("\n@Composable")
        assertFalse("BuildConfig.DEBUG" in settings, "Link Google must show in release builds too")
    }

    @Test fun activityOfUnwrapsContextWrappers() {
        val activity = org.robolectric.Robolectric.buildActivity(Activity::class.java).get()
        assertEquals(activity, activityOf(ContextWrapper(ContextWrapper(activity))))
    }

    @Test fun theLinkButtonGivesThePickerTheActivityEvenUnderAWrappedContext() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also { Seed.shop(it.core) }
        w.account.linkAnswer = LinkResult.Linked("avery@example.com")
        var gotActivity: Boolean? = null
        rule.setContent {
            val ctx = LocalContext.current
            CompositionLocalProvider(
                LocalContext provides ContextWrapper(ctx),
                LocalGoogleToken provides { c: Context -> gotActivity = c is Activity; "token-1" },
            ) { ChalkApp(w.core, Route.Settings) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:link").performScrollTo().performClick()
        rule.waitUntil(5_000) { w.account.linkedWith != null }
        assertEquals(true, gotActivity)
        assertEquals("token-1", w.account.linkedWith)
        assertCounted(w, "link_start")
        assertCounted(w, "link_end")
    }

    private fun settingsAfterLink(answer: LinkResult): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also { Seed.shop(it.core); Seed.ticket(it.core); Seed.ticket(it.core, "jacket", "Grey jacket") }
        w.account.linkAnswer = answer
        rule.setContent {
            CompositionLocalProvider(LocalGoogleToken provides { _: Context -> "token-1" }) { ChalkApp(w.core, Route.Settings) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:link").performScrollTo().performClick()
        rule.waitUntil(5_000) { w.core.linkFlow.view.value !is com.midknightltd.chalkticket.data.LinkView.Busy }
        rule.waitForIdle()
        return w
    }

    /** The question with its two notes fits the smallest screen, 320 dp wide (20 Nov). */
    @Test fun theShopQuestionWithItsNotesFits320() {
        org.robolectric.RuntimeEnvironment.setQualifiers("w320dp-h640dp-xxhdpi")
        settingsAfterLink(LinkResult.InUse(com.google.firebase.auth.GoogleAuthProvider.getCredential("google-id-token", null)))
        rule.onNodeWithText(S("s21.moveNote")).performScrollTo().assertIsDisplayed()
        CaptureKit.save(rule, "s21-in-use-320")
        assertEquals(emptyList<String>(), CaptureKit.layoutProblems(rule, 320, rule.density.density), "the question fits 320 dp")
    }

    @Test fun anAccountThatHasAShopShowsTheQuestionWithOpenItAndMoveTicketsAndMoveShowsTheCount() {
        settingsAfterLink(LinkResult.InUse(com.google.firebase.auth.GoogleAuthProvider.getCredential("google-id-token", null)))
        rule.onNodeWithText(S("s21.hasShop")).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("btn:" + S("s21.openIt")).performScrollTo().assertIsDisplayed()
        // 20 Nov: each choice says what it does to this device's tickets.
        rule.onNodeWithText("This device's tickets stay on this device, not deleted. Then that shop opens.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("This device's tickets go into that shop. You see the count first.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("btn:" + S("s21.move")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("s21.movePreview", "n" to 2)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("btn:" + S("common.cancel")).performScrollTo().assertIsDisplayed()
    }

    @Test fun aFailedLinkShowsItsLineAndACancelledPickerShowsNothing() {
        val w = settingsAfterLink(LinkResult.Failed("FirebaseAuthException"))
        rule.onNodeWithText(S("s15.linkFailed")).performScrollTo().assertIsDisplayed()
        assertCounted(w, "link_fail")
    }

    @Test fun aCancelledPickerSaysTheSignInDidNotFinish() {
        settingsAfterLink(LinkResult.Cancelled)
        rule.onNodeWithTag("link:cancelled").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(S("s15.linkCancelled")).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText(S("s15.linkFailed")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText(S("s21.hasShop")).fetchSemanticsNodes().size)
    }
}
