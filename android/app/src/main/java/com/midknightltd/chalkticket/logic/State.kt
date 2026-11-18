package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

enum class EntryKind { change, finished, job }

data class Entry(
    val key: String,
    val part: Part,
    val side: KeySide,
    val family: Family,
    val op: Op,
    val kind: EntryKind,
    val signedNm: Long? = null,
    val inputAmount: Double? = null,
    val inputUnit: LineUnit,
    val mixed: Boolean? = null,
    val sourceFittingId: String,
    val sourceLineId: String,
    val remark: String? = null,
    val extent: String? = null,
    val measurementScope: Scope? = null,
)

data class StateLine(
    val part: Part,
    val side: Side,
    val op: Op,
    val kind: EntryKind,
    val nm: Long? = null,
    val unit: LineUnit,
    val text: String? = null,
    val approx: Boolean? = null,
    val keys: List<String> = emptyList(),
    val sourceLineIds: List<String> = emptyList(),
    val remark: String? = null,
    val extent: String? = null,
    val measurementScope: Scope? = null,
)

data class StateIssue(val rule: String = "R26", val key: String, val lineId: String)

data class State(
    val entries: Map<String, Entry>,
    val lines: List<StateLine>,
    val issues: List<StateIssue>,
)

data class StateOptions(val shopUnit: LengthUnit, val uptoSeq: Int? = null)

data class ParsedKey(val part: Part, val side: KeySide, val tail: String)

/** The current state of a ticket (spec 6e with 16.A2). Code works it out from the confirmed fittings in seq order. */
object StateLogic {
    private val ops get() = Shared.json("rules/ops.json")
    private val parts get() = Shared.json("rules/parts.json")
    private val limits get() = Shared.json("rules/limits.json")
    private val enums get() = Shared.json("rules/enums.json")

    fun familyOf(op: Op): Family {
        val o = ops.getValue("ops").jsonObject[op.name]?.jsonObject ?: return Family.NONE
        val famStr = o.getValue("family").jsonPrimitive.content
        return Family.valueOf(famStr)
    }

    fun signOf(op: Op): Int {
        val o = ops.getValue("ops").jsonObject[op.name]?.jsonObject ?: return 0
        return o.getValue("sign").jsonPrimitive.content.toInt()
    }

    fun sidedOf(part: Part): String {
        val p = parts.getValue("parts").jsonObject[part.name]?.jsonObject ?: return "may"
        return p["sided"]?.jsonPrimitive?.content ?: "may"
    }

    fun isMeasured(f: Family): Boolean = f == Family.LENGTH || f == Family.WIDTH || f == Family.TAPER

    fun sidesOf(part: Part, side: Side): List<KeySide> {
        val sided = sidedOf(part)
        if (side == Side.both) return if (sided == "never") listOf(KeySide.none) else listOf(KeySide.left, KeySide.right)
        if (sided == "never") return listOf(KeySide.none)
        return when (side) {
            Side.left -> listOf(KeySide.left)
            Side.right -> listOf(KeySide.right)
            Side.none -> listOf(KeySide.none)
            Side.both -> listOf(KeySide.left, KeySide.right)
        }
    }

    fun effectiveBasis(basis: Basis, basisResolved: Basis? = null): Basis {
        val b = basisResolved ?: basis
        return if (b == Basis.unstated) Basis.total else b
    }

    fun keysOf(part: Part, side: Side, op: Op, basis: Basis, basisResolved: Basis? = null): List<String> {
        val fam = familyOf(op)
        if (fam == Family.NONE) return emptyList()
        val effBasis = effectiveBasis(basis, basisResolved)
        val tail = if (effBasis == Basis.finished) "finished" else if (fam == Family.JOB) op.name else fam.name
        return sidesOf(part, side).map { s -> "${part.name}|${s.name}|$tail" }
    }

    fun parseKey(key: String): ParsedKey {
        val split = key.split('|')
        return ParsedKey(Part.fromString(split[0]), KeySide.fromString(split[1]), split[2])
    }

    fun opFor(fam: Family, signed: Long): Op = when (fam) {
        Family.LENGTH -> if (signed < 0) Op.shorten else Op.lengthen
        Family.WIDTH -> if (signed < 0) Op.take_in else Op.let_out
        else -> Op.taper
    }

    private fun live(l: Line): Boolean = l.status == LineStatus.confirmed || l.status == LineStatus.edited

