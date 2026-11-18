package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.ForkResult
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Linked
import com.midknightltd.chalkticket.logic.Sentences
import com.midknightltd.chalkticket.logic.StateLine
import com.midknightltd.chalkticket.logic.StateLogic
import com.midknightltd.chalkticket.logic.StateOptions
import com.midknightltd.chalkticket.logic.findForks
import com.midknightltd.chalkticket.ui.S

/**
 * 16.A9 fork check on the confirmed fittings and the versions (web: work.forkOf). A fitting saved before parent links
 * has no `basedOn`: it counts as built on the fitting one seq before it, so old tickets are one chain.
 */
fun Core.forkOf(ticketId: String): ForkResult {
    val w = workspace.value
    val fs = w.fittingsOf(ticketId).filter { it.confirmed }
    val r = findForks(fs.map { f ->
        Linked(f.id, f.basedOn ?: if (f.seq > 1) fs.firstOrNull { it.seq == f.seq - 1 }?.id else null, f.mergedFrom.orEmpty())
    })
    val vs = w.versionsOf(ticketId)
    val v = findForks(vs.map { x -> Linked(x.id, x.basedOnVersion ?: if (x.n > 1) vs.firstOrNull { it.n == x.n - 1 }?.id else null) })
    return r.copy(forked = r.forked || v.forked)
}

/** The state lines of one branch: its chain of fittings from the head back to the first. */
fun Core.branchLines(ticketId: String, head: String): List<StateLine> {
    val chain = forkOf(ticketId).branches[head].orEmpty().toSet()
    val fs = workspace.value.fittingsOf(ticketId).filter { it.id in chain }.map { it.logic() }
    return StateLogic.computeState(fs, StateOptions(unit)).lines
}

/**
 * S20 (16.A9 step 4). "Use this one" (`heads` = the chosen head) or "Review both" (`heads` = every head): a new
 * fitting whose `basedOn` is the first of `heads` and whose `mergedFrom` lists the other heads. Its note holds each
 * branch's current sentences (under "Branch n" when more than one), and its lines copy those state lines as proposed,
 * each quoting its sentence. Nothing adds automatically and nothing is deleted.
 */
fun Core.mergeFitting(ticketId: String, heads: List<String>): StoredFitting? {
    val fork = forkOf(ticketId)
    if (heads.isEmpty()) return null
    val groups = heads.map { h -> (fork.heads.indexOf(h) + 1) to branchLines(ticketId, h) }
    val note = groups.joinToString("\n") { (n, lines) ->
        val text = lines.joinToString(" ") { Sentences.sentenceFor(it) }
        if (heads.size > 1) "${S("s20.branch", "n" to n)}: $text" else text
    }
    val f = newFitting(ticketId, note, readBy = "none") ?: return null
    val sources = workspace.value.fittingsOf(ticketId).flatMap { it.lines }.associateBy { it.id }
    var at = 0
    val lines = groups.flatMap { (_, ls) ->
        ls.map { l ->
            val s = Sentences.sentenceFor(l)
            val start = f.noteText.indexOf(s, at).also { if (it >= 0) at = it + s.length }
            val src = l.sourceLineIds.singleOrNull()?.let { sources[it] }
            val same = src != null && src.nm == l.nm && src.unit == l.unit
            val amount = when {
                l.nm == null || l.unit == LineUnit.none -> null
                same && src?.amount != null -> src.amount
                else -> l.nm.toDouble() / (if (l.unit == LineUnit.`in`) 25_400_000.0 else 10_000_000.0)
            }
            Line(
                id = newId(), part = l.part, op = l.op, side = l.side,
                amount = amount, inputText = amount?.let { if (same && src?.inputText != null) src.inputText else java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() },
                valueConfirmed = amount?.let { true }, nm = l.nm, unit = l.unit, basis = Basis.total,
                quote = s, quoteStart = if (start >= 0) start else 0, quoteEnd = if (start >= 0) start + s.length else 0,
                remark = l.remark, unitConfirmed = true, partConfirmed = true, status = LineStatus.proposed, origin = LineOrigin.manual,
            )
        }
    }
    val ok = updateFitting(ticketId, f.id) { x ->
        x.copy(basedOn = heads.first(), mergedFrom = fork.heads.filter { it != heads.first() }.ifEmpty { null }, lines = lines)
    }
    return if (ok) workspace.value.fittingsOf(ticketId).firstOrNull { it.id == f.id } else null
}
