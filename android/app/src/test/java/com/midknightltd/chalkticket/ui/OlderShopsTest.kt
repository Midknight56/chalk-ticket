package com.midknightltd.chalkticket.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.LinkView
import com.midknightltd.chalkticket.data.ShopTree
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Older shops (spec line 3497: "Open it" keeps the guest workspace on the device, unselected). 20 Nov: on his Pixel the
 * tickets were kept as a file that no screen could open. Now Settings lists each kept shop with its date and ticket
 * count, shows its tickets, and can put it back in use, keeping the shop in use first so nothing is lost either way.
 */
@RunWith(RobolectricTestRunner::class)
class OlderShopsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun labels(w: DebugWorld) = w.core.workspace.value.tickets.values.map { it.label }.sorted()

    private val ACCOUNT_SHOP = "01JZZZZZZZZZZZZZZZZZZZZZZZ"
    private var guestName = ""

    private fun afterOpenIt(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also {
            Seed.shop(it.core); Seed.ticket(it.core, "trousers", "Navy trousers"); Seed.ticket(it.core, "jacket", "Grey jacket")
        }
        val mine = w.core.workspace.value.tickets.values.first()
        guestName = w.core.workspace.value.shop!!.shopName
        val coat = mine.copy(id = mine.id.dropLast(1) + if (mine.id.endsWith("Z")) "Y" else "Z", number = "B001", label = "Blue coat")
        w.account.linkAnswer = LinkResult.InUse(com.google.firebase.auth.GoogleAuthProvider.getCredential("google-id-token", null))
        w.account.otherShop = ShopTree(w.core.workspace.value.shop!!.copy(shopId = ACCOUNT_SHOP, shopName = "Account shop"), listOf(coat), emptyMap(), emptyMap(), emptyList())
        rule.setContent {
            CompositionLocalProvider(LocalGoogleToken provides { _: Context -> "token-1" }) { ChalkApp(w.core, Route.Settings) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:link").performScrollTo().performClick()
        rule.waitUntil(5_000) { w.core.linkFlow.view.value is LinkView.InUse }
        rule.onNodeWithTag("btn:" + S("s21.openIt")).performScrollTo().performClick()
        rule.waitUntil(5_000) { w.core.linkFlow.view.value is LinkView.Done }
        rule.waitForIdle()
        assertEquals(listOf("Blue coat"), labels(w))
        return w
    }

    @Test fun openItKeepsThisDevicesTicketsInOlderShopsAndTheyCanBeUsedAgain() {
        val w = afterOpenIt()
        rule.onNodeWithText("Older shops").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("2 tickets", substring = true)).performScrollTo().performClick()
        rule.waitForIdle()
        // Read only first: its tickets show, nothing has changed yet.
        rule.onNodeWithText("Navy trousers", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Grey jacket", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(listOf("Blue coat"), labels(w))
        rule.onNodeWithText("The shop in use now is saved in Older shops first. Then this one opens, and its tickets go to the account you use now.").performScrollTo()
        rule.onNodeWithText("Use this shop here").performScrollTo().performClick()
        rule.waitUntil(5_000) { labels(w) == listOf("Grey jacket", "Navy trousers") }
        // The shop that was in use is kept first; the one put back is no longer listed.
        val kept = w.store.archives.filterKeys { it.startsWith("workspace-") }
        assertEquals(1, kept.size, "one kept shop: the one that was in use")
        assertTrue("Blue coat" in kept.values.single())
        // Its tickets go to the account in use.
        val navy = w.core.workspace.value.tickets.values.first { it.label == "Navy trousers" }
        assertTrue("ticket/${navy.id}" in w.core.workspace.value.unsynced || w.account.written.keys.any { it.endsWith("/tickets/${navy.id}") })
        // The account's shop keeps its id (the rules refuse a change); the kept shop's name comes back.
        assertEquals(ACCOUNT_SHOP, w.core.workspace.value.shop!!.shopId)
        assertEquals(guestName, w.core.workspace.value.shop!!.shopName)
    }

    /** The kept shop, read only, with its note and button, fits the smallest screen: 320 dp wide. */
    @Test fun aKeptShopFits320() {
        org.robolectric.RuntimeEnvironment.setQualifiers("w320dp-h640dp-xxhdpi")
        afterOpenIt()
        rule.onNodeWithText("Older shops").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("2 tickets", substring = true)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("s15.olderUse")).performScrollTo()
        CaptureKit.save(rule, "s15-older-shop-320")
        assertEquals(emptyList<String>(), CaptureKit.layoutProblems(rule, 320, rule.density.density), "the kept shop fits 320 dp")
    }

    @Test fun useAnExistingShopSaysWhereThisDevicesTicketsGo() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true).also { Seed.shop(it.core) }
        rule.setContent {
            CompositionLocalProvider(LocalGoogleToken provides { _: Context -> "token-1" }) { ChalkApp(w.core, Route.Settings) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("This device's tickets are saved in Older shops. Then that shop opens.").performScrollTo().assertIsDisplayed()
    }
}
