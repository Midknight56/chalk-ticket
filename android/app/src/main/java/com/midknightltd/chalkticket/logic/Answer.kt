package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class AnswerPin(
    val rule: String,
    val vars: Map<String, String> = emptyMap(),
    val lineId: String? = null,
    val clauseId: String? = null,
)

data class AnswerInput(
    val fitting: Fitting,
    val pin: AnswerPin,
    val answer: String,
    val clauses: List<Clause> = emptyList(),
    val newId: () -> String,
)

data class ClauseDecisionResult(
    val clauseId: String,
    val decision: String,
)

data class AnswerResult(
    val fitting: Fitting,
    val ui: String? = null,
    val clauseDecision: ClauseDecisionResult? = null,
)

/**
 * One tap on a pin answer: what each answer stores (spec 6f last column, 16.A2).
 * Pure: the input is never changed. Answers that need a screen return ui and leave the fitting as it was.
 */
object Answer {
    private val words get() = Shared.json("rules/words.json")

    private val SCOPES = mapOf(
        "total" to Scope.total_reduction,
        "each_seam" to Scope.each_seam,
        "each_side" to Scope.each_side,
    )
    private val MEASURED = listOf("LENGTH", "WIDTH", "TAPER")

    private fun nmFor(l: Line, unit: LengthUnit): Long? {
        val raw = l.inputText ?: (l.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "")
        val p = Units.parseAmountField(raw)
        return if (p is FieldResult.Ok) Units.nmOf(p.value, unit).nm else null
    }

    private fun nthIndex(text: String, part: String, n: Int): Int {
        var at = text.indexOf(part)
        var i = 0
        while (i < n && at >= 0) {
            at = text.indexOf(part, at + 1)
            i++
        }
        return at
    }

    fun applyAnswer(input: AnswerInput): AnswerResult {
        val pin = input.pin
        val answer = input.answer
        val lines = input.fitting.lines.toMutableList()
        val remarks = input.fitting.remarks.toMutableList()
        val removedKeys = input.fitting.removedKeys.toMutableList()
        val asymOk = input.fitting.asymOk.toMutableList()

        fun findLine(): Line? = pin.lineId?.let { id -> lines.find { it.id == id } }
        fun need(): Line = findLine() ?: throw IllegalArgumentException("${pin.rule} needs its line")

        fun updateLine(id: String, transform: (Line) -> Line) {
            val idx = lines.indexOfFirst { it.id == id }
            if (idx >= 0) {
                lines[idx] = transform(lines[idx])
            }
        }

        fun edit(transform: (Line) -> Line) {
            val l = need()
            updateLine(l.id) { transform(it).copy(status = LineStatus.edited) }
        }

        fun reject(id: String?) {
            if (id != null) {
                val idx = lines.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    lines[idx] = lines[idx].copy(status = LineStatus.rejected)
                }
            }
        }

        fun addKey(k: String) {
            if (!removedKeys.contains(k)) removedKeys.add(k)
        }

        fun bad(): Throwable = IllegalArgumentException("${pin.rule} has no answer \"$answer\"")

        fun done(): AnswerResult = AnswerResult(
            fitting = input.fitting.copy(
                lines = lines,
                remarks = remarks,
                removedKeys = removedKeys,
                asymOk = asymOk,
            ),
            ui = null,
        )

        fun screen(ui: String): AnswerResult = AnswerResult(
            fitting = input.fitting,
            ui = ui,
        )

        fun same(): AnswerResult = AnswerResult(
            fitting = input.fitting,
            ui = null,
        )

        val colon = answer.indexOf(':')
        val (head, arg) = if (colon >= 0) Pair(answer.substring(0, colon), answer.substring(colon + 1)) else Pair(answer, "")

