package com.midknightltd.chalkticket.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.midknightltd.hybridkit.base.LinkResult
import com.midknightltd.chalkticket.data.LinkView
import com.midknightltd.chalkticket.data.mergeBackup
import com.midknightltd.chalkticket.data.saveBackup
import com.midknightltd.chalkticket.data.setState
import com.midknightltd.chalkticket.data.clearDevice
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Shared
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

/** Spec C parity with web (CH-PARITY-2026-11-18.md, A2 to A6): each control the spec names, on Android too. */
@RunWith(RobolectricTestRunner::class)
class ParityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world(signedIn: Boolean = false) =
        DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = signedIn).also { Seed.shop(it.core) }

    /** A4. S16 lists every usage count of section 4h, all 48, as web does. */
    @Test fun aboutListsEveryUsageCount() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.About) }
        rule.waitForIdle()
        val events = Shared.json("rules/events.json").keys.filter { !it.startsWith("$") }
        assertEquals(48, events.size)
        val labels = events.map { S("s16.count.$it") }
        assertEquals(48, labels.toSet().size)
        val missing = labels.filter { rule.onAllNodesWithText(it).fetchSemanticsNodes().isEmpty() }
        assertEquals(emptyList(), missing)
        val raw = events.filter { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(emptyList(), raw)
    }

    /** A6. S17 read only form with nothing sent says so in its own words (web: s17.nothing). */
    @Test fun theSentPageWithNothingSentSaysNothingHasBeenSent() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Sent) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s17.nothing")).assertIsDisplayed()
    }

    /** A3. The cm / in choice has its label, as web's group label. */
    @Test fun settingsNamesTheUnitChoice() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s15.unit")).performScrollTo().assertIsDisplayed()
    }

    /** A3. A merge says what it did in counts (web S15: s15.backupCounts), and the newer ticket wins as on web. */
    @Test fun aMergeCountsAddedSameAndConflicting() {
        val w = world()
        val a = Seed.ticket(w.core)
        var text = ""
        assertTrue(w.core.saveBackup({ text = it }, false))
        val b = Seed.ticket(w.core, "jacket", "Grey jacket")
        w.core.clearDevice()
        Seed.shop(w.core)
        val c = w.core.mergeBackup(text)
        assertEquals(1, c?.added)
        assertEquals(0, c?.same)
        val again = w.core.mergeBackup(text)
        assertEquals(1, again?.same)
        assertTrue(w.core.workspace.value.tickets.containsKey(a))
        assertTrue(!w.core.workspace.value.tickets.containsKey(b))
        assertEquals(S("s15.backupCounts", "added" to 1, "same" to 0, "conflict" to 0, "invalid" to 0), c!!.words())
    }

    /** A2. S15 Account: "Use an existing shop" runs the Google step and opens that account's shop at once. */
    @Test fun useAnExistingShopGoesStraightToOpeningIt() {
        val w = world(signedIn = true)
        w.account.linkAnswer = LinkResult.InUse(com.google.firebase.auth.GoogleAuthProvider.getCredential("google-id-token", null))
        rule.setContent {
            CompositionLocalProvider(LocalGoogleToken provides { _: Context -> "token-1" }) { ChalkApp(w.core, Route.Settings) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:" + S("s15.useExisting")).performScrollTo().performClick()
        rule.waitUntil(5_000) { w.core.linkFlow.view.value.let { it !is LinkView.Busy && it !is LinkView.Idle } }
        rule.waitForIdle()
        // The fake account has no other shop to read, so opening it fails: the point is that it was tried,
        // with no "this account has a shop" question first.
        assertEquals(LinkView.OpenFailed, w.core.linkFlow.view.value)
        assertEquals(0, rule.onAllNodesWithText(S("s21.hasShop")).fetchSemanticsNodes().size)
    }

    /** A5. S2 on a phone: a long press on a ticket card offers Cancel ticket, which asks first. */
    @Test fun aLongPressOnATicketOffersCancelTicket() {
        val w = world()
        val id = Seed.ticket(w.core)
        val number = w.core.workspace.value.tickets.getValue(id).number
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        rule.waitForIdle()
        // Redesign of 24 Nov 2026: the header is taller, so the card is one scroll away.
        rule.onNodeWithTag("ticket:$number").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText(S("s2.cancelTicket")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("s4.cancelAsk", "number" to number)).assertIsDisplayed()
        rule.onNodeWithText(S("common.yes")).performClick()
        rule.waitForIdle()
        assertEquals("cancelled", w.core.workspace.value.tickets.getValue(id).state)
    }

    /** A5. Mark ready is offered for an in work ticket with a current version (section 16), and it moves it to ready. */
    @Test fun aLongPressOnATicketInWorkOffersMarkReady() {
        val w = world()
        val id = Seed.approved(w.core).first
        w.core.setState(id, "in_work")
        val number = w.core.workspace.value.tickets.getValue(id).number
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s2.filter.all")).performClick()
        // Redesign of 24 Nov 2026: the header is taller, so the card is one scroll away.
        rule.onNodeWithTag("ticket:$number").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText(S("s2.markReady")).performClick()
        rule.waitForIdle()
        assertEquals("ready", w.core.workspace.value.tickets.getValue(id).state)
    }

    /** Section 16: no current version, no "Mark ready" and no "Print"; "Cancel ticket" is still there. */
    @Test fun aTicketWithNoVersionOffersOnlyCancel() {
        val w = world()
        val id = Seed.ticket(w.core)
        w.core.setState(id, "in_work")
        val number = w.core.workspace.value.tickets.getValue(id).number
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s2.filter.all")).performClick()
        // Redesign of 24 Nov 2026: the header is taller, so the card is one scroll away.
        rule.onNodeWithTag("ticket:$number").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText(S("s2.markReady")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText(S("common.print")).fetchSemanticsNodes().size)
        rule.onNodeWithText(S("s2.cancelTicket")).assertIsDisplayed()
    }

    /** A1. S6 "Read again": runs the read again on the same note, as web's ai.startRead(id, fid). */
    @Test fun readAgainReadsTheSameNoteAgain() {
        val w = world()
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        val note = w.core.workspace.value.fittings.getValue(id).first { it.id == fid }.noteText
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
        val before = w.core.usage.pending()["note_read_start"] ?: 0
        rule.onNodeWithTag("btn:" + S("s6.readAgain")).performClick()
        rule.waitForIdle()
        assertEquals(before + 1, w.core.usage.pending()["note_read_start"])
        val all = w.core.workspace.value.fittings.getValue(id)
        assertEquals(listOf(fid), all.map { it.id })
        assertEquals(note, all.single().noteText)
    }

    /** S18: a shortened line turned up says so ("fixed.turn_up"), not that the cloth will be cut (web: copy.ts warning). */
    @Test fun theCustomerCopySaysTurnedUpForATurnedUpLine() {
        val w = world()
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true, customer = "Dana Reyes")
        Seed.readFitting(w.core, id, confirm = true)
        val cuts = w.core.sheetLines(id).filter { it.isShorten }.associate { it.key to "turn_up" }
        assertTrue(cuts.isNotEmpty())
        w.core.approve(id, w.core.newId(), cuts, emptyMap(), customerAgreed = true, secondReader = "off")!!
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText(S("fixed.cut")).fetchSemanticsNodes().size)
        assertEquals(cuts.size, rule.onAllNodesWithText(S("fixed.turn_up")).fetchSemanticsNodes().size)
    }
}
