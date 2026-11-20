package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The app's dialogs, sheets, menus and date picker. Material draws its own default box (a lilac grey, #ECE6F0) and
 * default text colours when none are given, and the app sets no Material colour scheme. Each one here draws on the
 * palette's paper with its ink, so it reads in every palette in rules/tokens.json. DialogContrastTest fails on a direct
 * Material dialog, sheet, menu or picker call anywhere else in ui/.
 */
@Composable
fun ThemedDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = Tokens.paper,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        containerColor = containerColor,
        titleContentColor = Tokens.ink,
        textContentColor = Tokens.ink,
        iconContentColor = Tokens.ink,
    )
}

@Composable
fun ThemedSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    containerColor: Color = Tokens.paper,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState, containerColor = containerColor, contentColor = Tokens.ink, content = content)
}

@Composable
fun ThemedMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, containerColor = Tokens.card, content = content)
}

/** Paper and ink for the date picker: days, weekdays, the year list and the selected day (tape, its own words). */
@Composable
fun themedDateColors(): DatePickerColors = DatePickerDefaults.colors(
    containerColor = Tokens.paper,
    titleContentColor = Tokens.ink,
    headlineContentColor = Tokens.ink,
    weekdayContentColor = Tokens.ink,
    subheadContentColor = Tokens.ink,
    navigationContentColor = Tokens.ink,
    yearContentColor = Tokens.ink,
    disabledYearContentColor = Tokens.inkSoft,
    currentYearContentColor = Tokens.ink,
    selectedYearContentColor = Tokens.onTape,
    selectedYearContainerColor = Tokens.tape,
    dayContentColor = Tokens.ink,
    disabledDayContentColor = Tokens.inkSoft,
    selectedDayContentColor = Tokens.onTape,
    selectedDayContainerColor = Tokens.tape,
    todayContentColor = Tokens.ink,
    todayDateBorderColor = Tokens.ink,
    dividerColor = Tokens.line,
)

@Composable
fun ThemedDateDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DatePickerDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton, dismissButton = dismissButton, colors = themedDateColors(), content = content)
}

@Composable
fun ThemedDatePicker(state: DatePickerState, modifier: Modifier = Modifier) {
    DatePicker(state = state, modifier = modifier, colors = themedDateColors())
}
