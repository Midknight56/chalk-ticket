package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.base.LinkResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Another account's shop as read from Firestore (customers never leave a device, so none are here). */
data class ShopTree(
    val shop: Shop?,
    val tickets: List<Ticket>,
    val fittings: Map<String, List<StoredFitting>>,
    val versions: Map<String, List<Version>>,
    val priceRows: List<PriceRowRec>,
    /** Records that failed their schema (spec C 3655): never merged, shown in "Cannot open this record". */
    val bad: List<BadRecord> = emptyList(),
)

/** A queue or account search match: number or label (any case), or the garment id. */
fun ticketMatches(t: Ticket, search: String): Boolean {
    val q = search.trim()
    return q.isNotEmpty() && (t.number.contains(q, true) || t.label.contains(q, true) || t.garment.contains(q.lowercase()))
}

/** "Search all tickets" with signal (16.A15 S2): the account's matching tickets this device lacks come down as they are. */
fun Core.searchAccount(search: String) {
    if (!online || search.isBlank()) return
    env.scope.launch {
        val tree = env.account.searchTickets(search.trim()) ?: return@launch
        noteBadRecords(tree.bad)
        saveRaw({ ws ->
            val missing = tree.tickets.filter { it.id !in ws.tickets }
            ws.copy(
                tickets = ws.tickets + missing.associateBy { it.id },
                fittings = ws.fittings + missing.associate { it.id to tree.fittings[it.id].orEmpty() },
                versions = ws.versions + missing.associate { it.id to tree.versions[it.id].orEmpty() },
            )
        })
    }
}

/** What S15 shows after "Link this shop". */
sealed interface LinkView {
    data object Idle : LinkView
    data object Busy : LinkView
    data object Done : LinkView
    /** "Google sign in did not finish. Try again." The picker closed with no token (it showed nothing before, 20 Nov). */
    data object Cancelled : LinkView
    /** "Linking did not work. Try again." */
    data object Failed : LinkView
    /** "This account has a shop. Open it, or move this device's tickets into it?" */
    data object InUse : LinkView
    /** "{n} tickets will move." with Move tickets and Cancel. */
    data class MovePreview(val n: Int) : LinkView
    /** "That shop did not open. The tickets on this device are still here." */
    data object OpenFailed : LinkView
}

/**
 * Link Google and the "This account has a shop" choice (spec S15, line 3497), as web's accountShop.ts.
 * In use: the Google account already has its own shop. "Open it" loads that shop and keeps this device's tickets as a
 * file (never deleted). "Move tickets" shows a count first, then adds only the ticket ids the account does not have;
 * a ticket on both sides keeps every fitting and version by id (16.A9), and the account's summary wins. The other
 * shop is read before the switch, so a failed read or sign in leaves this device as it was.
 */
class LinkFlow(private val core: Core) {
    private val v = MutableStateFlow<LinkView>(LinkView.Idle)
    val view: StateFlow<LinkView> = v.asStateFlow()
    private var credential: Any? = null

    suspend fun link(token: suspend () -> String?) {
        v.value = LinkView.Busy
        v.value = when (val r = core.linkGoogle(token)) {
            is LinkResult.Linked -> LinkView.Done
            is LinkResult.InUse -> { credential = r.credential; LinkView.InUse }
            is LinkResult.Cancelled -> LinkView.Cancelled
            is LinkResult.Failed -> LinkView.Failed
        }
    }

    /** "Use an existing shop": the same Google step; when that account has a shop, it opens at once (web: useExisting). */
    suspend fun useExisting(token: suspend () -> String?) {
        link(token)
        if (v.value is LinkView.InUse) openIt()
    }

    /** "Open it". */
    suspend fun openIt() = switchTo(move = false)

    /** "Move tickets": the count first, before anything switches. */
    fun move() { v.value = LinkView.MovePreview(core.workspace.value.tickets.size) }

    /** Cancel at the count: back to the choice, nothing changed. */
    fun keep() { v.value = LinkView.InUse }

    suspend fun confirmMove() = switchTo(move = true)

    private suspend fun switchTo(move: Boolean) {
        v.value = LinkView.Busy
        val cred = credential
        val tree = cred?.let { core.env.account.peekShop(it) }
        tree?.let { core.noteBadRecords(it.bad) }
        val ok = cred != null && tree != null && core.archiveWorkspace() &&
            core.switchAccount(cred) { old -> if (move) moved(old, tree) else opened(old, tree) }
        if (!ok) {
            core.usage.count("link_fail")
            v.value = LinkView.OpenFailed
            return
        }
        core.usage.count("link_end")
        v.value = LinkView.Done
    }

    companion object {
        /** "Open it": the account's shop as it is; drafts and the last sent record of this device stay. */
        fun opened(old: Workspace, tree: ShopTree): Workspace {
            val ids = tree.tickets.map { it.id }.toSet()
            return old.copy(
                shop = tree.shop ?: old.shop,
                tickets = tree.tickets.associateBy { it.id },
                fittings = tree.fittings.filterKeys { it in ids },
                versions = tree.versions.filterKeys { it in ids },
                priceRows = tree.priceRows,
                drafts = old.drafts.filterKeys { it in ids },
                unsynced = if (tree.shop == null && old.shop != null) setOf("shop") else emptySet(),
                tourDone = true,
            )
        }

        /** "Move tickets": the account's records plus this device's records it does not have, marked to go up. */
        fun moved(old: Workspace, tree: ShopTree): Workspace {
            val up = mutableSetOf<String>()
            val tickets = old.tickets.toMutableMap()
            val there = tree.tickets.map { it.id }.toSet()
            for (id in old.tickets.keys) if (id !in there) up += "ticket/$id"
            for (t in tree.tickets) tickets[t.id] = t
            fun <T> join(mine: Map<String, List<T>>, theirs: Map<String, List<T>>, kind: String, id: (T) -> String): Map<String, List<T>> =
                (mine.keys + theirs.keys).associateWith { tid ->
                    val acc = theirs[tid].orEmpty()
                    val have = acc.map(id).toSet()
                    val extra = mine[tid].orEmpty().filter { id(it) !in have }
                    extra.forEach { up += "$kind/$tid/${id(it)}" }
                    acc + extra
                }
            val fittings = join(old.fittings, tree.fittings, "fitting") { it.id }
            val versions = join(old.versions, tree.versions, "version") { it.id }
            val havePrice = tree.priceRows.map { it.id }.toSet()
            val extraPrices = old.priceRows.filter { it.id !in havePrice }
            extraPrices.forEach { up += "price/${it.id}" }
            if (tree.shop == null && old.shop != null) up += "shop"
            return old.copy(
                shop = tree.shop ?: old.shop,
                tickets = tickets,
                fittings = fittings,
                versions = versions,
                priceRows = tree.priceRows + extraPrices,
                unsynced = up,
                tourDone = true,
            )
        }
    }
}
