package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val shape = RoundedCornerShape(Tokens.corner)

// ---------- Icons ----------

private val iconCache = HashMap<String, ImageVector>()

/** Material Symbols Outlined 400 path data from Icons.kt (made by hybrid-kit tools/icons.mjs), as a vector in one colour. */
internal fun iconVector(key: String, color: Color): ImageVector? {
    val d = IconPaths[key] ?: return null
    return iconCache.getOrPut("$key@${color.value}") {
        ImageVector.Builder(name = key, defaultWidth = Tokens.iconBox, defaultHeight = Tokens.iconBox, viewportWidth = 960f, viewportHeight = 960f)
            .apply { group(translationY = 960f) { addPath(pathData = PathParser().parsePathString(d).toNodes(), fill = SolidColor(color)) } }
            .build()
    }
}

/** An icon, sized with the text (22 sp at normal text, so it grows with the phone's font size). A word sits beside it. */
@Composable
fun AppIcon(name: String, tint: Color, modifier: Modifier = Modifier, fill: Boolean = false, size: TextUnit = Type.iconSize) {
    val key = if (fill && IconPaths.containsKey("$name-fill")) "$name-fill" else name
    val vector = iconVector(key, tint) ?: return
    val side = with(LocalDensity.current) { size.toDp() }
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier.size(side).testTag("icon:$key"),
    )
}

/** The page title: Zilla Slab 600 at 30, never wider than 14% of the screen once the text has grown (the board's cap). */
@Composable
fun pageTitleStyle(): TextStyle {
    val scale = LocalDensity.current.fontScale
    val widthDp = LocalConfiguration.current.screenWidthDp
    val dp = minOf(30f * scale, widthDp * 0.14f)
    val sp = dp / scale
    return Type.title.copy(fontSize = sp.sp, lineHeight = (sp * 1.1f).sp)
}

/**
 * The page title. It never breaks inside a word: when its longest word is wider than the room (a long word at 320 dp with
 * the largest text), the title gets smaller until that word fits. Two words may still wrap between them.
 */
@Composable
fun FitTitle(title: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val style = pageTitleStyle()
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val longest = title.split(' ').maxByOrNull { it.length }.orEmpty()
        val wide = measurer.measure(longest, style, softWrap = false, maxLines = 1).size.width
        val room = constraints.maxWidth
        val shrink = if (wide > room && wide > 0) room.toFloat() / wide * 0.98f else 1f
        // A title that would end in an ellipsis steps down first, 5% at a time to 70%.
        var step by remember(title, room, maxLines) { mutableFloatStateOf(1f) }
        val fitted = (shrink * step).let { by -> if (by < 1f) style.copy(fontSize = style.fontSize * by, lineHeight = style.lineHeight * by) else style }
        Text(
            text = title, style = fitted, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
            onTextLayout = { l -> if (l.lineCount > 0 && l.isLineEllipsized(l.lineCount - 1) && step > 0.7f) step *= 0.95f },
        )
    }
}

/**
 * A name in a card or a row. While a line would end inside a word it steps down 5% at a time to half size. Words still
 * wrap at spaces.
 */
@Composable
fun NameText(name: String, style: TextStyle, modifier: Modifier = Modifier) {
    var step by remember(name, style) { mutableFloatStateOf(1f) }
    Text(
        text = name,
        style = if (step < 1f) style.copy(fontSize = style.fontSize * step, lineHeight = style.lineHeight * step) else style,
        modifier = modifier,
        onTextLayout = { l ->
            val text = l.layoutInput.text.text
            val broken = (0 until l.lineCount - 1).any { line ->
                val end = l.getLineEnd(line, visibleEnd = false)
                end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
            }
            if (broken && step > 0.5f) step *= 0.95f
        },
    )
}

/** Lets a control reach [h] past each side of its slot, so a tap area can have padding while its words keep their place. */
fun Modifier.bleed(h: Dp): Modifier = this.layout { measurable, constraints ->
    val px = h.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minWidth + 2 * px,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * px else constraints.maxWidth,
        ),
    )
    layout(placeable.width - 2 * px, placeable.height) { placeable.place(-px, 0) }
}


