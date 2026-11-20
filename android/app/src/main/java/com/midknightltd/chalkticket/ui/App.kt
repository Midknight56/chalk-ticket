package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.midknightltd.chalkticket.data.Core

/** The whole app: one route on top of the stack, and the "What goes up" sheet over it when a request waits. */
@Composable
fun ChalkApp(core: Core, start: Route? = null) {
    // Data safety: the saved work could not be read. S2's error shows (spec line 137) with "Try again", and nothing can be
    // written over the files until they read.
    val failed by core.loadState.collectAsState()
    if (failed) {
        Column(Modifier.fillMaxSize().background(Tokens.paper).safeDrawingPadding().padding(Tokens.edge).testTag("load-failed"),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            Text(S("s2.title"), style = Type.title)
            EmptyState(S("s2.error"))
            TapeButton(S("common.tryAgain"), { core.retryLoad() }, Modifier.fillMaxWidth())
        }
        return
    }
    val w = core.workspace.value
    val nav = remember { Nav(start ?: if (w.tourDone && w.shop != null) Route.Queue else Route.Tour) }
    val sheet by core.sheet.collectAsState()
    LaunchedEffect(Unit) { core.launchStart() }
    val online by core.env.signal.online.collectAsState()
    LaunchedEffect(online) { if (online) core.launchOnSignal() }
    MaterialTheme(colorScheme = lightColorScheme(primary = Tokens.ink, background = Tokens.paper, surface = Tokens.paper, error = Tokens.pinRed)) {
        Box(Modifier.fillMaxSize().background(Tokens.paper)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                BackHandler(nav.systemBackTarget != null) { nav.systemBack() }
                // Spec 16.A15: the device is full. Shown above every screen, with the way to the backup.
                val full by core.storageFull.collectAsState()
                if (full) Band(S("err.storage"), Modifier.testTag("storage-full")) {
                    PaperButton(S("s15.backup"), { nav.go(Route.Settings) })
                }
                // Spec line 4034: a local save failure is never silent. It shows until a save works.
                val saveError by core.saveError.collectAsState()
                if (saveError != null) Band(S("err.notSaved"), Modifier.testTag("save-failed"))
                // Spec line 4053: the account is busy; the work waits on the device and the export stays open.
                val syncBusy by core.syncBusy.collectAsState()
                if (syncBusy) Band(S("err.serviceQuota"), Modifier.testTag("sync-busy")) { PaperButton(S("s15.backup"), { nav.go(Route.Settings) }) }
                RouteScreen(core, nav, nav.top)
            }
            sheet?.let { WhatGoesUpSheet(core, it) }
        }
    }
}

@Composable
fun RouteScreen(core: Core, nav: Nav, r: Route) {
    when (r) {
        Route.Tour -> TourScreen(core, nav)
        Route.Gate -> GateScreen(core, nav)
        Route.Queue -> QueueScreen(core, nav)
        is Route.NewTicket -> NewTicketScreen(core, nav, r.editId)
        is Route.Ticket -> TicketScreen(core, nav, r.id)
        is Route.Note -> NoteScreen(core, nav, r.id)
        is Route.Review -> ReviewScreen(core, nav, r.id, r.fittingId)
        is Route.LineEdit -> LineEditScreen(core, nav, r.id, r.fittingId, r.lineId, r.clauseId)
        is Route.Compare -> CompareScreen(core, nav, r.id)
        is Route.Approve -> ApproveScreen(core, nav, r.id)
        is Route.JobTicket -> JobTicketScreen(core, nav, r.id, r.versionId)
        is Route.Pickup -> PickupScreen(core, nav, r.id)
        Route.History -> HistoryScreen(core, nav)
        Route.Prices -> PricesScreen(core, nav)
        Route.Ledger -> LedgerScreen(core, nav)
        Route.Settings -> SettingsScreen(core, nav)
        Route.About -> AboutScreen(core, nav)
        Route.Sent -> SentScreen(core, nav)
        is Route.Copy -> CopyScreen(core, nav, r.id)
        is Route.Choose -> ChooseScreen(core, nav, r.id)
        Route.Customers -> CustomersScreen(core, nav)
        Route.More -> MoreScreen(core, nav)
        Route.BadRecords -> BadRecordsScreen(core, nav)
    }
}
