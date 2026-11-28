package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-08 to T-12 and R-01 to R-12 (spec 6f, 16.A1b, 16.A1 step 10). Fixture: shared/fixtures/pins.json.
class PinsTest {
    private val fx by lazy { TestShared.fixture("pins.json") }

    @BeforeTest
    fun setUp() = TestShared.install()

    private data class BuildResult(val fitting: Fitting, val clauses: List<ClauseReview>)

    private fun buildFitting(fObj: JsonObject): BuildResult {
        val note = fObj["noteText"]?.jsonPrimitive?.content ?: ""
        val remarkClauses = fObj["remarkClauses"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet() ?: emptySet()
        val clauses = Chunk.splitClauses(note).mapIndexed { i, span ->
            ClauseReview(
                id = "c$i",
                start = span.start,
                end = span.end,
                decision = if (remarkClauses.contains(span.text)) ClauseDecision.remark else ClauseDecision.pending,
            )
        }
        val lines = fObj.getValue("lines").jsonArray.map { lineElem ->
            val lObj = lineElem.jsonObject
            val id = lObj.getValue("id").jsonPrimitive.content
            val quote = lObj.getValue("quote").jsonPrimitive.content
            val occurrence = lObj["occurrence"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int } ?: 0
            var quoteStart = note.indexOf(quote)
            for (k in 0 until occurrence) {
                quoteStart = note.indexOf(quote, quoteStart + 1)
            }
            val quoteEnd = if (quoteStart >= 0) quoteStart + quote.length else 0
            val noPlace = lObj["noPlace"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean } ?: false
            val sourceClauseIds = if (noPlace) emptyList() else clauses.filter { it.start < quoteEnd && quoteStart < it.end }.map { it.id }

            val statusStr = lObj["status"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            val status = if (statusStr != null) LineStatus.valueOf(statusStr) else LineStatus.proposed
            val originStr = lObj["origin"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            val origin = if (originStr != null) LineOrigin.valueOf(originStr) else LineOrigin.device

            Line(
                id = id,
                part = Part.fromString(lObj.getValue("part").jsonPrimitive.content),
                op = Op.fromString(lObj.getValue("op").jsonPrimitive.content),
                side = Side.fromString(lObj.getValue("side").jsonPrimitive.content),
                amount = lObj["amount"]?.let { if (it is JsonNull) null else it.jsonPrimitive.double },
                inputText = lObj["inputText"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                nm = lObj["nm"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
                unit = lObj["unit"]?.let { if (it is JsonNull) null else LineUnit.fromString(it.jsonPrimitive.content) } ?: LineUnit.none,
                basis = lObj["basis"]?.let { if (it is JsonNull) null else Basis.fromString(it.jsonPrimitive.content) } ?: Basis.unstated,
                basisResolved = lObj["basisResolved"]?.let { if (it is JsonNull) null else Basis.fromString(it.jsonPrimitive.content) },
                quote = quote,
                quoteStart = quoteStart,
                quoteEnd = quoteEnd,
                unitConfirmed = lObj["unitConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                rangeConfirmed = lObj["rangeConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                partConfirmed = lObj["partConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                meaningConfirmed = lObj["meaningConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                allowanceNoticeOk = lObj["allowanceNoticeOk"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                cancelTargets = lObj["cancelTargets"]?.let { if (it is JsonNull) null else it.jsonArray.map { e -> e.jsonPrimitive.content } },
                extent = lObj["extent"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                measurementScope = lObj["measurementScope"]?.let { if (it is JsonNull) null else Scope.valueOf(it.jsonPrimitive.content) },
                sourceClauseIds = sourceClauseIds,
                status = status,
                origin = origin,
            )
        }

        val rawAsym = fObj["asymOk"]?.let { if (it is JsonNull) null else it.jsonArray.map { e -> e.jsonPrimitive.content } } ?: emptyList()
        val asymOk = rawAsym.map { a -> if (a.startsWith("@asym:")) Digest.sha256Hex(a.removePrefix("@asym:")) else a }
        val removedKeys = fObj["removedKeys"]?.let { if (it is JsonNull) null else it.jsonArray.map { e -> e.jsonPrimitive.content } } ?: emptyList()
        val remarks = fObj["remarks"]?.let { if (it is JsonNull) null else it.jsonArray.map { e -> e.jsonPrimitive.content } } ?: emptyList()
        val seq = fObj["seq"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int } ?: 1
        val fStatusStr = fObj["status"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        val fStatus = if (fStatusStr != null) FittingStatus.valueOf(fStatusStr) else FittingStatus.draft

        val fitting = Fitting(
            id = fObj.getValue("id").jsonPrimitive.content,
            seq = seq,
            status = fStatus,
            noteText = note,
            lines = lines,
            remarks = remarks,
            removedKeys = removedKeys,
            asymOk = asymOk,
        )
        return BuildResult(fitting, clauses)
    }

    private fun parseTicket(ticketObj: JsonObject): PinTicket {
        val garment = Garment.fromString(ticketObj.getValue("garment").jsonPrimitive.content)
        val allowances = (ticketObj["allowances"]?.jsonArray ?: emptyList()).map { aElem ->
            val aObj = aElem.jsonObject
            Allowance(
                part = Part.fromString(aObj.getValue("part").jsonPrimitive.content),
                side = KeySide.fromString(aObj.getValue("side").jsonPrimitive.content),
                amount = aObj.getValue("amount").jsonPrimitive.double,
                unit = LengthUnit.parse(aObj.getValue("unit").jsonPrimitive.content),
            )
        }
        return PinTicket(garment, allowances)
    }

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        val cases = TestShared.cases(fx, "cases")
        for (c in cases) {
            val name = c.getValue("name").jsonPrimitive.content
            try {
                val earlier = (c["earlier"]?.jsonArray ?: emptyList()).map { buildFitting(it.jsonObject).fitting }
                val currentBuild = buildFitting(c.getValue("current").jsonObject)
                val fitting = currentBuild.fitting
                val clauses = currentBuild.clauses
                val ticket = parseTicket(c.getValue("ticket").jsonObject)
                val shopUnit = LengthUnit.parse(c.getValue("shopUnit").jsonPrimitive.content)

                val r = Pins.pinsFor(
                    PinInput(
                        fitting = fitting,
                        earlier = earlier,
                        clauses = clauses,
                        ticket = ticket,
                        shopUnit = shopUnit,
                    )
                )

                // Check expect
                val expectObj = (c["expectDistinctWords"] ?: c.getValue("expect")).jsonObject
                val wantExpect = expectObj.entries.associate { (k, v) ->
                    k to v.jsonArray.map { it.jsonPrimitive.content }
                }
                val gotExpect = fitting.lines.associate { l ->
                    l.id to (r.lines[l.id] ?: emptyList()).map { it.rule }
                }
                if (wantExpect != gotExpect) {
                    fails += "$name: expect mismatch. got: $gotExpect, want: $wantExpect"
                }

                // Check boxed
                val wantBoxed = c.getValue("boxed").jsonArray.map { it.jsonPrimitive.content }
                val gotBoxed = r.clauses.keys.map { id ->
                    val k = clauses.first { it.id == id }
                    fitting.noteText.substring(k.start, k.end)
                }
                if (wantBoxed != gotBoxed) {
                    fails += "$name: boxed mismatch. got: $gotBoxed, want: $wantBoxed"
                }

                // Check vars
                c["vars"]?.let { if (it !is JsonNull) it.jsonObject else null }?.let { varsObj ->
                    for ((lineId, lineVarsElem) in varsObj) {
                        val expectedVars = lineVarsElem.jsonObject.entries.associate { it.key to it.value.jsonPrimitive.content }
                        val actualVars = r.lines[lineId]?.firstOrNull()?.vars ?: emptyMap()
                        for ((k, v) in expectedVars) {
                            if (actualVars[k] != v) {
                                fails += "$name line $lineId var $k mismatch: got '${actualVars[k]}', want '$v'"
                            }
                        }
                    }
                }

                // Check answers
                c["answers"]?.let { if (it !is JsonNull) it.jsonObject else null }?.let { answersObj ->
                    for ((lineId, answersElem) in answersObj) {
                        val expectedAnswers = answersElem.jsonArray.map { it.jsonPrimitive.content }
                        val actualAnswers = r.lines[lineId]?.firstOrNull()?.answers ?: emptyList()
                        if (actualAnswers != expectedAnswers) {
                            fails += "$name line $lineId answers mismatch: got $actualAnswers, want $expectedAnswers"
                        }
                    }
                }
            } catch (t: Throwable) {
                fails += "$name: threw ${t::class.simpleName}: ${t.message}"
            }
        }
        if (fails.isNotEmpty()) {
            fail("Failed ${fails.size}/${cases.size} cases:\n" + fails.joinToString("\n"))
        }
    }

    @Test
    fun countsRedPinsAndBlocksConfirm() {
        val c = TestShared.cases(fx, "cases").first { it.getValue("name").jsonPrimitive.content.startsWith("R2 and R3") }
        val buildRes = buildFitting(c.getValue("current").jsonObject)
        val ticket = parseTicket(c.getValue("ticket").jsonObject)
        val r = Pins.pinsFor(
            PinInput(
                fitting = buildRes.fitting,
                earlier = emptyList(),
                clauses = buildRes.clauses,
                ticket = ticket,
                shopUnit = LengthUnit.CM,
            )
        )
        assertEquals(2, r.red)
        assertEquals(false, r.canConfirm)
    }

    @Test
    fun theAsymDigestIsSha256OfPartFamilyLeftRight() {
        assertEquals(
            Digest.sha256Hex("leg_hem|LENGTH|-15000000|-20000000"),
            Pins.asymDigest("leg_hem", "LENGTH", -15000000L, -20000000L),
        )
    }

    @Test
    fun opsOfFamilyReturnsOpsInFamily() {
        assertEquals(listOf(Op.shorten, Op.lengthen), Pins.opsOfFamily(Op.shorten))
        assertEquals(listOf(Op.take_in, Op.let_out), Pins.opsOfFamily(Op.take_in))
        assertEquals(listOf(Op.taper), Pins.opsOfFamily(Op.taper))
    }

    // Decision D10: a negation word counts only in its own piece of the clause and for the part it names.
    @Test fun d10APieceThatNamesAnotherPartDoesNotNegateTheLine() {
        assertEquals(false, Pins.negatedFor("sleeves up 1.5 both", "sleeve_hem", "sleeves up 1.5 both, keep buttons"))
        assertEquals(false, Pins.negatedFor("shorten sleeves 2 cm", "sleeve_hem", "shorten sleeves 2 cm, do not touch the cuffs"))
        assertEquals(false, Pins.negatedFor("take in seat 1 cm", "seat", "take in seat 1 cm and keep the waistband"))
    }

    @Test fun d10APieceThatNamesThisPartOrNoPartOrTheQuoteStillNegates() {
        assertEquals(true, Pins.negatedFor("sleeves up 1.5 both", "sleeve_hem", "sleeves up 1.5 both, keep the sleeves as they are"))
        assertEquals(true, Pins.negatedFor("take in seat 1 cm", "seat", "take in seat 1 cm, but not yet"))
        assertEquals(true, Pins.negatedFor("do not shorten the right sleeve", "sleeve_hem", "do not shorten the right sleeve"))
    }
}
