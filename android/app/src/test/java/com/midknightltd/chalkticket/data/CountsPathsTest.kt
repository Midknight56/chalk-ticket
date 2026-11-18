package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.assertCounted
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.chalkticket.ui.Seed
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec 4h usage counts on their own paths: each act is driven through the core, never by a direct count call. */
class CountsPathsTest {
    @BeforeTest fun setUp() = TestShared.install()

    /** A world with no device model unless [device]; the What goes up sheet answers [decision] through the real sheet. */
    private fun world(answers: List<FakeAnswer> = emptyList(), decision: Decision = Decision.SEND, device: DeviceStatus = DeviceStatus.UNAVAILABLE, signedIn: Boolean = false): DebugWorld {
        val w = DebugWorld(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            device = FakeDeviceControl(status = device),
            world = FakeWorld(deviceAvailable = device == DeviceStatus.AVAILABLE, online = true),
            answers = answers,
            signedIn = signedIn,
        )
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(decision) } }
        runBlocking { w.core.start(); w.core.gate.refresh() }
        return w
    }

    private suspend fun until(what: String, ok: () -> Boolean) = try {
        withTimeout(10_000) { while (!ok()) delay(20) }
    } catch (e: Exception) {
        throw AssertionError("timed out waiting for $what")
    }

    private fun counted(w: DebugWorld, name: String) = kotlinx.coroutines.runBlocking { w.core.usage.settled { (w.core.usage.pending()[name] ?: 0) + w.account.counts.values.sumOf { it[name] ?: 0 } } }

    private fun line(core: Core, id: String, fid: String, part: Part, op: Op, side: Side, cm: Long, q: String, start: Int) =
        core.upsertLine(id, fid, Line(
            id = core.newId(), part = part, op = op, side = side, amount = cm.toDouble(), inputText = "$cm",
            nm = Units.nmOf(Rational(cm, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = Basis.additional,
            quote = q, quoteStart = start, quoteEnd = start + q.length, status = LineStatus.confirmed, origin = LineOrigin.manual,
        ))

    private fun lines(json: String) = Json.parseToJsonElement(json)

    @Test fun shopTicketConfirmApproveAndPickup() {
        val w = world()
        Seed.shop(w.core)
        assertCounted(w, "tour_end")
        val id = Seed.ticket(w.core)
        assertCounted(w, "ticket_new_end")
        Seed.readFitting(w.core, id, confirm = true)
        assertCounted(w, "lines_confirm_start")
        assertCounted(w, "lines_confirm_end")
        val (approved, _) = Seed.approved(w.core)
        assertCounted(w, "approve_start")
        assertCounted(w, "approve_end")
        assertNull(w.core.approve("no-such-ticket", w.core.newId(), emptyMap(), emptyMap(), customerAgreed = true, secondReader = "off"))
        assertCounted(w, "approve_start", 2)
        assertCounted(w, "approve_fail")
        assertTrue(w.core.pickUp(approved, 4000, ""))
        assertCounted(w, "pickup_start")
        assertCounted(w, "pickup_end")
    }

    @Test fun answeringAPinCountsIt() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        val box = w.core.pinsOf(id, fid).first { it.rule == "R6" }
        w.core.answerPin(id, fid, box, "remark")
        assertCounted(w, "pin_answered")
    }

    @Test fun readNoteCountsStartEndAndThePreview() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.READ, obj = lines(
            """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unstated","quote":"Take in waist 2 cm"}]}"""))))
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        w.core.readNote(id, "Take in waist 2 cm.")
        until("note_read_end") { counted(w, "note_read_end") > 0 }
        assertCounted(w, "note_read_end")
        assertCounted(w, "note_read_start")
        assertCounted(w, "preview_shown")
    }

    @Test fun aReadThatFailsCountsFail() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.READ, error = "forbidden")))
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        w.core.readNote(id, "Take in waist 2 cm.")
        until("note_read_fail") { counted(w, "note_read_fail") > 0 }
        assertCounted(w, "note_read_fail")
        assertCounted(w, "note_read_start")
    }

    @Test fun aQuotaThatStaysCounts429() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.READ, error = "rate_limited")))
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        w.core.readNote(id, "Take in waist 2 cm.")
        until("cloud_429") { counted(w, "cloud_429") > 0 }
        assertCounted(w, "cloud_429")
    }

    @Test fun notThisTimeAndDeviceModelOnlyAreCounted() = runBlocking {
        val no = world(listOf(FakeAnswer(Features.READ, text = """{"lines":[]}""")), decision = Decision.NOT_NOW)
        Seed.shop(no.core)
        no.core.readNote(Seed.ticket(no.core), "Take in waist 2 cm.")
        until("preview_refused") { counted(no, "preview_refused") > 0 }
        assertCounted(no, "preview_refused")
        val pv = world(listOf(FakeAnswer(Features.READ, text = """{"lines":[]}""")), decision = Decision.PRIVATE)
        Seed.shop(pv.core)
        pv.core.readNote(Seed.ticket(pv.core), "Take in waist 2 cm.")
        until("private_on") { counted(pv, "private_on") > 0 }
        assertCounted(pv, "private_on")
    }

    private fun confirmedWaist(core: Core) {
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, "Take in waist 3 cm.")!!
        line(core, id, f.id, Part.waist, Op.take_in, Side.none, 3, "Take in waist 3 cm", 0)
        core.confirmLines(id, f.id)
    }

    @Test fun secondReaderCountsStartAndEnd() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.SECOND, obj = lines(
            """{"lines":[{"part":"waist","op":"take_in","side":"none","amount":3,"unit":"cm","basis":"additional","quote":"Take in waist 3 cm"}]}"""))))
        confirmedWaist(w.core)
        until("second_read_end") { counted(w, "second_read_end") > 0 }
        assertCounted(w, "second_read_end")
        assertCounted(w, "second_read_start")
    }

    @Test fun aSecondReadingThatFailsCountsFail() = runBlocking {
        val w = world(listOf(FakeAnswer(Features.SECOND, error = "forbidden")))
        confirmedWaist(w.core)
        until("second_read_fail") { counted(w, "second_read_fail") > 0 }
        assertCounted(w, "second_read_fail")
        assertCounted(w, "second_read_start")
        assertCounted(w, "second_read_end", 0)
    }

    @Test fun priceImportCountsStartEndAndFail() = runBlocking {
        val ok = world(listOf(FakeAnswer(Features.PRICES, text = """{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"}]}""")))
        ok.core.startShop("cm", "USD")
        ok.core.importPrices("Hem trousers \$15")
        assertCounted(ok, "prices_import_start")
        assertCounted(ok, "prices_import_end")
        val bad = world(listOf(FakeAnswer(Features.PRICES, error = "forbidden")))
        bad.core.startShop("cm", "USD")
        bad.core.importPrices("Hem trousers \$15")
        assertCounted(bad, "prices_import_start")
        assertCounted(bad, "prices_import_fail")
    }

    private fun twoLines(core: Core): String {
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, "Take in waist 3 cm. Shorten left leg 2 cm.")!!
        line(core, id, f.id, Part.waist, Op.take_in, Side.none, 3, "Take in waist 3 cm", 0)
        line(core, id, f.id, Part.leg_hem, Op.shorten, Side.left, 2, "Shorten left leg 2 cm", 20)
        core.confirmLines(id, f.id)
        return id
    }

    @Test fun customerCopyCountsStartEndAndFail() = runBlocking {
        val ok = world(listOf(FakeAnswer(Features.COPY, text = """{"sentences":["Tomar en cintura 3 cm.","Acortar el bajo izquierdo 2 cm."]}""")))
        ok.core.copyIn(twoLines(ok.core), "es")
        assertCounted(ok, "copy_start")
        assertCounted(ok, "copy_end")
        val bad = world(listOf(FakeAnswer(Features.COPY, error = "forbidden")))
        bad.core.copyIn(twoLines(bad.core), "es")
        assertCounted(bad, "copy_start")
        assertCounted(bad, "copy_fail")
    }

    @Test fun getTheModelCountsStartEndAndFail() = runBlocking {
        val ok = world(device = DeviceStatus.DOWNLOADABLE)
        ok.core.getModel()
        assertCounted(ok, "model_get_start")
        assertCounted(ok, "model_get_end")
        val none = world(device = DeviceStatus.DOWNLOADABLE)
        // The download stops part way: reading the first progress step throws, as a dropped connection would.
        none.device.downloadPercents = object : AbstractList<Int>() {
            override val size = 1
            override fun get(index: Int): Int = throw java.io.IOException("connection lost")
        }
        none.core.getModel()
        assertCounted(none, "model_get_start")
        assertCounted(none, "model_get_fail")
    }

    @Test fun saveABackupCountsStartEndAndFail() {
        val w = world()
        w.core.startShop("cm", "USD")
        assertTrue(w.core.saveBackup({ }, includeCustomers = false))
        assertCounted(w, "backup_save_start")
        assertCounted(w, "backup_save_end")
        w.core.saveBackup({ error("disk full") }, includeCustomers = false)
        assertCounted(w, "backup_save_start", 2)
        assertCounted(w, "backup_save_fail")
    }

    @Test fun openABackupCountsStartEndAndFail() {
        val from = world()
        Seed.shop(from.core)
        Seed.ticket(from.core)
        var text = ""
        assertTrue(from.core.saveBackup({ text = it }, includeCustomers = false))
        val w = world()
        w.core.startShop("cm", "USD")
        assertTrue(w.core.openBackup(text) != null)
        assertCounted(w, "backup_open_start")
        assertTrue(w.core.mergeOpenedBackup(text) != null)
        assertCounted(w, "backup_open_end")
        assertNull(w.core.openBackup("not a backup"))
        assertNull(w.core.openBackup(null)) // too big, or the file could not be read
        assertCounted(w, "backup_open_start", 3)
        assertCounted(w, "backup_open_fail", 2)
    }

    @Test fun deleteMyDataCountsTheFinishedDelete() = runBlocking {
        val w = world(signedIn = true)
        w.core.startShop("cm", "USD")
        assertTrue(w.core.deleteMyData())
        assertCounted(w, "delete_start", 0) // the waiting counts go with the data
        assertCounted(w, "delete_end") // the finished delete is counted after that, as web keeps it
    }

    @Test fun aDeleteThatStopsCountsFail() = runBlocking {
        val w = world() // signed out: the delete cannot reach the server
        w.core.startShop("cm", "USD")
        assertFalse(w.core.deleteMyData())
        assertCounted(w, "delete_start")
        assertCounted(w, "delete_fail")
    }
}
