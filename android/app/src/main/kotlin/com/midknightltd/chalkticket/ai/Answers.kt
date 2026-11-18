package com.midknightltd.chalkticket.ai

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable

// The answer shapes the models fill. They match the wire files in shared/schemas/ai.

@Serializable
@Generable(description = "One alteration found in the note")
data class ReadLine(
    @Guide(description = "The part of the garment", enumValues = ["waist", "seat", "hip", "thigh", "knee", "leg_hem", "rise", "sleeve_hem", "sleeve_width", "shoulder", "chest", "back", "side_seam", "collar", "cuff", "hem", "bust", "strap", "zipper", "lining", "button", "pocket", "other"])
    val part: String,
    @Guide(description = "What to do", enumValues = ["shorten", "lengthen", "take_in", "let_out", "taper", "replace", "repair", "move", "add", "remove", "cancel", "other"])
    val op: String,
    @Guide(description = "The side, only if the quote says so", enumValues = ["left", "right", "both", "none"])
    val side: String,
    @Guide(description = "The number written in the quote")
    val amount: Double? = null,
    @Guide(description = "The unit written right after the number", enumValues = ["cm", "in", "none"])
    val unit: String,
    @Guide(description = "How the amount counts", enumValues = ["total", "additional", "finished", "same_as_before", "unstated"])
    val basis: String,
    @Guide(description = "The exact words from the note")
    val quote: String,
) {
    companion object
}

@Serializable
@Generable(description = "The alterations in one part of a fitting note")
data class ReadAnswer(
    @Guide(description = "One line per alteration", maxItems = 2)
    val lines: List<ReadLine>,
) {
    companion object
}

@Serializable
// No list limit in the model schema for the long lists: the server refuses a long nested limit ("too many states
// for serving"). Code keeps the cap: MAX_LINES and MAX_PRICE_ROWS below.
@Generable(description = "The alterations in a whole fitting note")
data class ReadWholeAnswer(
    @Guide(description = "One line per alteration")
    val lines: List<ReadLine>,
) {
    companion object
}

@Serializable
@Generable(description = "One row of a price list")
data class PriceLine(
    @Guide(description = "The job as written in the list")
    val label: String,
    @Guide(description = "The garment", enumValues = ["any", "trousers", "jeans", "skirt", "dress", "jacket", "coat", "shirt", "other"])
    val garment: String,
    @Guide(description = "The part", enumValues = ["any", "waist", "seat", "hip", "thigh", "knee", "leg_hem", "rise", "sleeve_hem", "sleeve_width", "shoulder", "chest", "back", "side_seam", "collar", "cuff", "hem", "bust", "strap", "zipper", "lining", "button", "pocket", "other"])
    val part: String,
    @Guide(description = "What to do", enumValues = ["shorten", "lengthen", "take_in", "let_out", "taper", "replace", "repair", "move", "add", "remove", "cancel", "other"])
    val op: String,
    @Guide(description = "The price as written, as a number")
    val price: Double,
    @Guide(description = "The exact line from the list")
    val quote: String,
) {
    companion object
}

@Serializable
@Generable(description = "The rows of a price list")
data class PricesAnswer(
    @Guide(description = "One row per priced job")
    val rows: List<PriceLine>,
) {
    companion object
}

@Serializable
@Generable(description = "Sentences in another language")
data class CopyAnswer(
    @Guide(description = "The sentences, same number and order", maxItems = 6)
    val sentences: List<String>,
) {
    companion object
}

const val MAX_LINES = 24
const val MAX_PRICE_ROWS = 60
