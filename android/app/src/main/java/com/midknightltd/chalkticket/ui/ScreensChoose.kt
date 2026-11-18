package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.branchLines
import com.midknightltd.chalkticket.data.forkOf
import com.midknightltd.chalkticket.data.mergeFitting
import com.midknightltd.chalkticket.logic.Sentences

// ---- S20. Choose the current work (16.A9 step 4) ----
// A ticket changed on two devices shows each branch. Nothing is chosen for the tailor and nothing is deleted.

@Composable
fun ChooseScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    if (w.tickets[id] == null) { nav.back(); return }
    val fork = core.forkOf(id)
    val fittings = w.fittingsOf(id)
    val branches = fork.heads.map { h -> Triple(h, fittings.firstOrNull { it.id == h }, core.branchLines(id, h).map { Sentences.sentenceFor(it) }) }
    fun pick(heads: List<String>) {
        val f = core.mergeFitting(id, heads) ?: return
        nav.replace(Route.Review(id, f.id))
    }
    Screen(S("s20.title"), barState(core, nav), onBack = { nav.back() }, tag = "S20",
        footer = { if (fork.forked) PaperButton(S("s20.reviewBoth"), { pick(fork.heads) }, Modifier.fillMaxWidth(), tag = "s20:both") }) {
        if (!fork.forked) { Text(S("s4.error"), style = Type.body); return@Screen }
        Band(S("s4.fork"))
        branches.forEachIndexed { i, (head, f, lines) ->
            val differs = lines.filter { s -> branches.any { it.first != head && s !in it.third } }
            Column(Modifier.fillMaxWidth().border(Tokens.outline, Tokens.ink).padding(Tokens.edge), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                Text(S("s20.branch", "n" to i + 1), style = Type.bodyStrong)
                if (f != null) Text(S("platform.${f.createdOn}"), style = Type.small)
                if (f != null) Text(f.noteText, style = Type.body)
                for (s in differs) Text(s, style = Type.bodyStrong)
                TapeButton(S("s20.useThis"), { pick(listOf(head)) }, Modifier.fillMaxWidth(), tag = "s20:use:${i + 1}")
            }
        }
    }
}
