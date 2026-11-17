package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Fitting
import com.midknightltd.chalkticket.logic.FittingReview
import com.midknightltd.chalkticket.logic.FittingStatus
import com.midknightltd.chalkticket.logic.Line
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The records of shared/schemas, as the app keeps them. Optional fields are left out, never null, when written. */

@Serializable
data class Shop(
    val schemaVersion: Int = 1,
    val shopId: String,
    val shopName: String = "",
    val unit: String = "cm",
    val currency: String = "USD",
    val taxPct: Double = 0.0,
    val rushPct: Double = 0.0,
    val deviceOnly: Boolean = false,
    val secondReader: Boolean = true,
    val shareUsage: Boolean = true,
    val printName: Boolean = false,
    val deleting: Boolean = false,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class CutChoice(val key: String, val choice: String, val nm: Long, val instructionDigest: String)

@Serializable
data class TicketAllowance(val part: String, val side: String, val amount: Double, val unit: String)

@Serializable
data class Ticket(
    val schemaVersion: Int = 1,
    val id: String,
    val number: String,
    val garment: String,
    val label: String = "",
    val dueDate: String,
    val rush: Boolean = false,
    val state: String = "draft",
    val fittingCount: Int = 0,
    val currentVersion: Int = 0,
    val approvedFittingSeq: Int = 0,
    val stale: Boolean = false,
    val openPins: Int = 0,
    val remarks: List<String> = emptyList(),
    val allowances: List<TicketAllowance> = emptyList(),
    val cutChoices: List<CutChoice> = emptyList(),
    val paidMinor: Long? = null,
    val pickedUpAt: String? = null,
    val customerRef: String? = null,
    val previousTicketId: String? = null,
    val workVersionId: String? = null,
    val currentVersionId: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val createdOn: String = "android",
)

@Serializable
data class DroppedAnswer(val reason: String, val quote: String)

@Serializable
data class StoredFitting(
    val schemaVersion: Int = 1,
    val id: String,
    val ticketId: String,
    val seq: Int,
    val basedOn: String? = null,
    val mergedFrom: List<String>? = null,
    val noteText: String = "",
    val readBy: String = "none",
    val readAt: String? = null,
    val status: String = "draft",
    val lines: List<Line> = emptyList(),
    val remarks: List<String> = emptyList(),
    val dropped: List<DroppedAnswer> = emptyList(),
    val removedKeys: List<String> = emptyList(),
    val asymOk: List<String> = emptyList(),
    val secondReader: JsonObject? = null,
    val review: FittingReview? = null,
    val createdOn: String = "android",
    val confirmedAt: String? = null,
    val createdAt: String,
    val updatedAt: String,
) {
    val confirmed: Boolean get() = status == "confirmed"

    /** The shape the shared logic reads. */
    fun logic(): Fitting = Fitting(
        id = id,
        seq = seq,
        status = if (confirmed) FittingStatus.confirmed else FittingStatus.draft,
        noteText = noteText,
        lines = lines,
        remarks = remarks,
        removedKeys = removedKeys,
        asymOk = asymOk,
        review = review,
    )
}

@Serializable
data class SnapshotTicket(val number: String, val garment: String, val label: String, val dueDate: String, val rush: Boolean = false, val shopName: String = "")

@Serializable
data class VersionLine(
    val key: String,
    val sentence: String,
    val part: String,
    val side: String,
    val op: String,
    val kind: String = "change",
    val nm: Long? = null,
    /** Only "cm" or "in"; left out when the line has no amount. */
    val unit: String? = null,
    val approx: Boolean? = null,
    val cut: String = "na",
    val priceMinor: Long = 0,
    val remark: String? = null,
    val extent: String? = null,
    val measurementScope: String? = null,
)

@Serializable
data class Version(
    val schemaVersion: Int = 1,
    val id: String,
    val ticketId: String,
    val n: Int,
    val fittingId: String,
    val basedOnVersion: String? = null,
    val fittingSeq: Int,
    val lines: List<VersionLine>,
    val remarks: List<String> = emptyList(),
    val currency: String,
    val taxPct: Double,
    val rushPct: Double,
    val subtotalMinor: Long,
    val rushMinor: Long,
    val taxMinor: Long,
    val totalMinor: Long,
    val customerAgreedAt: String? = null,
    val secondReader: String = "off",
    val code: String,
    val ticketSnapshot: SnapshotTicket,
    val approvalDigest: String,
    val approvedAt: String,
    val approvedOn: String = "android",
)

@Serializable
data class PriceRowRec(
    val schemaVersion: Int = 1,
    val id: String,
    val label: String,
    val garment: String = "any",
    val part: String = "any",
    val op: String,
    val priceMinor: Long,
    val currency: String,
    val chargeScope: String = "both",
    val quote: String? = null,
    val importId: String? = null,
    val origin: String = "manual",
    val createdAt: String,
    val updatedAt: String,
)

/** Kept only on this device. Never in the account, never sent to a model. */
@Serializable
data class Customer(
    val id: String,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

/** The last text shown on the "What goes up" sheet, for the read only form in Settings. */
@Serializable
data class SentRecord(val feature: String, val text: String, val bytes: Int, val at: String)