/** The main button: tape yellow, a 2 dp ink outline, and a dashed stitch line 6 dp inside the edge; 52 tall. */
@Composable
fun TapeButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tag: String = text, icon: String? = null) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        !enabled -> Tokens.paper
        pressed -> Tokens.tapePressed
        else -> Tokens.tape
    }
    val words = if (enabled) Tokens.onTape else Tokens.inkFaint
    val edge = if (enabled) Tokens.ink else Tokens.inkFaint
    Box(
        modifier
            .testTag("btn:$tag")
            .heightIn(min = Tokens.bigButton)
            .widthIn(min = Tokens.touch)
            .background(fill, shape)
            .border(Tokens.outline, edge, shape)
            .drawBehind {
                val inset = 6.dp.toPx()
                drawRoundRect(
                    color = words,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = Tokens.inner),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) AppIcon(icon, tint = words)
            Text(text, style = Type.label.copy(color = words), textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/** The quiet button: a 2 dp ink outline on the card colour; 48 tall (52 for a page's main choices). */
@Composable
fun PaperButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, tag: String = text, icon: String? = null) {
    val ink = when {
        !enabled -> Tokens.inkFaint
        danger -> Tokens.pinRed
        else -> Tokens.ink
    }
    Box(
        modifier
            .testTag("btn:$tag")
            .heightIn(min = Tokens.touch)
            .widthIn(min = Tokens.touch)
            .background(Tokens.card, shape)
            .border(Tokens.outline, ink, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = Tokens.inner),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.small, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) AppIcon(icon, tint = ink)
            Text(text, style = Type.label.copy(color = ink), textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/**
 * Buttons side by side that share the row's room (each with Modifier.weight(1f)). At a large text size each takes its own
 * full row, so no word breaks inside itself.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
        verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        maxItemsInEachRow = if (largeText()) 1 else Int.MAX_VALUE,
        content = content,
    )
}

/** Large text (the phone's font size 1.3 or more): parts that sit side by side stack instead. */
@Composable
fun largeText(): Boolean = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f

/**
 * A short code or number that must stay whole (a ticket number): when its longest word is wider than the room, the size
 * shrinks until it fits.
 */
@Composable
fun FitText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val longest = text.split(' ').maxByOrNull { it.length }.orEmpty()
        val wide = measurer.measure(longest, style, softWrap = false, maxLines = 1).size.width
        val room = constraints.maxWidth
        val shrink = if (wide > room && wide > 0) room.toFloat() / wide * 0.98f else 1f
        Text(text, style = if (shrink < 1f) style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink) else style)
    }
}

