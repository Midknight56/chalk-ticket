package com.midknightltd.chalkticket.ui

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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val shape = RoundedCornerShape(Tokens.corner)

/** The main button: tape yellow, ink outline, and a dashed stitch line 4 dp inside the edge. */
@Composable
fun TapeButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tag: String = text) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        !enabled -> Tokens.paper
        pressed -> Tokens.tapePressed
        else -> Tokens.tape
    }
    val ink = if (enabled) Tokens.ink else Tokens.inkFaint
    Box(
        modifier
            .testTag("btn:$tag")
            .heightIn(min = Tokens.touch)
            .widthIn(min = Tokens.touch)
            .background(fill, shape)
            .border(Tokens.outline, ink, shape)
            .drawBehind {
                val inset = 4.dp.toPx()
                drawRoundRect(
                    color = ink,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label.copy(color = ink), textAlign = TextAlign.Center)
    }
}

/** The quiet button: paper fill and an ink outline. */
@Composable
fun PaperButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, tag: String = text) {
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
            .border(1.5.dp, ink, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label.copy(color = ink), textAlign = TextAlign.Center)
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
        Text(text, style = Type.label.copy(color = Tokens.thread))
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
            .background(if (selected) Tokens.tape else Tokens.card, RoundedCornerShape(24.dp))
            .border(1.5.dp, Tokens.ink, RoundedCornerShape(24.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label, textAlign = TextAlign.Center)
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
    Box(
        modifier
            .background(bg, RoundedCornerShape(6.dp))
            .border(1.dp, fg, RoundedCornerShape(6.dp))
            .padding(horizontal = Tokens.inner, vertical = 4.dp)
            .testTag("source:${side.name.lowercase()}"),
    ) {
        Text(S(key), style = Type.small.copy(color = fg, fontSize = 12.sp))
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

/** A small chip in the top bar (sync state or model state). */
@Composable
fun BarChip(text: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier, tag: String, tone: Color = Tokens.ink) {
    var m = modifier.testTag(tag).heightIn(min = Tokens.touch)
    if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
    Box(m, contentAlignment = Alignment.Center) {
        Box(
            Modifier.background(Tokens.card, RoundedCornerShape(18.dp)).border(1.dp, tone, RoundedCornerShape(18.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = Type.small.copy(color = tone, fontSize = 12.sp), textAlign = TextAlign.Center)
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
        .border(1.dp, Tokens.ink.copy(alpha = 0.35f), shape)
    if (onClick != null) m = m.heightIn(min = Tokens.touch).let {
        if (onLongClick == null) it.clickable(role = Role.Button, onClick = onClick)
        else it.combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
    }
    Column(m.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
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
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Tokens.ink,
                unfocusedBorderColor = Tokens.ink.copy(alpha = 0.5f),
                errorBorderColor = Tokens.pinRed,
                focusedContainerColor = Tokens.card,
                unfocusedContainerColor = Tokens.card,
                cursorColor = Tokens.ink,
                focusedLabelColor = Tokens.ink,
                unfocusedLabelColor = Tokens.inkSoft,
            ),
            modifier = Modifier.fillMaxWidth().testTag("field:$tag"),
        )
        val below = error ?: helper
        if (below != null) {
            Text(below, style = Type.small.copy(color = if (error != null) Tokens.pinRed else Tokens.inkSoft), modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }
    }
}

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
    AlertDialog(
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

