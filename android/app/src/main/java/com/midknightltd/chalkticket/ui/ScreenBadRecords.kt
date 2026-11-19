package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.midknightltd.chalkticket.data.Core

/** Shares one record's raw JSON (the export of "Cannot open this record"). Tests swap it. */
internal var exportRecord: (android.content.Context, String) -> Unit = { context, json ->
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/json").putExtra(android.content.Intent.EXTRA_TEXT, json)
    context.startActivity(android.content.Intent.createChooser(send, S("common.export")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Spec C 3655: account records that failed their schema. They never reach approval or the ticket page; each can be exported. */
@Composable
fun BadRecordsScreen(core: Core, nav: Nav) {
    val bad by core.badRecords.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    Screen(S("err.cannotOpen"), barState(core, nav), onBack = { nav.back() }, tag = "BadRecords") {
        for (r in bad) PaperCard(tag = "bad:${r.path}") {
            Text(S("err.cannotOpen"), style = Type.label)
            Text(r.path, style = Type.monoSmall)
            Text(r.problems.first(), style = Type.small)
            PaperButton(S("common.export"), { exportRecord(context, r.json) }, Modifier.fillMaxWidth(), tag = "export:${r.path}")
        }
    }
}
