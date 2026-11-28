package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

typealias Rule = String

data class Pin(
    val rule: Rule,
    val colour: String,
    val vars: Map<String, String> = emptyMap(),
    val answers: List<String> = emptyList(),
    val lineId: String? = null,
    val clauseId: String? = null,
)

data class SecondReaderDiff(
    val id: String,
    val text: String,
    val kept: Boolean,
)

data class SecondReader(
    val status: String,
    val kept: Boolean? = null,
    val diffs: List<SecondReaderDiff> = emptyList(),
)

data class PinTicket(
    val garment: Garment,
    val allowances: List<Allowance> = emptyList(),
)

data class PinInput(
    val fitting: Fitting,
    val earlier: List<Fitting> = emptyList(),
    val clauses: List<ClauseReview> = emptyList(),
    val ticket: PinTicket,
    val shopUnit: LengthUnit,
    val secondReader: SecondReader? = null,
)

data class PinResult(
    val lines: Map<String, List<Pin>>,
    val clauses: Map<String, Pin>,
    val fitting: List<Pin>,
    val red: Int,
    val canConfirm: Boolean,
)

/** The pins (spec 6f, 16.A1b, 16.A2) and clause coverage (16.A1 step 10). Code decides; the tailor answers. */
object Pins {
    private val limitsJson get() = Shared.json("rules/limits.json")
    private val opsJson get() = Shared.json("rules/ops.json")

