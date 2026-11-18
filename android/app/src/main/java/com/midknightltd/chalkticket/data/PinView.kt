package com.midknightltd.chalkticket.data

/** One pin as the review screen shows it: red must be answered, blue is a notice. */
data class PinView(
    val id: String,
    val rule: String,
    val lineId: String?,
    val red: Boolean,
    val text: String,
    val answers: List<PinAnswer>,
)

data class PinAnswer(val id: String, val label: String)