        return when (pin.rule) {
            "R2", "R20" -> {
                if (answer == "type_amount") return screen("edit_line")
                if (answer == "remove") {
                    updateLine(need().id) { it.copy(status = LineStatus.rejected) }
                    return done()
                }
                throw bad()
            }
            "R3" -> {
                if (answer == "unit_cm" || answer == "unit_in") {
                    val unit = if (answer == "unit_cm") LineUnit.cm else LineUnit.`in`
                    val lenUnit = if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                    edit { it.copy(unit = unit, nm = nmFor(it, lenUnit)) }
                    return done()
                }
                throw bad()
            }
            "R4" -> {
                if (answer in listOf("side_left", "side_right", "side_both")) {
                    val side = Side.fromString(answer.substring(5))
                    edit { it.copy(side = side) }
                    return done()
                }
                throw bad()
            }
            "R5" -> {
                if (answer == "keep_unit") {
                    updateLine(need().id) { it.copy(unitConfirmed = true) }
                    return done()
                }
                if (answer == "swap_unit") {
                    val oldUnitStr = pin.vars["oldUnit"] ?: ""
                    val unit = LineUnit.fromString(oldUnitStr)
                    val lenUnit = if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                    edit { it.copy(unit = unit, nm = nmFor(it, lenUnit), unitConfirmed = true) }
                    return done()
                }
                if (answer == "edit") return screen("edit_line")
                throw bad()
            }
            "R6" -> {
                val c = input.clauses.find { it.id == pin.clauseId } ?: throw IllegalArgumentException("R6 needs its clause")
                if (answer == "add_line") return screen("add_line")
                if (answer == "remark") {
                    val text = input.fitting.noteText.substring(c.start, c.end).trim()
                    if (!remarks.contains(text)) remarks.add(text)
                    return AnswerResult(
                        fitting = input.fitting.copy(
                            lines = lines,
                            remarks = remarks,
                            removedKeys = removedKeys,
                            asymOk = asymOk,
                        ),
                        ui = null,
                        clauseDecision = ClauseDecisionResult(c.id, "remark"),
                    )
                }
                throw bad()
            }
            "R7", "R8" -> {
                if (answer == "keep_a") {
                    reject(need().id)
                    return done()
                }
                if (answer == "keep_b") {
                    need()
                    reject(pin.vars["other"])
                    return done()
                }
                if (answer == "edit" && pin.rule == "R8") return screen("edit_line")
                throw bad()
            }
            "R9" -> {
                if (answer == "basis_total" || answer == "basis_additional") {
                    val b = if (answer == "basis_total") Basis.total else Basis.additional
                    updateLine(need().id) { it.copy(basisResolved = b) }
                    return done()
                }
                throw bad()
            }
            "R10" -> {
                if (answer == "asym_yes") {
                    val digest = pin.vars["digest"]
                    if (digest != null && !asymOk.contains(digest)) asymOk.add(digest)
                    return done()
                }
                throw bad()
            }
            "R11" -> {
                if (answer == "keep_range") {
                    updateLine(need().id) { it.copy(rangeConfirmed = true) }
                    return done()
                }
                if (answer == "make_cm") {
                    edit { it.copy(unit = LineUnit.cm, nm = nmFor(it, LengthUnit.CM)) }
                    return done()
                }
                if (answer == "edit") return screen("edit_line")
                throw bad()
            }
            "R12" -> {
                if (answer == "edit") return screen("edit_line")
                if (answer == "edit_cloth") return screen("edit_cloth")
                throw bad()
            }
            "R13" -> {
                if (answer == "approve") return screen("approve")
                throw bad()
            }
            "R16" -> {
                if (answer == "fix_new_fitting") return screen("new_fitting")
                if (answer == "keep_mine") return same()
                throw bad()
            }
            "R17" -> {
                if (answer == "renumber") return screen("renumber")
                throw bad()
            }
            "R18" -> {
                if (answer == "part_ok") {
                    updateLine(need().id) { it.copy(partConfirmed = true) }
                    return done()
                }
                if (answer == "edit") return screen("edit_line")
                throw bad()
            }
            "R19" -> {
                if (head == "target" && arg.isNotEmpty()) {
                    val l = need()
                    val currentTargets = l.cancelTargets ?: emptyList()
                    val targets = currentTargets.filter { it != arg } + arg
                    updateLine(l.id) { it.copy(cancelTargets = targets) }
                    addKey(arg)
                    return done()
                }
                if (answer == "none_of_these") {
                    updateLine(need().id) { it.copy(status = LineStatus.rejected) }
                    return done()
                }
                throw bad()
            }
            "R21" -> {
                if (head == "op" && arg.isNotEmpty()) {
                    val op = Op.fromString(arg)
                    edit { it.copy(op = op, meaningConfirmed = true) }
                    return done()
                }
                if (answer == "drop_planned") {
                    edit {
                        it.copy(
                            op = Op.cancel,
                            unit = LineUnit.none,
                            amount = null,
                            nm = null,
                            inputText = null,
                            meaningConfirmed = true,
                        )
                    }
                    return done()
                }
                if (answer == "edit") return screen("edit_line")
                throw bad()
            }
            "R22" -> {
                if (answer == "edit") return screen("edit_line")
                val n = if (head == "num") {
                    val argIdx = arg.toIntOrNull()
                    val nums = Units.parseNumbers(need().quote)
                    if (argIdx != null && argIdx in nums.indices) nums[argIdx] else null
                } else null
                if (n == null) throw bad()
                val l = need()
                val unitStr = if (l.unit != LineUnit.none) l.unit.name else Units.unitAfter(l.quote, n.end)
                val unit = LineUnit.fromString(unitStr)
                val nm = if (unit != LineUnit.none) {
                    val lenUnit = if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                    Units.nmOf(Rational(n.num, n.den), lenUnit).nm
                } else null
                edit {
                    it.copy(
                        amount = n.value,
                        inputText = n.text,
                        valueConfirmed = true,
                        unit = unit,
                        nm = nm,
                    )
                }
                return done()
            }
            "R23" -> {
                if (answer != "two_lines") throw bad()
                val l = need()
                val q = l.quote.lowercase()
                val nums = Units.parseNumbers(l.quote)
                val sw = words.getValue("sideWords").jsonObject

                fun at(list: List<String>): Double {
                    var min = Double.POSITIVE_INFINITY
                    for (w in list) {
                        if (Units.hasWord(q, w)) {
                            val idx = q.indexOf(w)
                            if (idx >= 0 && idx < min) min = idx.toDouble()
                        }
                    }
                    return min
                }

                val made = mutableListOf<Line>()
                for (sideStr in listOf("left", "right")) {
                    val sideWordsList = sw.getValue(sideStr).jsonArray.map { it.jsonPrimitive.content }
                    val from = at(sideWordsList)
                    val n = nums.find { it.start > from } ?: nums.filter { it.start < from }.lastOrNull()
                    if (n == null) continue
                    val unitStr = if (l.unit != LineUnit.none) l.unit.name else Units.unitAfter(l.quote, n.end)
                    val unit = LineUnit.fromString(unitStr)
                    val nm = if (unit != LineUnit.none) {
                        val lenUnit = if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                        Units.nmOf(Rational(n.num, n.den), lenUnit).nm
                    } else null
                    val nl = l.copy(
                        id = input.newId(),
                        side = Side.fromString(sideStr),
                        amount = n.value,
                        inputText = n.text,
                        unit = unit,
                        nm = nm,
                        status = LineStatus.edited,
                    )
                    made.add(nl)
                }
                val idx = lines.indexOfFirst { it.id == l.id }
                lines[idx] = l.copy(status = LineStatus.rejected)
                lines.addAll(idx + 1, made)
                return done()
            }
            "R24" -> {
                val i = if (head == "place") arg.toIntOrNull() else null
                val l = need()
                val start = if (i != null) nthIndex(input.fitting.noteText, l.quote, i) else -1
                if (start < 0) throw bad()
                val quoteEnd = start + l.quote.length
                val sourceClauseIds = input.clauses.filter { it.start < quoteEnd && start < it.end }.map { it.id }
                updateLine(l.id) {
                    it.copy(
                        quoteStart = start,
                        quoteEnd = quoteEnd,
                        sourceClauseIds = sourceClauseIds,
                    )
                }
                return done()
            }
            "R25" -> {
                if (answer != "use_finished" && answer != "use_change") throw bad()
                val l = need()
                val places = StateLogic.keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)
                    .map { StateLogic.parseKey(it) }
                    .map { "${it.part.name}|${it.side.name}" }

                fun drop(k: String): Boolean {
                    val tail = StateLogic.parseKey(k).tail
                    return if (answer == "use_finished") MEASURED.contains(tail) else tail == "finished"
                }

                for (p in places) {
                    val tails = if (answer == "use_finished") MEASURED else listOf("finished")
                    for (tail in tails) {
                        if (answer == "use_finished" && tail != "LENGTH" && !lines.any { it.status != LineStatus.rejected && StateLogic.keysOf(it.part, it.side, it.op, it.basis, it.basisResolved).contains("$p|$tail") }) {
                            continue
                        }
                        addKey("$p|$tail")
                    }
                }
                for (i in lines.indices) {
                    val x = lines[i]
                    if (x.status == LineStatus.rejected) continue
                    val xKeys = StateLogic.keysOf(x.part, x.side, x.op, x.basis, x.basisResolved)
                    if (xKeys.any { k ->
                        val pk = StateLogic.parseKey(k)
                        places.contains("${pk.part.name}|${pk.side.name}") && drop(k)
                    }) {
                        lines[i] = x.copy(status = LineStatus.rejected)
                    }
                }
                return done()
            }
            "R26" -> {
                if (answer == "edit") return screen("edit_line")
                throw bad()
            }
            "R27" -> {
                if (head == "extent") {
                    if (arg == "other") return screen("edit_line")
                    if (arg == "whole" || arg == "knee") {
                        edit { it.copy(extent = arg) }
                        return done()
                    }
                }
                if (head == "scope" && SCOPES.containsKey(arg)) {
                    edit { it.copy(measurementScope = SCOPES[arg]) }
                    return done()
                }
                throw bad()
            }
            "R28" -> {
                if (answer == "ok") {
                    updateLine(need().id) { it.copy(allowanceNoticeOk = true) }
                    return done()
                }
                if (answer == "add_cloth") return screen("edit_cloth")
                throw bad()
            }
            else -> throw bad()
        }
    }

    fun chooseCut(choices: List<CutChoice>, key: String, op: String, nm: Long, choice: String): List<CutChoice> =
        choices.filter { it.key != key } + CutChoice(
            key = key,
            choice = choice,
            nm = nm,
            instructionDigest = Approve.cutDigest(key, op, nm),
        )
}

fun applyAnswer(input: AnswerInput): AnswerResult = Answer.applyAnswer(input)
fun chooseCut(choices: List<CutChoice>, key: String, op: String, nm: Long, choice: String): List<CutChoice> =
    Answer.chooseCut(choices, key, op, nm, choice)
