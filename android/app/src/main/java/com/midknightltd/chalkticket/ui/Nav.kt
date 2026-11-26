package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.gate.GateState

/** Every screen of the app. Back always returns to the screen that opened the current one. */
sealed interface Route {
    data object Tour : Route
    data object Gate : Route
    data object Queue : Route
    data class NewTicket(val editId: String? = null) : Route
    data class Ticket(val id: String) : Route
    data class Note(val id: String) : Route
    data class Review(val id: String, val fittingId: String) : Route
    data class LineEdit(val id: String, val fittingId: String, val lineId: String? = null, val clauseId: String? = null) : Route
    data class Compare(val id: String) : Route
    data class Approve(val id: String) : Route
    data class JobTicket(val id: String, val versionId: String) : Route
    data class Pickup(val id: String) : Route
    data object History : Route
    data object Prices : Route
    data object Ledger : Route
    data object Settings : Route
    data object About : Route
    data object Sent : Route
    data class Copy(val id: String) : Route
    data class Choose(val id: String) : Route
    data object Customers : Route
    data object More : Route
    /** Spec C 3655: account records that failed their schema, each with Export. */
    data object BadRecords : Route
}

class Nav(start: Route) {
    val stack = mutableStateListOf(start)
    val top: Route get() = stack.last()
    fun go(r: Route) { stack.add(r) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    /**
     * Where the phone's own Back goes: the screen under this one, or the Queue from a tab opened on its own (Prices,
     * More). Null on the first screens (Tour, Gate, Queue): there Back closes the app.
     */
    val systemBackTarget: Route?
        get() = when {
            stack.size > 1 -> stack[stack.lastIndex - 1]
            top == Route.Tour || top == Route.Gate || top == Route.Queue -> null
            else -> Route.Queue
        }

    fun systemBack() {
        if (stack.size > 1) back() else if (systemBackTarget != null) reset(Route.Queue)
    }
    fun reset(r: Route) {
        stack.clear()
        stack.add(r)
    }
    /** Replaces the current screen (for example S3 "Save" opens S4 in its place). */
    fun replace(r: Route) {
        stack.removeAt(stack.lastIndex)
        stack.add(r)
    }
    fun tab(t: Tab) = reset(
        when (t) {
            Tab.QUEUE -> Route.Queue
            Tab.PRICES -> Route.Prices
            Tab.MORE -> Route.More
        },
    )
}

/** Where the lines of one read came from, in the shared chip words; null for a read not made yet. */
fun readSourceWords(origins: Set<String>): String? {
    val words = listOfNotNull(
        S("chip.source.device").takeIf { "device" in origins },
        S("chip.source.cloud").takeIf { "cloud" in origins },
        S("chip.source.manual").takeIf { "manual" in origins },
        S("chip.source.unknown").takeIf { "unknown" in origins },
    )
    return words.takeIf { it.isNotEmpty() }?.joinToString(" + ")
}

/** The two top bar chips, worked out from the store, the account and the model gate. */
@Composable
fun barState(core: Core, nav: Nav): BarState {
    val w by core.workspace.collectAsState()
    val gate by core.gate.state.collectAsState()
    val sign by core.env.account.state.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val waiting = w.unsynced.size
    val busy by core.syncBusy.collectAsState()
    val sync = when {
        busy && waiting > 0 -> S("chip.sync.notYet") // the band above the screen says why (spec line 4053)
        sign !is SignInState.SignedIn && waiting > 0 -> S("chip.sync.notYet")
        waiting > 0 -> S("chip.sync.waiting", "n" to waiting)
        else -> S("chip.sync.allSaved")
    }
    val cloud = core.cloudState() == CloudState.ON
    val model = when (val g = gate) {
        is GateState.CheckFailed -> S("chip.model.checkFailed")
        is GateState.Ready -> if (w.shop?.deviceOnly == true) S("chip.model.deviceOnly") else S("chip.model.ready")
        is GateState.Downloading -> g.percent?.let { S("chip.model.downloading", "pct" to it) } ?: S("chip.model.downloadingNoPct")
        else -> when {
            w.shop?.deviceOnly == true -> S("chip.model.deviceOnly")
            cloud && online -> S("chip.model.cloudOnly")
            else -> S("chip.model.none")
        }
    }
    // Which side the model tag shows: the phone (green), the cloud (blue), or neither (quiet).
    val side = when {
        gate is GateState.Ready -> "device"
        gate is GateState.Downloading -> "quiet"
        w.shop?.deviceOnly == true -> "device"
        cloud && online -> "cloud"
        else -> "quiet"
    }
    return remember(sync, model, waiting, side) { BarState(sync, waiting > 0, model, { nav.go(Route.Gate) }, side) }
}
