package com.midknightltd.chalkticket.logic

data class Linked(
    val id: String,
    val basedOn: String? = null,
    val mergedFrom: List<String> = emptyList(),
)

data class ForkResult(
    val forked: Boolean,
    val heads: List<String>,
    val branches: Map<String, List<String>>,
    val base: String?,
)

data class CutChoice(
    val key: String,
    val choice: String,
    val nm: Long,
    val instructionDigest: String,
)

data class FittingSeqStatus(
    val seq: Int,
    val status: FittingStatus,
) {
    constructor(seq: Int, status: String) : this(seq, FittingStatus.valueOf(status))
}

/**
 * Approval checks: R13 (stale), R14 (cut or turn up) and the fork check of 16.A9.
 * Parent links decide order. A device clock never picks the winning instruction.
 */
object Approve {
    fun findForks(records: List<Linked>): ForkResult {
        val byId = records.associateBy { it.id }
        val used = mutableSetOf<String>()
        for (r in records) {
            if (r.basedOn != null) used.add(r.basedOn)
            for (m in r.mergedFrom) used.add(m)
        }
        val heads = records.filter { it.id !in used }.map { it.id }
        val branches = mutableMapOf<String, List<String>>()
        for (h in heads) {
            val chain = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            var at: Linked? = byId[h]
            while (at != null && !seen.contains(at.id)) {
                seen.add(at.id)
                chain.add(at.id)
                at = at.basedOn?.let { byId[it] }
            }
            branches[h] = chain
        }
        var base: String? = null
        if (heads.size > 1) {
            val branchLists = heads.map { branches[it] ?: emptyList() }
            val first = branchLists.first()
            val rest = branchLists.drop(1)
            base = first.firstOrNull { id -> rest.all { it.contains(id) } }
        }
        return ForkResult(forked = heads.size > 1, heads = heads, branches = branches, base = base)
    }

    fun cutDigest(key: String, op: String, nm: Long): String =
        Digest.sha256Hex("$key|$op|$nm")

    fun cutsNeeded(stateLines: List<Line>, choices: List<CutChoice>): List<String> {
        val out = mutableListOf<String>()
        for (l in stateLines) {
            if (l.op != Op.shorten || StateLogic.effectiveBasis(l.basis, l.basisResolved) == Basis.finished || l.nm == null) continue
            for (k in StateLogic.keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)) {
                val ok = choices.any { c -> c.key == k && c.nm == l.nm && c.instructionDigest == cutDigest(k, l.op.name, l.nm) }
                if (!ok) out.add(k)
            }
        }
        return out
    }

    fun isStale(approvedFittingSeq: Int, fittings: List<FittingSeqStatus>): Boolean =
        approvedFittingSeq > 0 && fittings.any { it.status == FittingStatus.confirmed && it.seq > approvedFittingSeq }

    @JvmName("isStaleFittings")
    fun isStale(approvedFittingSeq: Int, fittings: List<Fitting>): Boolean =
        approvedFittingSeq > 0 && fittings.any { it.status == FittingStatus.confirmed && it.seq > approvedFittingSeq }
}

fun findForks(records: List<Linked>): ForkResult = Approve.findForks(records)
fun cutDigest(key: String, op: String, nm: Long): String = Approve.cutDigest(key, op, nm)
fun cutsNeeded(stateLines: List<Line>, choices: List<CutChoice>): List<String> = Approve.cutsNeeded(stateLines, choices)
fun isStale(approvedFittingSeq: Int, fittings: List<FittingSeqStatus>): Boolean = Approve.isStale(approvedFittingSeq, fittings)
