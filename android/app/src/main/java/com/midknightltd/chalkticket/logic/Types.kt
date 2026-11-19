package com.midknightltd.chalkticket.logic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Part {
    waist, seat, hip, thigh, knee, leg_hem, rise, sleeve_hem, sleeve_width,
    shoulder, chest, back, side_seam, collar, cuff, hem, bust, strap, zipper,
    lining, button, pocket, other;

    companion object {
        fun fromString(s: String): Part = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: other
    }
}

@Serializable
enum class Op {
    shorten, lengthen, take_in, let_out, taper, replace, repair, move, add, remove, cancel, other;

    companion object {
        fun fromString(s: String): Op = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: other
    }
}

@Serializable
enum class Garment {
    trousers, jeans, skirt, dress, jacket, coat, shirt, other;

    companion object {
        fun fromString(s: String): Garment = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: other
    }
}

@Serializable
enum class Side {
    left, right, both, none;

    companion object {
        fun fromString(s: String): Side = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: none
    }
}

@Serializable
enum class KeySide {
    left, right, none;

    companion object {
        fun fromString(s: String): KeySide = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: none
    }
}

@Serializable
enum class LineUnit {
    @SerialName("cm") cm,
    @SerialName("in") `in`,
    @SerialName("none") none;

    companion object {
        fun fromString(s: String): LineUnit = when (s.trim().lowercase()) {
            "cm" -> cm
            "in" -> `in`
            else -> none
        }
    }
}

@Serializable
enum class Basis {
    total, additional, finished, same_as_before, unstated;

    companion object {
        fun fromString(s: String): Basis = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: unstated
    }
}

@Serializable
enum class Family { LENGTH, WIDTH, TAPER, JOB, NONE }

@Serializable
enum class Scope { total_reduction, each_seam, each_side }

@Serializable
enum class LineStatus { proposed, confirmed, edited, rejected }

@Serializable
/** unknown: the SDK reply named no side (R40); set on web and iPhone, read here when such a record syncs down. */
enum class LineOrigin { device, cloud, manual, unknown }

@Serializable
enum class ClauseDecision { pending, work_shown, remark }

@Serializable
enum class FittingStatus { draft, confirmed }

@Serializable
data class Line(
    val id: String,
    val part: Part,
    val op: Op,
    val side: Side,
    val amount: Double? = null,
    val inputText: String? = null,
    val valueConfirmed: Boolean? = null,
    val nm: Long? = null,
    val unit: LineUnit = LineUnit.none,
    val basis: Basis = Basis.unstated,
    val basisResolved: Basis? = null,
    val quote: String = "",
    val quoteStart: Int = 0,
    val quoteEnd: Int = 0,
    val remark: String? = null,
    val unitConfirmed: Boolean? = null,
    val rangeConfirmed: Boolean? = null,
    val partConfirmed: Boolean? = null,
    val meaningConfirmed: Boolean? = null,
    val allowanceNoticeOk: Boolean? = null,
    val cancelTargets: List<String>? = null,
    val extent: String? = null,
    val measurementScope: Scope? = null,
    val sourceClauseIds: List<String>? = null,
    val status: LineStatus = LineStatus.proposed,
    val origin: LineOrigin = LineOrigin.device,
)

@Serializable
data class Clause(val id: String, val start: Int, val end: Int)

@Serializable
data class ClauseReview(
    val id: String,
    val start: Int,
    val end: Int,
    val decision: ClauseDecision,
    val lineIds: List<String> = emptyList(),
)

@Serializable
data class FittingReview(
    val noteDigest: String,
    val clauses: List<ClauseReview> = emptyList(),
)

@Serializable
data class Fitting(
    val id: String,
    val seq: Int,
    val status: FittingStatus,
    val noteText: String = "",
    val lines: List<Line> = emptyList(),
    val remarks: List<String> = emptyList(),
    val removedKeys: List<String> = emptyList(),
    val asymOk: List<String> = emptyList(),
    val review: FittingReview? = null,
)

@Serializable
data class Allowance(val part: Part, val side: KeySide, val amount: Double, val unit: LengthUnit)
