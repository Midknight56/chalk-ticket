package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** What the two top bar chips say. */
data class BarState(val sync: String, val syncWarn: Boolean, val model: String, val onModel: () -> Unit)

/** The top bar: back, the screen name, the sync chip and the model chip, then the ruler strip. */
@Composable
fun TopBar(title: String, bar: BarState, onBack: (() -> Unit)?, menu: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().background(Tokens.paper)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Tokens.edge),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            if (onBack != null) {
                Box(
                    Modifier.testTag("btn:back").size(Tokens.touch).clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Text("‹", style = Type.title) }
            }
            Text(title, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = if (onBack == null) Tokens.tight else Tokens.none))
            menu?.invoke()
        }
        // The two status chips get their own row, so the screen name never loses its room on a small phone.
        // A chip that does not fit beside the other goes to the next row, so no chip is ever cut short.
        // With a menu button above, the chips keep 12 dp below it, so the model chip is never pressed by mistake.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(top = if (menu != null) Tokens.gap else Tokens.none),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.small),
        ) {
            BarChip(bar.sync, null, tag = "chip:sync", tone = if (bar.syncWarn) Tokens.thread else Tokens.leaf)
            BarChip(bar.model, bar.onModel, tag = "chip:model")
        }
        RulerStrip()
    }
}

enum class Tab { QUEUE, PRICES, MORE }

/** Three tabs at the bottom: Queue, Prices, More. */
@Composable
fun BottomTabs(current: Tab?, onTab: (Tab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Tokens.card)
            .border(Tokens.hair, Tokens.ink.copy(alpha = 0.25f))
            .navigationBarsPadding()
            .padding(horizontal = Tokens.edge, vertical = Tokens.small),
        horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
    ) {
        for ((tab, key) in listOf(Tab.QUEUE to "nav.queue", Tab.PRICES to "nav.prices", Tab.MORE to "nav.more")) {
            val on = tab == current
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = Tokens.touch)
                    .background(if (on) Tokens.tape else Tokens.card, RoundedCornerShape(Tokens.corner))
                    .border(if (on) Tokens.rule else Tokens.none, Tokens.ink, RoundedCornerShape(Tokens.corner))
                    .clickable(role = Role.Tab) { onTab(tab) }
                    .testTag("tab:${tab.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                // Three tabs share 328 dp: at the largest font (2.0) one word no longer fits with 8 dp each side, so
                // the tab label grows to 1.8 at most. Everything else on screen grows to the full size.
                val d = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.8f)),
                ) { Text(S(key), style = Type.label, textAlign = TextAlign.Center) }
            }
        }
    }
}

/**
 * A screen: top bar, a scrolling body 16 dp from each edge, an optional footer of actions, and the tabs when [tab]
 * is set. The body moves up with the keyboard.
 */
@Composable
fun Screen(
    title: String,
    bar: BarState,
    onBack: (() -> Unit)? = null,
    tab: Tab? = null,
    onTab: (Tab) -> Unit = {},
    scroll: Boolean = true,
    menu: (@Composable () -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    tag: String = title,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Tokens.paper).windowInsetsPadding(WindowInsets(0)).testTag("screen:$tag")) {
        TopBar(title, bar, onBack, menu)
        val bodyMod = Modifier.weight(1f).fillMaxWidth().imePadding()
        Column(
            (if (scroll) bodyMod.verticalScroll(rememberScrollState()) else bodyMod).padding(horizontal = Tokens.edge, vertical = Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            content = body,
        )
        if (footer != null) {
            Column(
                Modifier.fillMaxWidth().background(Tokens.paper).border(Tokens.hair, Tokens.ink.copy(alpha = 0.15f))
                    .padding(horizontal = Tokens.edge, vertical = Tokens.gap).let { if (tab == null) it.navigationBarsPadding() else it },
                verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                content = footer,
            )
        }
        if (tab != null) BottomTabs(tab, onTab)
    }
}

@Composable
fun Gap(h: androidx.compose.ui.unit.Dp = Tokens.gap) = Spacer(Modifier.height(h))

@Composable
fun HGap(w: androidx.compose.ui.unit.Dp = Tokens.gap) = Spacer(Modifier.width(w))

