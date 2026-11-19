package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Customer
import com.midknightltd.chalkticket.data.PriceRowRec
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.data.savePrice
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.Units

/** Builds the shop states the screen pictures show, with the app's own acts. */
object Seed {
    fun shop(core: Core) {
        core.startShop("cm", "USD")
        core.updateShop { it.copy(shopName = "Seam Room", taxPct = 8.0, rushPct = 25.0) }
    }

    fun ticket(core: Core, garment: String = "trousers", label: String = "Navy suit", due: String = "2026-11-24", rush: Boolean = false, customer: String? = null): String {
        val c = customer?.let { Customer(core.newId(), it, "555 0142", null, core.now(), core.now()) }
        return core.createTicket(Core.TicketDraft(core.newNumber(), garment, label, due, rush, c))!!
    }

    fun line(core: Core, note: String, quote: String, part: Part, op: Op, side: Side, cm: Long, origin: LineOrigin = LineOrigin.device, clauses: List<String>? = null): Line {
        val start = note.indexOf(quote)
        return Line(
            id = core.newId(), part = part, op = op, side = side, amount = cm.toDouble(), inputText = "$cm",
            nm = Units.nmOf(Rational(cm, 1), LengthUnit.CM).nm, unit = LineUnit.cm,
            quote = quote, quoteStart = start, quoteEnd = start + quote.length, status = LineStatus.proposed, origin = origin, sourceClauseIds = clauses,
        )
    }

    /** A fitting read with two lines, the second clause left uncovered so its red box shows. Returns the fitting id. */
    fun readFitting(core: Core, id: String, confirm: Boolean): String {
        val note = "Shorten left leg 2 cm. Take in waist 3 cm. Customer prefers a slim fit."
        val f = core.newFitting(id, note, "mixed")!!
        val clauses = f.review!!.clauses
        fun at(q: String) = note.indexOf(q).let { s -> clauses.filter { s >= it.start && s < it.end }.map { it.id } }
        core.upsertLine(id, f.id, line(core, note, "Shorten left leg 2 cm", Part.leg_hem, Op.shorten, Side.left, 2, LineOrigin.device, at("Shorten left leg 2 cm")))
        core.upsertLine(id, f.id, line(core, note, "Take in waist 3 cm", Part.waist, Op.take_in, Side.none, 3, LineOrigin.cloud, at("Take in waist 3 cm")))
        if (confirm) {
            val last = core.workspace.value.fittings[id]!!.first { it.id == f.id }.review!!.clauses.last()
            core.markRemark(id, f.id, last.id)
            core.confirmLines(id, f.id)
        }
        return f.id
    }

    fun prices(core: Core) {
        core.savePrice(PriceRowRec(id = core.newId(), label = "Hem trousers", garment = "trousers", part = "leg_hem", op = "shorten", priceMinor = 1800, currency = "USD", chargeScope = "each_side", createdAt = core.now(), updatedAt = core.now()))
        core.savePrice(PriceRowRec(id = core.newId(), label = "Take in waist", part = "waist", op = "take_in", priceMinor = 2500, currency = "USD", createdAt = core.now(), updatedAt = core.now()))
    }

    /** A ticket with a confirmed fitting and an approved version. Returns (ticket id, version id). */
    fun approved(core: Core): Pair<String, String> {
        prices(core)
        val id = ticket(core, rush = true, customer = "Dana Reyes")
        readFitting(core, id, confirm = true)
        val cuts = core.sheetLines(id).filter { it.isShorten }.associate { it.key to "cut" }
        val v = core.approve(id, core.newId(), cuts, emptyMap(), customerAgreed = true, secondReader = "off")!!
        return id to v.id
    }
}