/** A link in thread blue, still 48 dp tall to touch. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tag: String = text) {
    Box(
        modifier
            .testTag("btn:$tag")
            .heightIn(min = Tokens.touch)
            .widthIn(min = Tokens.touch)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Tokens.inner, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = Type.label.copy(color = Tokens.thread, textDecoration = TextDecoration.Underline))
    }
}

/** A choice chip: tape yellow when chosen. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tag: String = text) {
    Box(
        modifier
            .testTag("chip:$tag")
            .semantics { contentDescription = if (selected) "$text, chosen" else text }
            .heightIn(min = Tokens.touch)
            .widthIn(min = Tokens.touch)
            .background(if (selected) Tokens.tape else Tokens.card, RoundedCornerShape(percent = 50))
            .border(Tokens.outline, Tokens.ink, RoundedCornerShape(percent = 50))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = Tokens.gap, vertical = Tokens.inner),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.chip.copy(color = if (selected) Tokens.onTape else Tokens.ink), textAlign = TextAlign.Center)
    }
}

enum class AnswerSide { DEVICE, CLOUD, MANUAL, UNKNOWN }

/** "On this device" (leaf green) or "In the cloud" (thread blue). Set only from the SDK's response. */
@Composable
fun SourceChip(side: AnswerSide, modifier: Modifier = Modifier) {
    val (fg, bg, key) = when (side) {
        AnswerSide.DEVICE -> Triple(Tokens.leaf, Tokens.leafSoft, "chip.source.device")
        AnswerSide.CLOUD -> Triple(Tokens.thread, Tokens.threadSoft, "chip.source.cloud")
        AnswerSide.MANUAL -> Triple(Tokens.ink, Tokens.paper, "chip.source.manual")
        AnswerSide.UNKNOWN -> Triple(Tokens.ink, Tokens.paper, "chip.source.unknown") // R40: never cloud or device
    }
    val icon = when (side) { AnswerSide.DEVICE -> "mobile"; AnswerSide.CLOUD -> "cloud"; else -> null }
    val pill = RoundedCornerShape(percent = 50)
    Row(
        modifier
            .background(bg, pill)
            .then(if (bg == Tokens.paper) Modifier.border(Tokens.rule, Tokens.inkSoft, pill) else Modifier)
            .padding(start = if (icon != null) Tokens.inner else Tokens.gap, end = Tokens.gap, top = Tokens.small, bottom = Tokens.small)
            .testTag("source:${side.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.small),
    ) {
        if (icon != null) AppIcon(icon, tint = fg, size = Type.iconSizeChip)
        Text(S(key), style = Type.chip.copy(color = fg))
    }
}

/** A pin drawn as a pin: a round head and a point. Red must be answered; blue is a notice. */
@Composable
fun PinMark(red: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val color = if (red) Tokens.pinRed else Tokens.thread
    Canvas(modifier.size(size).semantics { contentDescription = if (red) "red pin" else "blue pin" }) {
        val w = this.size.width
        val head = w * 0.28f
        val c = Offset(w * 0.62f, w * 0.34f)
        drawLine(Tokens.ink, start = Offset(w * 0.18f, w * 0.88f), end = c, strokeWidth = w * 0.08f)
        drawCircle(color, radius = head, center = c)
        drawCircle(Color.White.copy(alpha = 0.55f), radius = head * 0.3f, center = Offset(c.x - head * 0.35f, c.y - head * 0.35f))
    }
}

/** The ruler strip under the top bar: a tick every 8 dp, a longer one each fifth, a number each tenth. */
@Composable
fun RulerStrip(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(14.dp).background(Tokens.tape)) {
        val step = 8.dp.toPx()
        var i = 0
        var x = 0f
        while (x < size.width) {
            val h = when {
                i % 10 == 0 -> size.height
                i % 5 == 0 -> size.height * 0.6f
                else -> size.height * 0.35f
            }
            drawLine(Tokens.ink, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
            x += step
            i++
        }
    }
}

/** A tag under the title (sync state or model state): quiet with a 1.5 dp ring, or filled blue (cloud) or green (device). */
@Composable
fun BarChip(text: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier, tag: String, tone: Color = Tokens.inkSoft, icon: String? = null) {
    var m = modifier.testTag(tag).heightIn(min = Tokens.touch)
    if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
    val pill = RoundedCornerShape(percent = 50)
    val fill = when (tone) {
        Tokens.thread -> Tokens.threadSoft
        Tokens.leaf -> Tokens.leafSoft
        else -> Tokens.card
    }
    val quiet = fill == Tokens.card
    Box(m, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .background(fill, pill)
                .then(if (quiet) Modifier.border(Tokens.rule, Tokens.inkSoft, pill) else Modifier)
                .padding(start = if (icon != null) Tokens.inner else Tokens.gap, end = Tokens.gap, top = Tokens.tight, bottom = Tokens.tight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.small),
        ) {
            if (icon != null) AppIcon(icon, tint = if (quiet) Tokens.ink else tone, size = Type.iconSizeChip)
            Text(text, style = Type.chip.copy(color = if (quiet) Tokens.ink else tone))
        }
    }
}

/** A white card with an ink edge. */
@Composable
fun PaperCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, tag: String? = null, onLongClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier
    if (tag != null) m = m.testTag(tag)
    m = m.fillMaxWidth()
        .background(Tokens.card, shape)
        .border(Tokens.hair, Tokens.lineSoft, shape)
    if (onClick != null) m = m.heightIn(min = Tokens.touch).let {
        if (onLongClick == null) it.clickable(role = Role.Button, onClick = onClick)
        else it.combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
    }
    Column(m.padding(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.inner), content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Type.heading, modifier = modifier.padding(top = 4.dp))
}

/** A text field in the shop's colours. [error] shows under it in pin red. */
@Composable
fun InkField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    helper: String? = null,
    error: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    style: TextStyle = Type.body,
    tag: String = label,
    prefix: String? = null,
) {
    Column(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            prefix = prefix?.let { { Text(it, style = style) } },
            label = { Text(label, style = Type.small) },
            placeholder = hint?.let { { Text(it, style = style.copy(color = Tokens.inkSoft)) } },
            singleLine = singleLine,
            minLines = minLines,
            isError = error != null,
            textStyle = style,
            keyboardOptions = keyboard,
            colors = inkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("field:$tag"),
        )
        val below = error ?: helper
        if (below != null) InkFieldMessage(below, error != null)
    }
}

@Composable
fun NoteInkField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, label: String, hint: String, error: String?) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label, style = Type.small) },
            placeholder = { Text(hint, style = Type.body.copy(color = Tokens.inkSoft)) },
            minLines = 6,
            isError = error != null,
            textStyle = Type.body,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = inkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("field:note"),
        )
        if (error != null) InkFieldMessage(error, true)
    }
}

