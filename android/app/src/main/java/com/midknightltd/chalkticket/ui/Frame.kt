package com.midknightltd.chalkticket.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.ime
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp

/** What the two top bar chips say. */
data class BarState(val sync: String, val syncWarn: Boolean, val model: String, val onModel: () -> Unit, val modelSide: String = "quiet")

/** Back: an icon and the word, a 48 high target with 8 of padding each side. */
@Composable
fun BackButton(onBack: () -> Unit) {
    val label = S("common.back")
    Row(
        Modifier
            .testTag("btn:back")
            .heightIn(min = Tokens.touch)
            .clip(RoundedCornerShape(Tokens.corner))
            .clickable(role = Role.Button, onClick = onBack)
            .semantics { contentDescription = label }
            .padding(horizontal = Tokens.inner),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.small),
    ) {
        AppIcon("arrow_back", tint = Tokens.ink, modifier = Modifier.clearAndSetSemantics {})
        Text(label, style = Type.label, modifier = Modifier.clearAndSetSemantics {})
    }
}

/**
 * The header (redesign of 24 Nov 2026): row 1 Back, row 2 the large title (with the menu button beside it), row 3 the two
 * tags (sync state and model state), then the ruler strip. A tag that does not fit beside the other goes to the next row.
 */
@Composable
fun TopBar(title: String, bar: BarState, onBack: (() -> Unit)?, menu: (@Composable () -> Unit)? = null, compact: Boolean = false) {
    Column(Modifier.fillMaxWidth().background(Tokens.paper)) {
        if (onBack != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(top = Tokens.inner)) { BackButton(onBack) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(top = if (onBack == null) Tokens.edge else Tokens.tight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            FitTitle(title, modifier = Modifier.weight(1f), maxLines = 3)
            menu?.invoke()
        }
        // With the keyboard up the tags and the ruler strip wait: the page needs the room.
        if (!compact) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(top = if (menu != null) Tokens.gap else Tokens.none, bottom = Tokens.small),
                horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
                verticalArrangement = Arrangement.spacedBy(Tokens.none),
            ) {
                BarChip(bar.sync, null, tag = "chip:sync", tone = Tokens.inkSoft, icon = if (bar.syncWarn) "schedule" else "check")
                val side = when (bar.modelSide) { "cloud" -> Tokens.thread; "device" -> Tokens.leaf; else -> Tokens.inkSoft }
                BarChip(bar.model, bar.onModel, tag = "chip:model", tone = side, icon = when (bar.modelSide) { "cloud" -> "cloud"; "device" -> "mobile"; else -> null })
            }
            RulerStrip()
        }
    }
}

enum class Tab { QUEUE, PRICES, MORE }