    /** Shorthand (ti, lo) names the op but never grounds it: the tailor confirms (16.A1 step 9, decision D4). */
    private val shorthand get() = opsJson["shorthandWords"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    private val partsJson get() = Shared.json("rules/parts.json")
    private val garmentsJson get() = Shared.json("rules/garments.json")
    private val pinsJson get() = Shared.json("rules/pins.json")
    private val wordsJson get() = Shared.json("rules/words.json")

    private val rxRange = Regex("""\d\s*([-–—]|to|or)\s*\d""", RegexOption.IGNORE_CASE)

    private val rxPieces = Regex("""\s*(?:[,;]|\band\b|\bbut\b)\s*""")

    /** Decision D10: a negation word counts for a line when it is in the line's quote, or in a piece of the clause (cut
     *  at a comma, a semicolon, "and", "but") that names the line's part or names no part at all. "keep buttons" names
     *  the buttons, so it does not stop "sleeves up 1.5". */
    fun negatedFor(quote: String, part: String, clauseLower: String): Boolean {
        val negWords = wordsJson.getValue("negationWords").jsonArray.map { it.jsonPrimitive.content }
        fun neg(t: String) = negWords.any { Units.hasWord(t, it) }
        if (neg(quote.lowercase())) return true
        val all = partsJson.getValue("parts").jsonObject
        fun wordsOf(k: String) = all[k]?.jsonObject?.get("words")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val mine = wordsOf(part)
        for (piece in clauseLower.split(rxPieces)) {
            if (!neg(piece)) continue
            val named = all.keys.any { k -> wordsOf(k).any { Units.hasWord(piece, it) } }
            if (!named || mine.any { Units.hasWord(piece, it) }) return true
        }
        return false
    }

    fun asymDigest(part: String, family: String, left: Long, right: Long): String =
        Digest.sha256Hex("$part|$family|$left|$right")

    private fun cap(s: String): String =
        if (s.isEmpty()) "" else s.substring(0, 1).uppercase() + s.substring(1)

    private fun allowanceNm(ticket: PinTicket, part: Part, side: KeySide): Long? {
        val a = ticket.allowances.find { it.part == part && (it.side == side || it.side == KeySide.none) } ?: return null
        val amtStr = if (a.amount % 1.0 == 0.0) a.amount.toLong().toString() else a.amount.toString()
        val p = Units.parseAmountField(amtStr)
        return if (p is FieldResult.Ok) Units.nmOf(p.value, a.unit).nm else null
    }

    fun pinsFor(input: PinInput): PinResult {
        val fitting = input.fitting
        val ticket = input.ticket
        val shopUnit = input.shopUnit
        val note = fitting.noteText

        val before = StateLogic.entriesAfter(
            input.earlier.filter { it.id != fitting.id },
            StateOptions(shopUnit),
        )
        val after = LinkedHashMap(before)
        val issues = mutableListOf<StateIssue>()
        StateLogic.applyFitting(after, fitting, shopUnit, issues, lineFilter = { it.status != LineStatus.rejected })
        val lines = fitting.lines.filter { it.status != LineStatus.rejected }
        val out = mutableMapOf<String, MutableList<Pin>>()

        val opsTable = opsJson.getValue("ops").jsonObject
        val groundExempt = (opsJson["groundExempt"]?.jsonArray?.map { it.jsonPrimitive.content }) ?: listOf("other")
        val pinsTable = pinsJson.getValue("pins").jsonObject
        val order = pinsJson.getValue("order").jsonArray.map { it.jsonPrimitive.content }
        val garmentParts = garmentsJson.getValue("garments").jsonObject
        val partShownMap = partsJson.getValue("parts").jsonObject
        val r11Table = limitsJson.getValue("r11Nm").jsonObject
        val negationWords = wordsJson.getValue("negationWords").jsonArray.map { it.jsonPrimitive.content }
        val sideWordsLeft = wordsJson.getValue("sideWords").jsonObject.getValue("left").jsonArray.map { it.jsonPrimitive.content }
        val sideWordsRight = wordsJson.getValue("sideWords").jsonObject.getValue("right").jsonArray.map { it.jsonPrimitive.content }

        fun pin(rule: Rule, vars: Map<String, String> = emptyMap(), answers: List<String>? = null): Pin {
            val pObj = pinsTable[rule]?.jsonObject
            val colourRaw = pObj?.get("colour")?.jsonPrimitive?.content ?: "red"
            val colour = if (colourRaw == "band") "red" else colourRaw
            val defaultAnswers = pObj?.get("answers")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            return Pin(
                rule = rule,
                colour = colour,
                vars = vars,
                answers = answers ?: defaultAnswers,
            )
        }

        fun add(l: Line, p: Pin) {
            out.computeIfAbsent(l.id) { mutableListOf() }.add(p.copy(lineId = l.id))
        }

        fun clauseText(l: Line): String {
            val ids = l.sourceClauseIds ?: emptyList()
            val ks = input.clauses.filter { ids.contains(it.id) }
            return if (ks.isNotEmpty()) {
                ks.joinToString(" ") { note.substring(it.start, it.end) }
            } else {
                l.quote
            }
        }

        lines.forEachIndexed { idx, l ->
            val fam = StateLogic.familyOf(l.op)
            val basis = StateLogic.effectiveBasis(l.basis, l.basisResolved)
            val keys = StateLogic.keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)
            val unit = when (l.unit) {
                LineUnit.cm -> LengthUnit.CM
                LineUnit.`in` -> LengthUnit.IN
                LineUnit.none -> null
            }
            val ctext = clauseText(l).lowercase()
            val quoteNums = Units.parseNumbers(l.quote)
            val distinct = quoteNums.map { it.value }.toSet()
            val twoAmounts = distinct.size >= 2 || quoteNums.any { it.ambiguous }
            val where = Sentences.whereOf(l.part.name, l.side.name)

            val opRow = opsTable[l.op.name]?.jsonObject
            val opWords = opRow?.get("words")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            val opShown = opRow?.get("shown")?.jsonPrimitive?.content ?: l.op.name
            val needsAmount = opRow?.get("needsAmount")?.jsonPrimitive?.boolean ?: false

            // R21: negation or range in the clause, or no word of the op in it (16.A1 steps 8 and 9).
            if (l.origin != LineOrigin.manual && l.meaningConfirmed != true) {
                val negation = l.op != Op.cancel && (
                    negatedFor(l.quote, l.part.name, ctext) ||
                    (Units.parseNumbers(ctext).any { it.ambiguous } && rxRange.containsMatchIn(ctext))
                )
                val grounded = groundExempt.contains(l.op.name) ||
                    basis == Basis.same_as_before ||
                    opWords.any { it !in shorthand && Units.hasWord(ctext, it) }
                if (negation || !grounded) {
                    val familyOps = opsTable.entries
                        .filter { (_, o) -> o.jsonObject.getValue("family").jsonPrimitive.content == fam.name && fam != Family.NONE }
                        .map { (k, _) -> "op:$k" }
                    val answers = familyOps + (if (negation) listOf("drop_planned") else emptyList()) + "edit"
                    add(l, pin("R21", emptyMap(), answers))
                }
            }

            // R23 before R22: left and right with two amounts asks for two lines, which also settles the amount.
            val lowerQuote = l.quote.lowercase()
            val lr = sideWordsLeft.any { Units.hasWord(lowerQuote, it) } && sideWordsRight.any { Units.hasWord(lowerQuote, it) }
            val r23 = l.origin != LineOrigin.manual && lr && distinct.size >= 2
            val r22 = !r23 && l.origin != LineOrigin.manual && twoAmounts && l.amount == null && basis != Basis.same_as_before
            if (r22) {
                add(l, pin("R22", emptyMap(), quoteNums.indices.map { "num:$it" } + "edit"))
            }
            if (r23) {
                add(l, pin("R23", emptyMap(), listOf("two_lines")))
            }

            if (l.origin != LineOrigin.manual && l.quoteStart >= 0 && input.clauses.isNotEmpty() && (l.sourceClauseIds ?: emptyList()).isEmpty()) {
                val seen = mutableSetOf<String>()
                val choices = linkedMapOf<String, String>()
                Check.quotePlaces(note, l.quote).forEachIndexed { index, place ->
                    val label = input.clauses.filter { it.start < place.end && place.start < it.end }
                        .joinToString(" ") { note.substring(it.start, it.end) }.trim().ifEmpty { place.text }
                    if (seen.add(Check.normQuote(label))) choices["place:$index"] = label
                }
                if (choices.size > 1) add(l, pin("R24", choices, choices.keys.toList()))
            }

            if (needsAmount && l.amount == null && basis != Basis.same_as_before && l.op != Op.cancel && !r22 && !r23) {
                add(l, pin("R2"))
            }

            if (l.amount != null && l.unit == LineUnit.none) {
                val amtStr = l.inputText ?: if (l.amount % 1.0 == 0.0) l.amount.toLong().toString() else l.amount.toString()
                add(l, pin("R3", mapOf("amount" to amtStr)))
            }

            if (StateLogic.sidedOf(l.part) == "must" && l.side == Side.none) {
                add(l, pin("R4"))
            }

            // R5: a unit change on a key held before.
            if (unit != null && l.nm != null && l.unitConfirmed != true) {
                val old = keys.mapNotNull { before[it] }.find {
                    it.inputUnit != LineUnit.none && it.inputUnit != l.unit && it.signedNm != null
                }
                if (old != null) {
                    val oldUnit = if (old.inputUnit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                    val oldUnitStr = if (old.inputUnit == LineUnit.cm) "cm" else "in"
                    val unitStr = if (unit == LengthUnit.CM) "cm" else "in"
                    val oldText = Units.showNm(Math.abs(old.signedNm!!), oldUnit).text
                    val amountTxt = l.inputText ?: Units.showNm(l.nm, unit).text
                    val converted = Units.showNm(l.nm, oldUnit).text
                    val vars = mutableMapOf(
                        "old" to oldText,
                        "oldUnit" to oldUnitStr,
                        "amount" to amountTxt,
                        "unit" to unitStr,
                        "converted" to converted,
                    )
                    if (oldText == amountTxt) vars["same"] = "1"
                    add(l, pin("R5", vars))
                }
            }

            // R7 and R8: against an earlier line of this fitting.
            if (StateLogic.isMeasured(fam) && basis == Basis.total && l.nm != null) {
                for (o in lines.subList(0, idx)) {
                    val oBasis = StateLogic.effectiveBasis(o.basis, o.basisResolved)
                    val oFam = StateLogic.familyOf(o.op)
                    if (oBasis != Basis.total || o.nm == null || !StateLogic.isMeasured(oFam)) continue
                    val oKeys = StateLogic.keysOf(o.part, o.side, o.op, o.basis, o.basisResolved)
                    val shared = oKeys.any { keys.contains(it) }
                    if (!shared) continue
                    if (o.op == l.op && o.nm != l.nm) {
                        val oUnit = when (o.unit) {
                            LineUnit.cm -> LengthUnit.CM
                            LineUnit.`in` -> LengthUnit.IN
                            else -> shopUnit
                        }
                        val lUnit = unit ?: shopUnit
                        add(l, pin("R7", mapOf(
                            "where" to where,
                            "a" to Units.amountText(o.nm, oUnit),
                            "b" to Units.amountText(l.nm, lUnit),
                            "other" to o.id,
                        )))
                        break
                    }
                    if (oFam == fam && StateLogic.signOf(o.op) != StateLogic.signOf(l.op)) {
                        val oOpShown = opsTable[o.op.name]?.jsonObject?.get("shown")?.jsonPrimitive?.content ?: o.op.name
                        add(l, pin("R8", mapOf(
                            "where" to where,
                            "opA" to oOpShown,
                            "opB" to opShown.lowercase(),
                            "other" to o.id,
                        )))
                        break
                    }
                }
            }

            // R9: unstated on a key held before.
            if (StateLogic.isMeasured(fam) && l.basis == Basis.unstated && l.basisResolved == null && l.nm != null && unit != null) {
                val old = keys.mapNotNull { before[it] }.find { it.signedNm != null }
                if (old != null) {
                    val oldSignedNm = old.signedNm!!
                    val oldUnit = if (old.inputUnit == LineUnit.none) unit else if (old.inputUnit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                    val sum = Math.abs(oldSignedNm + StateLogic.signOf(l.op) * l.nm)
                    val unitStr = if (unit == LengthUnit.CM) "cm" else "in"
                    val amountTxt = l.inputText ?: Units.showNm(l.nm, unit).text
                    add(l, pin("R9", mapOf(
                        "Where" to cap(where),
                        "old" to Units.amountText(Math.abs(oldSignedNm), oldUnit),
                        "amount" to amountTxt,
                        "unit" to unitStr,
                        "sum" to Units.amountText(sum, unit),
                    )))
                }
            }

            // R11: over the limit for the op (changes only).
            val r11Limit = r11Table[l.op.name]?.jsonPrimitive?.longOrNull
            if (basis != Basis.finished && l.nm != null && unit != null && r11Limit != null && l.nm > r11Limit && l.rangeConfirmed != true) {
                val other = if (unit == LengthUnit.IN) LengthUnit.CM else LengthUnit.IN
                val unitStr = if (unit == LengthUnit.CM) "cm" else "in"
                val asCm = if (unit == LengthUnit.IN && l.amount != null) Math.round(l.amount * 10_000_000.0) else Long.MAX_VALUE
                val answers = mutableListOf("keep_range")
                if (asCm <= r11Limit) answers.add("make_cm")
                answers.add("edit")
                val amtStr = l.inputText ?: (if (l.amount != null && l.amount % 1.0 == 0.0) l.amount.toLong().toString() else l.amount.toString())
                add(l, pin("R11", mapOf(
                    "amount" to amtStr,
                    "unit" to unitStr,
                    "converted" to Units.amountText(l.nm, other),
                    "op" to opShown.lowercase(),
                ), answers))
            }

            // R12 and R28: cloth allowance for let out and lengthen.
            if (l.op == Op.let_out || l.op == Op.lengthen) {
                var anyAllowance = false
                for (k in keys) {
                    val parsed = StateLogic.parseKey(k)
                    val alw = allowanceNm(ticket, parsed.part, parsed.side) ?: continue
                    anyAllowance = true
                    val e = after[k]
                    if (e != null && e.signedNm != null && e.signedNm > alw) {
                        val eUnit = if (e.inputUnit == LineUnit.none) shopUnit else if (e.inputUnit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                        add(l, pin("R12", mapOf(
                            "Op" to opShown,
                            "amount" to Units.amountText(e.signedNm, eUnit),
                            "allowance" to Units.amountText(alw, shopUnit),
                        )))
                        break
                    }
                }
                if (!anyAllowance && l.allowanceNoticeOk != true) {
                    add(l, pin("R28"))
                }
            }

            // R19: a cancel needs its target.
            if (l.op == Op.cancel && (l.cancelTargets ?: emptyList()).isEmpty()) {
                val targets = before.keys.filter { StateLogic.parseKey(it).part == l.part }.map { "target:$it" }
                add(l, pin("R19", emptyMap(), targets + "none_of_these"))
            }

            // R20: as before with nothing planned.
            if (basis == Basis.same_as_before && l.op != Op.cancel && keys.any { !before.containsKey(it) }) {
                add(l, pin("R20", mapOf("where" to where)))
            }

            // R25: a finished key and a change key at one place.
            for (k in keys) {
                val parsed = StateLogic.parseKey(k)
                val fin = after["${parsed.part.name}|${parsed.side.name}|finished"]
                val chg = listOf("LENGTH", "WIDTH", "TAPER").mapNotNull { after["${parsed.part.name}|${parsed.side.name}|$it"] }.firstOrNull()
                if (fin != null && chg != null && fin.signedNm != null && chg.signedNm != null) {
                    val finUnit = if (fin.inputUnit == LineUnit.cm) LengthUnit.CM else if (fin.inputUnit == LineUnit.`in`) LengthUnit.IN else shopUnit
                    val chgUnit = if (chg.inputUnit == LineUnit.cm) LengthUnit.CM else if (chg.inputUnit == LineUnit.`in`) LengthUnit.IN else shopUnit
                    add(l, pin("R25", mapOf(
                        "finished" to Units.amountText(fin.signedNm, finUnit),
                        "change" to Units.amountText(Math.abs(chg.signedNm), chgUnit),
                    ), listOf("use_finished", "use_change")))
                    break
                }
            }

            // R26: over 500 in in all.
            if (issues.any { keys.contains(it.key) }) {
                add(l, pin("R26", mapOf("Where" to cap(where))))
            }

            // R27: taper needs extent and scope.
            if (l.op == Op.taper && (l.extent.isNullOrEmpty() || l.measurementScope == null)) {
                add(l, pin("R27", emptyMap(), listOf("extent:whole", "extent:knee", "extent:other", "scope:total", "scope:each_seam", "scope:each_side")))
            }

            // R18: the part is not on this garment.
            if (ticket.garment != Garment.other && l.partConfirmed != true) {
                val gParts = garmentParts[ticket.garment.name]?.jsonObject?.get("parts")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
                if (!gParts.contains(l.part.name)) {
                    val gPlural = garmentParts[ticket.garment.name]?.jsonObject?.get("plural")?.jsonPrimitive?.content ?: ticket.garment.name
                    val pShown = partShownMap[l.part.name]?.jsonObject?.get("shown")?.jsonPrimitive?.content ?: l.part.name
                    add(l, pin("R18", mapOf("Garment" to cap(gPlural), "part" to pShown)))
                }
            }
        }

        // R10: left and right differ after this fitting (per part, family and exact pair).
        for (famStr in listOf("LENGTH", "WIDTH", "TAPER")) {
            val famEnum = Family.valueOf(famStr)
            val partsSeen = after.values.filter { it.family == famEnum && it.kind == EntryKind.change }.map { it.part }.toSet()
            for (part in partsSeen) {
                val le = after["${part.name}|left|$famStr"]
                val ri = after["${part.name}|right|$famStr"]
                if (le == null || ri == null || le.signedNm == null || ri.signedNm == null || le.signedNm == ri.signedNm) continue
                val d = asymDigest(part.name, famStr, le.signedNm, ri.signedNm)
                // A Yes to this exact pair, in this fitting or an earlier one, holds: the digest has both values (g02).
                if (fitting.asymOk.contains(d) || input.earlier.any { it.asymOk.contains(d) }) continue
                fun u(e: Entry): LengthUnit = if (e.inputUnit == LineUnit.none) shopUnit else if (e.inputUnit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                val vars = mapOf(
                    "a" to Units.amountText(Math.abs(le.signedNm), u(le)),
                    "b" to Units.amountText(Math.abs(ri.signedNm), u(ri)),
                    "digest" to d,
                )
                for (l in lines) {
                    val lKeys = StateLogic.keysOf(l.part, l.side, l.op, l.basis, l.basisResolved)
                    if (lKeys.any { it == le.key || it == ri.key }) {
                        add(l, pin("R10", vars))
                    }
                }
            }
        }

        // Order each line's pins by precedence.
        for (l in lines) {
            out.computeIfAbsent(l.id) { mutableListOf() }
        }
        for (pinList in out.values) {
            pinList.sortBy { p ->
                val oIdx = order.indexOf(p.rule)
                if (oIdx >= 0) oIdx else Int.MAX_VALUE
            }
        }

        // R6: clause coverage (16.A1 step 10).
        val clauses = linkedMapOf<String, Pin>()
        for (c in input.clauses) {
            if (c.decision == ClauseDecision.remark) continue
            val inside = lines.filter { it.quoteStart >= 0 && it.quoteStart < c.end && c.start < it.quoteEnd }
            var covered = inside.isNotEmpty()
            if (covered) {
                val clauseSlice = note.substring(c.start, c.end)
                for (n in Units.parseNumbers(clauseSlice)) {
                    val at = c.start + n.start
                    val used = inside.any { l ->
                        at >= l.quoteStart && at < l.quoteEnd && (
                            l.amount == n.value || (l.amount == null && (out[l.id] ?: emptyList()).any { it.rule == "R22" || it.rule == "R23" })
                        )
                    }
                    if (!used) {
                        covered = false
                        break
                    }
                }
            }
            if (!covered) {
                clauses[c.id] = pin("R6").copy(clauseId = c.id)
            }
        }

        val fittingPins = mutableListOf<Pin>()
        val sr = input.secondReader
        if (sr != null && sr.status == "differs" && sr.kept != true) {
            for (d in sr.diffs.filter { !it.kept }) {
                fittingPins.add(pin("R16", mapOf("diff" to d.text, "diffId" to d.id)))
            }
        }

        val red = out.values.flatten().count { it.colour == "red" } + clauses.size
        return PinResult(
            lines = out,
            clauses = clauses,
            fitting = fittingPins,
            red = red,
            canConfirm = red == 0,
        )
    }

    /** The ops of one family, for the S7 picker and R21 chips. */
    fun opsOfFamily(op: Op): List<Op> {
        val fam = StateLogic.familyOf(op)
        val opsMap = opsJson.getValue("ops").jsonObject
        return opsMap.entries
            .filter { (_, v) -> v.jsonObject.getValue("family").jsonPrimitive.content == fam.name }
            .map { (k, _) -> Op.fromString(k) }
    }
}

fun asymDigest(part: String, family: String, left: Long, right: Long): String = Pins.asymDigest(part, family, left, right)
fun pinsFor(input: PinInput): PinResult = Pins.pinsFor(input)
fun opsOfFamily(op: Op): List<Op> = Pins.opsOfFamily(op)
