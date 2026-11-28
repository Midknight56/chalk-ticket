package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.data.secondReaderState
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Approve says what a waiting second reading waits for, and follows the signal: with signal it waits for the cloud (a
// busy model, a spent free limit), as the ticket says; only with none does it wait for signal.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class ApproveWaitingTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private val note = "take in the waist 2 cm"

    @Test fun approveSaysNotAskedAfterDecline() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            config = mutableMapOf("cloud_enabled" to "true", "model_second_reader" to "gemini-4-hydrogen"),
        )
        val core = w.core
        Seed.shop(core)
        runBlocking { core.start() }
        val id = Seed.ticket(core)
        var beforeDecision: String? = null
        core.whatGoesUp.presenter = PreviewPresenter {
            beforeDecision = core.secondReaderState(id).line
            Decision.NOT_NOW
        }
        val f = core.newFitting(id, note, "device")!!
        core.upsertLine(id, f.id, Seed.line(core, note, note, com.midknightltd.chalkticket.logic.Part.waist, com.midknightltd.chalkticket.logic.Op.take_in,
            com.midknightltd.chalkticket.logic.Side.none, 2, clauses = listOf(f.review!!.clauses.first().id)))
        core.confirmLines(id, f.id)
        rule.setContent { ChalkApp(core, Route.Approve(id)) }
        rule.waitUntil(5_000) { beforeDecision != null }
        org.junit.Assert.assertEquals("Second reader has not checked this version.", beforeDecision)

        val line = rule.onNodeWithTag("s9:sr")
        runCatching { line.performScrollTo() }
        line.assertTextEquals("Second reader: not asked")
    }

    @Test fun approveFollowsTheSignalForAWaitingReading() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            answers = listOf(FakeAnswer("second_read", error = "rate_limited")),
            config = mutableMapOf("cloud_enabled" to "true", "model_second_reader" to "gemini-4-hydrogen"),
        )
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        Seed.shop(core)
        runBlocking { core.start() }
        val id = Seed.ticket(core)
        val f = core.newFitting(id, note, "device")!!
        core.upsertLine(id, f.id, Seed.line(core, note, note, com.midknightltd.chalkticket.logic.Part.waist, com.midknightltd.chalkticket.logic.Op.take_in,
            com.midknightltd.chalkticket.logic.Side.none, 2, clauses = listOf(f.review!!.clauses.first().id)))
        core.confirmLines(id, f.id)
        rule.waitUntil(5_000) { runBlocking { w.env.jobStore.all().any { it.kind == Features.SECOND } } }

        rule.setContent { ChalkApp(core, Route.Approve(id)) }
        rule.waitForIdle()
        val line = rule.onNodeWithTag("s9:sr")
        runCatching { line.performScrollTo() }
        line.assertTextEquals(S("s10.sr", "state" to S("s6.waitingCloud")))
        w.signal.set(false)
        rule.waitForIdle()
        line.assertTextEquals(S("s9.sr.waiting"))
        w.signal.set(true)
        rule.waitForIdle()
        line.assertTextEquals(S("s10.sr", "state" to S("s6.waitingCloud")))
    }
}
