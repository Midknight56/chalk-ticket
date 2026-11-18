package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals

/** The Privacy row on More opens the hosted policy page (web /privacy, built from PRIVACY.md), as on web. */
@RunWith(RobolectricTestRunner::class)
class PrivacyRowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun thePrivacyRowOpensTheHostedPolicyPage() {
        val opened = mutableListOf<String>()
        val world = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        rule.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } }) {
                ChalkApp(world.core, Route.More)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("row:${S("more.privacy")}", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("https://chalk-ticket-mk.web.app/privacy"), opened)
    }

    @Test fun thePolicyThePageIsBuiltFromListsEveryEvent() {
        val policy = File(TestShared.dir.parentFile, "PRIVACY.md").readText(Charsets.UTF_8)
        val events = Json.parseToJsonElement(File(TestShared.dir, "rules/events.json").readText(Charsets.UTF_8)).jsonObject.keys
            .filter { !it.startsWith("$") && !it.startsWith("_") }
        assertEquals(emptyList(), events.filter { !policy.contains("`$it`") })
    }
}