/** Three tabs at the bottom: Queue, Prices, More. Icon over label; the active tab is tape yellow with the filled icon. */
@Composable
fun BottomTabs(current: Tab?, onTab: (Tab) -> Unit) {
    val tabs = listOf(Triple(Tab.QUEUE, "nav.queue", "confirmation_number"), Triple(Tab.PRICES, "nav.prices", "sell"), Triple(Tab.MORE, "nav.more", "more_horiz"))
    Column(Modifier.fillMaxWidth().background(Tokens.card).navigationBarsPadding()) {
        Spacer(Modifier.fillMaxWidth().height(Tokens.rule).background(Tokens.lineSoft))
        // Three tabs share one row at every text size. The labels grow with the phone's text size as far as the widest one
        // still fits whole in its third, and all three share that size.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(top = Tokens.gap, bottom = Tokens.small)) {
            val measurer = rememberTextMeasurer()
            // Measured with the theme's text style under it, as the label is drawn.
            val style = LocalTextStyle.current.merge(Type.tab)
            val labels = tabs.map { S(it.second) }
            val room = with(LocalDensity.current) { (constraints.maxWidth - 2 * Tokens.gap.roundToPx()) / tabs.size - 2 * Tokens.inner.roundToPx() }
            val widest = labels.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
            // Text widths do not scale exactly with the size, so the first step is checked and taken down until it fits.
            var fit = if (widest > room) room.toFloat() / widest else 1f
            while (fit > 0.4f && labels.any { measurer.measure(it, Type.scaled(style, fit), softWrap = false, maxLines = 1).size.width > room }) fit -= 0.01f
            val label = if (fit < 1f) Type.scaled(style, fit) else style
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for ((tab, key, icon) in tabs) {
                    val on = tab == current
                    val tint = if (on) Tokens.onTape else Tokens.inkSoft
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = Tokens.rowMin)
                            .background(if (on) Tokens.tape else Color.Transparent, RoundedCornerShape(Tokens.corner))
                            .semantics(mergeDescendants = true) { role = Role.Tab; selected = on }
                            .clickable(role = Role.Tab) { onTab(tab) }
                            .testTag("tab:${tab.name.lowercase()}")
                            .padding(horizontal = Tokens.inner, vertical = Tokens.tight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        AppIcon(icon, tint = tint, fill = on)
                        Text(S(key), style = label.copy(color = tint), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** True inside a footer drawn at the end of the page while the screen's main button is pinned above the keyboard. */
val LocalActionPinned = androidx.compose.runtime.compositionLocalOf { false }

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
    footerRoom: androidx.compose.ui.unit.Dp = Tokens.roomAboveKeyboard,
    /** The main button, pinned above the keyboard while the rest of the footer is at the end of the page. The footer leaves
     *  it out while [LocalActionPinned] is true. */
    keyboardAction: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    // The keyboard is up when the window gives the screen room at the bottom for it.
    val density = LocalDensity.current
    val keyboardDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val keyboardUp = keyboardDp > Tokens.none
    // The padding for the keyboard is on the whole screen (on the page alone, a fixed header and footer took the keyboard's
    // height out of what was left and the page was 0 dp high on a 360 x 640 phone). With the keyboard up the header drops its
    // tags and ruler strip and the tabs wait. Where less than [footerRoom] is left above the keyboard, the footer
    // goes to the end of the page too, so the page keeps room for a field and a line under it.
    // At a large text size the header and the footer scroll with the page: pinned with the tabs they left a 568 high phone
    // almost no page.
    val allScrolls = scroll && largeText()
    val footerInPage = !allScrolls && keyboardUp && scroll && footer != null && (LocalConfiguration.current.screenHeightDp.dp - keyboardDp) < footerRoom
    @Composable
    fun footerBox(inPage: Boolean) {
        Column(
            Modifier.fillMaxWidth().background(Tokens.card).border(Tokens.hair, Tokens.lineSoft)
                .padding(horizontal = if (inPage) Tokens.gap else Tokens.edge, vertical = Tokens.gap)
                .let { if (tab == null && !inPage) it.navigationBarsPadding() else it }
                .testTag("footer"),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            content = footer!!,
        )
    }
    Column(Modifier.fillMaxSize().background(Tokens.paper).windowInsetsPadding(WindowInsets(0)).imePadding().testTag("screen:$tag")) {
        if (!allScrolls) TopBar(title, bar, onBack, menu, compact = keyboardUp)
        val bodyMod = Modifier.weight(1f).fillMaxWidth().testTag("body:$tag")
        Column(if (scroll) bodyMod.verticalScroll(rememberScrollState()) else bodyMod) {
            if (allScrolls) TopBar(title, bar, onBack, menu, compact = keyboardUp)
            Column(
                (if (scroll) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(horizontal = Tokens.edge, vertical = Tokens.gap),
                verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            ) {
                body()
                if (footerInPage) androidx.compose.runtime.CompositionLocalProvider(LocalActionPinned provides (keyboardAction != null)) { footerBox(inPage = true) }
            }
            if (footer != null && allScrolls) footerBox(inPage = false)
        }
        if (footer != null && !footerInPage && !allScrolls) footerBox(inPage = false)
        if (footerInPage && keyboardAction != null) {
            Column(Modifier.fillMaxWidth().background(Tokens.card).border(Tokens.hair, Tokens.lineSoft).padding(horizontal = Tokens.edge, vertical = Tokens.gap).testTag("keyboard-action")) {
                keyboardAction()
            }
        }
        if (tab != null && !keyboardUp) BottomTabs(tab, onTab)
    }
}

@Composable
fun Gap(h: androidx.compose.ui.unit.Dp = Tokens.gap) = Spacer(Modifier.height(h))

@Composable
fun HGap(w: androidx.compose.ui.unit.Dp = Tokens.gap) = Spacer(Modifier.width(w))

