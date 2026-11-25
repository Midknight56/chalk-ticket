package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.fail

/** The narrow phone at a true 200% text size (every size doubles, as on Android 13 and older): checked for broken words. */
private val NARROW_TRUE_200 = Phone("narrow-320-true200", 320, 2400, 2f)

/** The short phone at a true 200% text size: every area that scrolls keeps at least a quarter of the screen's height. */
private val SHORT_TRUE_200 = Phone("short-320x568-true200", 320, 568, 2f)

/**
 * Every screen and state, on every phone size: a picture, and the layout rules measured on the live tree. On
 * [NARROW_TRUE_200] (a tall screen, so a whole page is drawn) the check is that no word breaks inside itself.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ScreensTest(private val phone: Phone) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        // Every screen in the dark set too: the same rules, the contrast one measured on the dark pixels.
        fun phones(): List<Array<Any>> = (PHONES + NARROW_TRUE_200 + SHORT_TRUE_200 + Phone("pixel4a-393x851-dark", 393, 851)).map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        Faces.load(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets) // measured with the fonts the phone shows
        val dark = phone.name.endsWith("-dark")
        RuntimeEnvironment.setQualifiers("w${phone.w}dp-h${phone.h}dp-${if (dark) "night" else "notnight"}-xxhdpi")
        // The app takes the phone's setting in MainActivity, which these screens do not start.
        Tokens.dark = dark
        RuntimeEnvironment.setFontScale(phone.fontScale)
        if (phone == NARROW_TRUE_200 || phone == SHORT_TRUE_200) LinearFont.on(phone.fontScale)
    }

    @org.junit.After fun tearDown() {
        LinearFont.off()
        Tokens.dark = false
    }

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun shoot(name: String, world: DebugWorld, start: Route, act: () -> Unit = {}) {
        var view: android.view.View? = null
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            ChalkApp(world.core, start)
        }
        rule.waitForIdle()
        // The short phone has the phone's own bars too: they take the same room from the page.
        if (phone == SHORT_TRUE_200) SystemBars.show(rule, view!!)
        act()
        rule.waitForIdle()
        CaptureKit.save(rule, "${phone.name}/$name")
        if (phone == SHORT_TRUE_200) {
            // A scroll area squeezed by the bars around it leaves its rows out of reach, though every button keeps its size.
            val areas = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
                .fetchSemanticsNodes().filter { !it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.EditableText) }
            val low = areas.map { it.boundsInRoot.height / rule.density.density }.filter { it < phone.h / 4f }
            if (low.isNotEmpty()) fail("$name at 320 x 568 dp, 200% text: scroll areas of $low dp, under a quarter of the screen (${areas.size} areas)")
            return
        }
        if (phone == NARROW_TRUE_200) {
            val broken = CaptureKit.brokenWords(rule)
            if (broken.isNotEmpty()) fail("$name at 320 dp, 200% text: words break inside themselves: ${broken.joinToString(", ")}")
            val hints = CaptureKit.cutHints(rule)
            if (hints.isNotEmpty()) fail("$name at 320 dp, 200% text: words in an input box are cut: ${hints.joinToString(", ")}")
            return
        }
        val problems = CaptureKit.layoutProblems(rule, phone.w, rule.density.density)
        if (problems.isNotEmpty()) fail("$name on ${phone.name}:\n" + problems.joinToString("\n"))
    }

    private fun shop(device: DeviceStatus = DeviceStatus.UNAVAILABLE, online: Boolean = true, cloud: Boolean = true) =
        DebugWorld(scope(), FakeDeviceControl(device), online = online, config = mutableMapOf("cloud_enabled" to "$cloud")).also { Seed.shop(it.core) }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
    }

    @Test fun s0GateNoModel() = shoot("S0-gate-nomodel", shop(), Route.Gate)
    @Test fun s0GateCanDownload() = shoot("S0-gate-candownload", shop(DeviceStatus.DOWNLOADABLE), Route.Gate)
    @Test fun s0GateReady() = shoot("S0-gate-ready", shop(DeviceStatus.AVAILABLE), Route.Gate)
    @Test fun s0GateNotOffered() = shoot("S0-gate-notoffered", shop(cloud = false), Route.Gate)
    @Test fun s0GateOffline() = shoot("S0-gate-offline", shop(online = false), Route.Gate)
    @Test fun s1Tour() = shoot("S1-tour", DebugWorld(scope()), Route.Tour)
    @Test fun s1TourLast() = shoot("S1-tour-last", DebugWorld(scope()), Route.Tour) { tap(S("common.next")); tap(S("common.next")) }
    @Test fun s2QueueEmpty() = shoot("S2-queue-empty", shop(), Route.Queue)
    @Test fun s2Queue() = shoot("S2-queue", shop().also { w ->
        Seed.ticket(w.core, rush = true, customer = "Dana Reyes")
        Seed.ticket(w.core, "jacket", "Grey tweed", due = "2026-11-12")
        Seed.ticket(w.core, "dress", "Green silk", due = "2026-11-30").also { Seed.readFitting(w.core, it, confirm = false) }
        Seed.approved(w.core) // design batch: an approved ticket shows its price top right
    }, Route.Queue)
    @Test fun s3NewTicket() = shoot("S3-new-ticket", shop(), Route.NewTicket())
    @Test fun s4TicketEmpty() = shop().let { w -> shoot("S4-ticket-empty", w, Route.Ticket(Seed.ticket(w.core))) }
    @Test fun s4TicketApproved() = shop().let { w -> shoot("S4-ticket-approved", w, Route.Ticket(Seed.approved(w.core).first)) }
    /** Design batch: an approved card, with its customer, its price top right and its status pill. */
    @Test fun s2QueuePriced() = shop().let { w ->
        val id = Seed.approved(w.core).first
        val number = w.core.workspace.value.tickets.getValue(id).number
        Seed.ticket(w.core, "jacket", "Grey tweed", due = "2026-11-12")
        shoot("S2-queue-priced", w, Route.Queue) { rule.onNodeWithTag("ticket:$number", useUnmergedTree = true).performScrollTo() }
    }
    /** Design batch: the price rows with the rule and the bold total. */
    @Test fun s4TicketPrice() = shop().let { w ->
        shoot("S4-ticket-price", w, Route.Ticket(Seed.approved(w.core).first)) { rule.onNodeWithTag("price", useUnmergedTree = true).performScrollTo() }
    }
    @Test fun s5NoteCloud() = shop().let { w -> shoot("S5-note-cloud", w, Route.Note(Seed.ticket(w.core))) }
    @Test fun s5NoteDevice() = shop(DeviceStatus.AVAILABLE).let { w -> shoot("S5-note-device", w, Route.Note(Seed.ticket(w.core))) }
    @Test fun s5NoteOffline() = shop(online = false).let { w -> shoot("S5-note-offline", w, Route.Note(Seed.ticket(w.core))) }
    @Test fun s6Review() = shop().let { w -> val id = Seed.ticket(w.core); shoot("S6-review", w, Route.Review(id, Seed.readFitting(w.core, id, false))) }
    @Test fun s6ReviewPins() = shop().let { w ->
        val id = Seed.ticket(w.core)
        val note = "Shorten left leg 2. Take in waist 3 cm."
        val f = w.core.newFitting(id, note, "device")!!
        val c = f.review!!.clauses
        val q = "Shorten left leg 2"
        w.core.upsertLine(id, f.id, Seed.line(w.core, note, q, com.midknightltd.chalkticket.logic.Part.leg_hem, com.midknightltd.chalkticket.logic.Op.shorten,
            com.midknightltd.chalkticket.logic.Side.left, 2, clauses = listOf(c.first().id)).copy(nm = null, unit = com.midknightltd.chalkticket.logic.LineUnit.none))
        w.core.upsertLine(id, f.id, Seed.line(w.core, note, "Take in waist 3 cm", com.midknightltd.chalkticket.logic.Part.waist, com.midknightltd.chalkticket.logic.Op.take_in,
            com.midknightltd.chalkticket.logic.Side.none, 3, clauses = listOf(c.last().id)))
        shoot("S6-review-pins", w, Route.Review(id, f.id))
    }
    @Test fun s6ChipNamesTheSourceOfThisRead() = shop().let { w ->
        val id = Seed.ticket(w.core)
        shoot("S6-review-source", w, Route.Review(id, Seed.readFitting(w.core, id, false)))
        rule.onNodeWithTag("chip:model").assertTextEquals(S("chip.source.device") + " + " + S("chip.source.cloud"))
        kotlin.test.assertTrue(rule.onAllNodesWithText(S("chip.model.cloudOnly")).fetchSemanticsNodes().isEmpty())
    }
    @Test fun s6ReviewConfirmed() = shop().let { w -> val id = Seed.ticket(w.core); shoot("S6-review-confirmed", w, Route.Review(id, Seed.readFitting(w.core, id, true))) }
    @Test fun s7LineEditor() = shop().let { w -> val id = Seed.ticket(w.core); shoot("S7-line-editor", w, Route.LineEdit(id, Seed.readFitting(w.core, id, false))) }
    @Test fun s8CompareEmpty() = shop().let { w -> shoot("S8-compare-empty", w, Route.Compare(Seed.ticket(w.core))) }
    @Test fun s9Approve() = shop().let { w ->
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true)
        Seed.readFitting(w.core, id, confirm = true)
        shoot("S9-approve", w, Route.Approve(id))
    }
    @Test fun s9ApproveSecondReaderDiffers() {
        val w = DebugWorld(scope(), answers = listOf(com.midknightltd.hybridkit.fake.FakeAnswer("second_read", obj = kotlinx.serialization.json.Json.parseToJsonElement("{\"lines\":[]}"))))
        Seed.shop(w.core)
        kotlinx.coroutines.runBlocking { w.core.start() }
        w.core.whatGoesUp.presenter = com.midknightltd.hybridkit.preview.PreviewPresenter { com.midknightltd.hybridkit.preview.Decision.SEND }
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true)
        Seed.readFitting(w.core, id, confirm = true)
        shoot("S9-approve-second-differs", w, Route.Approve(id))
    }
    @Test fun s10JobTicket() = shop().let { w -> val (id, v) = Seed.approved(w.core); shoot("S10-job-ticket", w, Route.JobTicket(id, v)) }
    @Test fun s11Pickup() = shop().let { w -> shoot("S11-pickup", w, Route.Pickup(Seed.approved(w.core).first)) }
    @Test fun s12HistoryEmpty() = shoot("S12-history-empty", shop(), Route.History)
    @Test fun s13PricesEmpty() = shoot("S13-prices-empty", shop(), Route.Prices)
    @Test fun s13Prices() = shoot("S13-prices", shop().also { Seed.prices(it.core) }, Route.Prices)
    @Test fun s13PricesNotOffered() = shoot("S13-prices-notoffered", shop(cloud = false), Route.Prices)
    @Test fun s14Ledger() = shoot("S14-ledger", shop(), Route.Ledger)
    @Test fun s15Settings() = shoot("S15-settings", shop(), Route.Settings)
    @Test fun s15SettingsNotOffered() = shoot("S15-settings-notoffered", shop(cloud = false), Route.Settings)
    @Test fun s16About() = shoot("S16-about", shop(), Route.About)
    @Test fun s17SentEmpty() = shoot("S17-sent-empty", shop(), Route.Sent)
    @Test fun s18Copy() = shop().let { w -> shoot("S18-copy", w, Route.Copy(Seed.approved(w.core).first)) }
    @Test fun s19CustomersEmpty() = shoot("S19-customers-empty", shop(), Route.Customers)
    @Test fun s19Customers() = shoot("S19-customers", shop().also { Seed.ticket(it.core, customer = "Dana Reyes") }, Route.Customers)
    @Test fun more() = shoot("More", shop(), Route.More)
}
