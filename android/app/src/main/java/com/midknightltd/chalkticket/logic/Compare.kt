package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class DiffKind { extra, missing, meaning, incomplete, amount, unit }

data class Diff(
    val id: String,
    val kind: DiffKind,
    val key: String,
    val quote: String,
    val aLineId: String?,
    val bLineId: String?,
    val candidate: Line? = null,
    val kept: Boolean = false,
)

data class CompareResult(val status: String, val diffs: List<Diff>)

/**
 * Second reader compare (spec 16.A3).
 * A is the first reading, B the second reader's.
 * Compared per expanded key on operation, signed amount, unit, basis, extent, measurement scope and presence of an amount.
 */
object Compare {
    private val ops get() = Shared.json("rules/ops.json")

    private fun needsAmount(op: Op): Boolean =
        ops.getValue("ops").jsonObject[op.name]?.jsonObject?.get("needsAmount")?.jsonPrimitive?.boolean ?: false

    private fun norm(s: String?): String = (s ?: "").trim().lowercase()

    private fun hasAmount(l: Line): Boolean = l.amount != null && l.unit != LineUnit.none

    private fun classify(a: Line, b: Line): DiffKind? {
        if (a.op != b.op) return DiffKind.meaning
        if (StateLogic.effectiveBasis(a.basis, a.basisResolved) != StateLogic.effectiveBasis(b.basis, b.basisResolved)) return DiffKind.meaning
        if (norm(a.extent) != norm(b.extent) || norm(a.measurementScope?.name) != norm(b.measurementScope?.name)) return DiffKind.meaning
        val needs = needsAmount(a.op) && StateLogic.effectiveBasis(a.basis, a.basisResolved) != Basis.same_as_before
        val ha = hasAmount(a)
        val hb = hasAmount(b)
        if (!ha || !hb) return if (needs || ha != hb) DiffKind.incomplete else null
        if (a.nm == b.nm) return null
        return if (a.amount == b.amount && a.unit != b.unit) DiffKind.unit else DiffKind.amount
    }

    private fun keysOf(l: Line): List<String> =
        StateLogic.keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)

    private fun keyMap(lines: List<Line>): Map<String, Line> {
        val m = mutableMapOf<String, Line>()
        for (l in lines) {
            for (k in keysOf(l)) {
                if (!m.containsKey(k)) m[k] = l
            }
        }
        return m
    }

    private fun partner(key: String, other: Map<String, Line>, used: Set<String>): String? {
        val parsed = StateLogic.parseKey(key)
        val measured = listOf("LENGTH", "WIDTH", "TAPER")
        for (k in other.keys) {
            if (used.contains(k)) continue
            val o = StateLogic.parseKey(k)
            if (o.part != parsed.part || o.side != parsed.side) continue
            if ((parsed.tail == "finished" && measured.contains(o.tail)) || (o.tail == "finished" && measured.contains(parsed.tail))) return k
        }
        return null
    }

    fun compareReadings(a: List<Line>, b: List<Line>?, newId: () -> String): CompareResult {
        if (b == null) return CompareResult(status = "failed", diffs = emptyList())
        val mapA = keyMap(a.filter { it.status != LineStatus.rejected })
        val mapB = keyMap(b.filter { it.status != LineStatus.rejected })
        val out = mutableListOf<Diff>()
        val seen = mutableSetOf<String>()
        val usedB = mutableSetOf<String>()
        val usedA = mutableSetOf<String>()

        fun push(kind: DiffKind, key: String, la: Line?, lb: Line?) {
            val sig = "${kind.name}|${la?.id ?: ""}|${lb?.id ?: ""}"
            if (seen.contains(sig)) return
            seen.add(sig)
            out.add(
                Diff(
                    id = newId(),
                    kind = kind,
                    key = key,
                    quote = (lb ?: la)!!.quote,
                    aLineId = la?.id,
                    bLineId = lb?.id,
                    candidate = lb,
                    kept = false,
                )
            )
        }

        for ((k, la) in mapA) {
            val lb = mapB[k]
            if (lb != null) {
                usedA.add(k)
                usedB.add(k)
                val kind = classify(la, lb)
                if (kind != null) push(kind, k, la, lb)
                continue
            }
            val p = partner(k, mapB, usedB)
            usedA.add(k)
            if (p != null) {
                usedB.add(p)
                push(DiffKind.meaning, k, la, mapB[p]!!)
            } else {
                push(DiffKind.missing, k, la, null)
            }
        }

        for ((k, lb) in mapB) {
            if (usedB.contains(k)) continue
            usedB.add(k)
            push(DiffKind.extra, k, null, lb)
        }

        return CompareResult(
            status = if (out.isNotEmpty()) "differs" else "agreed",
            diffs = out,
        )
    }

    fun keepDiff(diffs: List<Diff>, id: String): List<Diff> =
        diffs.map { if (it.id == id) it.copy(kept = true) else it }

    fun allKept(diffs: List<Diff>): Boolean =
        diffs.all { it.kept }
}

fun compareReadings(a: List<Line>, b: List<Line>?, newId: () -> String): CompareResult =
    Compare.compareReadings(a, b, newId)

fun keepDiff(diffs: List<Diff>, id: String): List<Diff> =
    Compare.keepDiff(diffs, id)

fun allKept(diffs: List<Diff>): Boolean =
    Compare.allKept(diffs)