    fun applyFitting(
        entries: MutableMap<String, Entry>,
        f: Fitting,
        shopUnit: LengthUnit,
        issues: MutableList<StateIssue>,
        lineFilter: (Line) -> Boolean = ::live,
    ) {
        for (k in f.removedKeys) entries.remove(k)
        val maxNm = limits.getValue("maxNm").jsonPrimitive.long
        for (l in f.lines) {
            if (!lineFilter(l) || l.op == Op.cancel) continue
            val fam = familyOf(l.op)
            val basis = effectiveBasis(l.basis, l.basisResolved)
            if (basis == Basis.same_as_before) continue
            val unit = l.unit
            for (key in keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)) {
                val parsed = parseKey(key)
                val base = Entry(
                    key = key,
                    part = l.part,
                    side = parsed.side,
                    family = fam,
                    op = l.op,
                    kind = EntryKind.change,
                    sourceFittingId = f.id,
                    sourceLineId = l.id,
                    inputUnit = unit,
                    remark = l.remark,
                    extent = l.extent,
                    measurementScope = l.measurementScope,
                )
                if (basis == Basis.finished) {
                    if (l.nm == null) continue
                    entries[key] = base.copy(
                        kind = EntryKind.finished,
                        signedNm = l.nm,
                        inputAmount = l.amount,
                        inputUnit = unit,
                    )
                    continue
                }
                if (fam == Family.JOB) {
                    entries[key] = base.copy(
                        kind = EntryKind.job,
                        inputUnit = unit,
                        signedNm = l.nm,
                        inputAmount = l.amount,
                    )
                    continue
                }
                if (l.nm == null || unit == LineUnit.none) continue
                val delta = signOf(l.op).toLong() * l.nm
                val old = entries[key]
                if (basis == Basis.additional && old != null && old.signedNm != null) {
                    val sum = old.signedNm + delta
                    val sameUnit = old.inputUnit == unit && old.mixed != true
                    val shopLineUnit = if (shopUnit == LengthUnit.CM) LineUnit.cm else LineUnit.`in`
                    entries[key] = base.copy(
                        kind = EntryKind.change,
                        signedNm = sum,
                        inputUnit = if (sameUnit) unit else shopLineUnit,
                        mixed = if (sameUnit) null else true,
                        op = opFor(fam, sum),
                    )
                } else {
                    entries[key] = base.copy(
                        kind = EntryKind.change,
                        signedNm = delta,
                        inputAmount = l.amount,
                        inputUnit = unit,
                    )
                }
                val e = entries[key]!!
                if (kotlin.math.abs(e.signedNm ?: 0L) > maxNm) {
                    issues.add(StateIssue("R26", key, l.id))
                }
            }
        }
        entries.entries.removeIf { (_, e) -> e.kind == EntryKind.change && e.signedNm == 0L }
    }

    fun entriesAfter(fittings: List<Fitting>, o: StateOptions, issues: MutableList<StateIssue> = mutableListOf()): MutableMap<String, Entry> {
        val entries = mutableMapOf<String, Entry>()
        val list = fittings
            .filter { it.status == FittingStatus.confirmed && (o.uptoSeq == null || it.seq <= o.uptoSeq) }
            .sortedBy { it.seq }
        for (f in list) applyFitting(entries, f, o.shopUnit, issues)
        return entries
    }

    fun kindKey(l: StateLine): String = when (l.kind) {
        EntryKind.finished -> "finished"
        EntryKind.job -> "JOB"
        EntryKind.change -> familyOf(l.op).name
    }

    fun linesOf(entries: Map<String, Entry>): List<StateLine> {
        val raw = entries.values.map { e ->
            val unit = e.inputUnit
            val op = if (e.kind == EntryKind.change) opFor(e.family, e.signedNm ?: 0L) else e.op
            var nm: Long? = null
            var text: String? = null
            var approx: Boolean? = null
            if (e.signedNm != null && unit != LineUnit.none) {
                val absNm = kotlin.math.abs(e.signedNm)
                val lengthUnit = if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                val s = Units.showNm(absNm, lengthUnit)
                nm = absNm
                text = s.text
                approx = s.approx
            }
            StateLine(
                part = e.part,
                side = Side.fromString(e.side.name),
                op = op,
                kind = e.kind,
                unit = unit,
                nm = nm,
                text = text,
                approx = approx,
                keys = listOf(e.key),
                sourceLineIds = listOf(e.sourceLineId),
                remark = e.remark,
                extent = e.extent,
                measurementScope = e.measurementScope,
            )
        }

        val out = mutableListOf<StateLine>()
        val used = mutableSetOf<StateLine>()
        for (l in raw) {
            if (l in used) continue
            if (l.side == Side.left) {
                val twin = raw.find { r ->
                    r !in used &&
                        r.side == Side.right &&
                        r.part == l.part &&
                        r.kind == l.kind &&
                        r.op == l.op &&
                        r.nm == l.nm &&
                        r.unit == l.unit &&
                        r.remark == l.remark &&
                        r.extent == l.extent &&
                        r.measurementScope == l.measurementScope &&
                        kindKey(r) == kindKey(l)
                }
                if (twin != null) {
                    used.add(twin)
                    out.add(
                        l.copy(
                            side = Side.both,
                            keys = l.keys + twin.keys,
                            sourceLineIds = l.sourceLineIds + twin.sourceLineIds,
                        )
                    )
                    used.add(l)
                    continue
                }
            }
            used.add(l)
            out.add(l)
        }

        val partsOrder = enums.getValue("PARTS").jsonArray.map { it.jsonPrimitive.content }
        val sideOrder = listOf(Side.left, Side.right, Side.both, Side.none)
        val kindOrder = listOf("LENGTH", "WIDTH", "TAPER", "finished", "JOB")

        out.sortWith { a, b ->
            val p = partsOrder.indexOf(a.part.name) - partsOrder.indexOf(b.part.name)
            if (p != 0) return@sortWith p
            val s = sideOrder.indexOf(a.side) - sideOrder.indexOf(b.side)
            if (s != 0) return@sortWith s
            kindOrder.indexOf(kindKey(a)) - kindOrder.indexOf(kindKey(b))
        }
        return out
    }

    fun computeState(fittings: List<Fitting>, o: StateOptions): State {
        val issues = mutableListOf<StateIssue>()
        val entries = entriesAfter(fittings, o, issues)
        return State(entries = entries, lines = linesOf(entries), issues = issues)
    }
}