@Composable
private fun InkFieldMessage(text: String, error: Boolean) {
    Text(text, style = Type.small.copy(color = if (error) Tokens.pinRed else Tokens.inkSoft), modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}

@Composable
private fun inkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Tokens.ink,
    unfocusedBorderColor = Tokens.ink.copy(alpha = 0.5f),
    errorBorderColor = Tokens.pinRed,
    focusedContainerColor = Tokens.card,
    unfocusedContainerColor = Tokens.card,
    cursorColor = Tokens.ink,
    focusedLabelColor = Tokens.ink,
    unfocusedLabelColor = Tokens.inkSoft,
)

/** A row with a label and a switch. The whole row is the touch target. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, note: String? = null) {
    Row(
        modifier
            .testTag("switch:$label")
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            // A toggle, so TalkBack hears on or off, not only a button.
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) { onChange(it) }
            .padding(horizontal = Tokens.inner, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.body.copy(color = if (enabled) Tokens.ink else Tokens.inkSoft))
            if (note != null) Text(note, style = Type.small)
        }
        Spacer(Modifier.width(Tokens.gap))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Tokens.ink,
                checkedTrackColor = Tokens.tape,
                checkedBorderColor = Tokens.ink,
                uncheckedThumbColor = Tokens.ink,
                uncheckedTrackColor = Tokens.card,
                uncheckedBorderColor = Tokens.ink,
            ),
        )
    }
}

/** A row that opens something: the label, an optional value, and the whole row to touch. */
@Composable
fun NavRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, enabled: Boolean = true) {
    Row(
        modifier
            .testTag("row:$label")
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Tokens.inner, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body.copy(color = if (enabled) Tokens.ink else Tokens.inkSoft), modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = Type.small, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = Tokens.gap))
        Text("›", style = Type.heading.copy(color = Tokens.inkSoft), modifier = Modifier.padding(start = Tokens.inner))
    }
}

/** A Yes / No question. */
@Composable
fun AskDialog(text: String, onYes: () -> Unit, onNo: () -> Unit, yes: String = S("common.yes"), no: String = S("common.no"), title: String? = null) {
    ThemedDialog(
        onDismissRequest = onNo,
        containerColor = Tokens.paper,
        title = title?.let { { Text(it, style = Type.heading) } },
        text = { Text(text, style = Type.body) },
        confirmButton = { TapeButton(yes, onYes, tag = "dialog:yes") },
        dismissButton = { PaperButton(no, onNo, tag = "dialog:no") },
    )
}

/** A full width band (for "Out of date" and other ticket wide states). */
@Composable
fun Band(text: String, modifier: Modifier = Modifier, red: Boolean = true, content: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .background(if (red) Tokens.pinRedSoft else Tokens.threadSoft, shape)
            .border(1.5.dp, if (red) Tokens.pinRed else Tokens.thread, shape)
            .padding(12.dp)
            .testTag("band"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
    ) {
        Text(text, style = Type.bodyStrong.copy(color = if (red) Tokens.pinRed else Tokens.thread), modifier = Modifier.weight(1f))
        content()
    }
}

/** The empty state: a drawing slot, one line, and an optional action. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp).testTag("empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Tokens.gap),
    ) {
        EmptyTicketDrawing()
        Text(text, style = Type.body, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun EmptyTicketDrawing(modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 96.dp, height = 120.dp)) {
        val w = size.width
        val h = size.height
        val notch = w * 0.12f
        val p = Path().apply {
            moveTo(0f, 0f)
            lineTo(w / 2 - notch, 0f)
            arcTo(androidx.compose.ui.geometry.Rect(w / 2 - notch, -notch, w / 2 + notch, notch), 180f, -180f, false)
            lineTo(w, 0f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(p, Tokens.card)
        drawPath(p, Tokens.ink, style = Stroke(width = 2.dp.toPx()))
        for (k in 1..3) {
            val y = h * (0.3f + 0.18f * k)
            drawLine(Tokens.ink.copy(alpha = 0.4f), Offset(w * 0.18f, y), Offset(w * (0.82f - 0.12f * (k % 2)), y), strokeWidth = 2.dp.toPx())
        }
    }
}

/** The standard padding of a screen: 16 dp from every edge. */
val ScreenPadding = PaddingValues(horizontal = Tokens.edge, vertical = Tokens.gap)

