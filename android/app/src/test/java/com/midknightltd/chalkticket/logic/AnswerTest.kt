package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.fail
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

class AnswerTest {
    private val fx by lazy { TestShared.fixture("answers.json") }

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun testApplyAnswerFixtures() {
        val cases = TestShared.cases(fx, "cases")
        val failures = mutableListOf<String>()

        for (c in cases) {
            val name = c.getValue("name").jsonPrimitive.content
            val fObj = c.getValue("fitting").jsonObject
            val note = fObj["noteText"]?.jsonPrimitive?.content ?: ""
            val clauses = Chunk.splitClauses(note).mapIndexed { i, span ->
                Clause(id = "c$i", start = span.start, end = span.end)
            }
            val lines = fObj.getValue("lines").jsonArray.map { lElem ->
                val lObj = lElem.jsonObject
                val id = lObj.getValue("id").jsonPrimitive.content
                val quote = lObj.getValue("quote").jsonPrimitive.content
                val quoteStart = lObj["quoteStart"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int } ?: note.indexOf(quote)
                val quoteEnd = lObj["quoteEnd"]?.let { if (it is JsonNull) null else it.jsonPrimitive.int } ?: (if (quoteStart >= 0) quoteStart + quote.length else 0)
                val sourceClauseIds = lObj["sourceClauseIds"]?.let { if (it is JsonNull) null else it.jsonArray.map { x -> x.jsonPrimitive.content } }
                    ?: clauses.filter { it.start < quoteEnd && quoteStart < it.end }.map { it.id }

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
                    status = status,
                    origin = origin,
                    unitConfirmed = lObj["unitConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    rangeConfirmed = lObj["rangeConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    partConfirmed = lObj["partConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    meaningConfirmed = lObj["meaningConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    valueConfirmed = lObj["valueConfirmed"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    allowanceNoticeOk = lObj["allowanceNoticeOk"]?.let { if (it is JsonNull) null else it.jsonPrimitive.boolean },
                    cancelTargets = lObj["cancelTargets"]?.let { if (it is JsonNull) null else it.jsonArray.map { x -> x.jsonPrimitive.content } },
                    extent = lObj["extent"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                    measurementScope = lObj["measurementScope"]?.let { if (it is JsonNull) null else Scope.valueOf(it.jsonPrimitive.content) },
                    sourceClauseIds = sourceClauseIds,
                )
            }

            val fitting = Fitting(
                id = fObj.getValue("id").jsonPrimitive.content,
                seq = fObj.getValue("seq").jsonPrimitive.int,
                status = FittingStatus.valueOf(fObj.getValue("status").jsonPrimitive.content),
                noteText = note,
                lines = lines,
                remarks = fObj["remarks"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                removedKeys = fObj["removedKeys"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                asymOk = fObj["asymOk"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
            )
            val originalFitting = fitting.copy(
                lines = fitting.lines.map { it.copy() },
                remarks = fitting.remarks.toList(),
                removedKeys = fitting.removedKeys.toList(),
                asymOk = fitting.asymOk.toList(),
            )

            val pinObj = c.getValue("pin").jsonObject
            val clauseText = c["clauseText"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            val clauseId = clauseText?.let { ct ->
                clauses.find { note.substring(it.start, it.end) == ct }?.id
            }
            val pin = AnswerPin(
                rule = pinObj.getValue("rule").jsonPrimitive.content,
                vars = pinObj["vars"]?.jsonObject?.entries?.associate { it.key to it.value.jsonPrimitive.content } ?: emptyMap(),
                lineId = pinObj["lineId"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                clauseId = clauseId,
            )

            val answerStr = c.getValue("answer").jsonPrimitive.content
            var counter = 0
            val newId = { "n${++counter}" }

            val expectObj = c.getValue("expect").jsonObject
            val wantUi = expectObj["ui"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            val wantLines = expectObj.getValue("lines").jsonObject
            val wantRemarks = expectObj["remarks"]?.jsonArray?.map { it.jsonPrimitive.content }
            val wantAsymOk = expectObj["asymOk"]?.jsonArray?.map { it.jsonPrimitive.content }
            val wantRemovedKeys = expectObj["removedKeys"]?.jsonArray?.map { it.jsonPrimitive.content }
            val wantClauseDecision = expectObj["clauseDecision"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            val absentObj = (c["absent"] ?: expectObj["absent"])?.let { if (it is JsonNull) null else it.jsonObject }

            try {
                val r = Answer.applyAnswer(AnswerInput(
                    fitting = fitting,
                    pin = pin,
                    answer = answerStr,
                    clauses = clauses,
                    newId = newId,
                ))

                if (fitting != originalFitting) {
                    failures.add("[$name] input fitting was mutated")
                }

                if (r.ui != wantUi) {
                    failures.add("[$name] ui got ${r.ui} want $wantUi")
                }

                if (wantUi != null && r.fitting != fitting) {
                    failures.add("[$name] on UI step fitting should be unchanged")
                }

                for ((lineId, wantLineElem) in wantLines) {
                    val actualLine = r.fitting.lines.find { it.id == lineId }
                    if (actualLine == null) {
                        failures.add("[$name] expected line $lineId not found")
                        continue
                    }
                    val wantLine = wantLineElem.jsonObject
                    for ((k, v) in wantLine) {
                        when (k) {
                            "side" -> if (actualLine.side.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId side got ${actualLine.side.name} want ${v.jsonPrimitive.content}")
                            "status" -> if (actualLine.status.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId status got ${actualLine.status.name} want ${v.jsonPrimitive.content}")
                            "unit" -> if (actualLine.unit.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId unit got ${actualLine.unit.name} want ${v.jsonPrimitive.content}")
                            "basis" -> if (actualLine.basis.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId basis got ${actualLine.basis.name} want ${v.jsonPrimitive.content}")
                            "basisResolved" -> if (actualLine.basisResolved?.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId basisResolved got ${actualLine.basisResolved?.name} want ${v.jsonPrimitive.content}")
                            "amount" -> if (actualLine.amount != v.jsonPrimitive.double) failures.add("[$name] line $lineId amount got ${actualLine.amount} want ${v.jsonPrimitive.double}")
                            "nm" -> if (actualLine.nm != v.jsonPrimitive.long) failures.add("[$name] line $lineId nm got ${actualLine.nm} want ${v.jsonPrimitive.long}")
                            "inputText" -> if (actualLine.inputText != v.jsonPrimitive.content) failures.add("[$name] line $lineId inputText got ${actualLine.inputText} want ${v.jsonPrimitive.content}")
                            "op" -> if (actualLine.op.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId op got ${actualLine.op.name} want ${v.jsonPrimitive.content}")
                            "unitConfirmed" -> if (actualLine.unitConfirmed != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId unitConfirmed got ${actualLine.unitConfirmed} want ${v.jsonPrimitive.boolean}")
                            "rangeConfirmed" -> if (actualLine.rangeConfirmed != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId rangeConfirmed got ${actualLine.rangeConfirmed} want ${v.jsonPrimitive.boolean}")
                            "partConfirmed" -> if (actualLine.partConfirmed != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId partConfirmed got ${actualLine.partConfirmed} want ${v.jsonPrimitive.boolean}")
                            "meaningConfirmed" -> if (actualLine.meaningConfirmed != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId meaningConfirmed got ${actualLine.meaningConfirmed} want ${v.jsonPrimitive.boolean}")
                            "valueConfirmed" -> if (actualLine.valueConfirmed != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId valueConfirmed got ${actualLine.valueConfirmed} want ${v.jsonPrimitive.boolean}")
                            "allowanceNoticeOk" -> if (actualLine.allowanceNoticeOk != v.jsonPrimitive.boolean) failures.add("[$name] line $lineId allowanceNoticeOk got ${actualLine.allowanceNoticeOk} want ${v.jsonPrimitive.boolean}")
                            "cancelTargets" -> if (actualLine.cancelTargets != v.jsonArray.map { it.jsonPrimitive.content }) failures.add("[$name] line $lineId cancelTargets got ${actualLine.cancelTargets} want ${v.jsonArray}")
                            "extent" -> if (actualLine.extent != v.jsonPrimitive.content) failures.add("[$name] line $lineId extent got ${actualLine.extent} want ${v.jsonPrimitive.content}")
                            "measurementScope" -> if (actualLine.measurementScope?.name != v.jsonPrimitive.content) failures.add("[$name] line $lineId measurementScope got ${actualLine.measurementScope?.name} want ${v.jsonPrimitive.content}")
                            "quoteStart" -> if (actualLine.quoteStart != v.jsonPrimitive.int) failures.add("[$name] line $lineId quoteStart got ${actualLine.quoteStart} want ${v.jsonPrimitive.int}")
                            "quoteEnd" -> if (actualLine.quoteEnd != v.jsonPrimitive.int) failures.add("[$name] line $lineId quoteEnd got ${actualLine.quoteEnd} want ${v.jsonPrimitive.int}")
                            "sourceClauseIds" -> if (actualLine.sourceClauseIds != v.jsonArray.map { it.jsonPrimitive.content }) failures.add("[$name] line $lineId sourceClauseIds got ${actualLine.sourceClauseIds} want ${v.jsonArray}")
                            else -> failures.add("[$name] unknown expectation field $k on line $lineId")
                        }
                    }
                }

                if (wantRemarks != null && r.fitting.remarks != wantRemarks) {
                    failures.add("[$name] remarks got ${r.fitting.remarks} want $wantRemarks")
                }
                if (wantAsymOk != null && r.fitting.asymOk != wantAsymOk) {
                    failures.add("[$name] asymOk got ${r.fitting.asymOk} want $wantAsymOk")
                }
                if (wantRemovedKeys != null && r.fitting.removedKeys != wantRemovedKeys) {
                    failures.add("[$name] removedKeys got ${r.fitting.removedKeys} want $wantRemovedKeys")
                }
                if (wantClauseDecision != null) {
                    val expectedCd = ClauseDecisionResult(clauseId ?: "", wantClauseDecision)
                    if (r.clauseDecision != expectedCd) {
                        failures.add("[$name] clauseDecision got ${r.clauseDecision} want $expectedCd")
                    }
                }

                if (absentObj != null) {
                    for ((lineId, absentFieldsElem) in absentObj) {
                        val actualLine = r.fitting.lines.find { it.id == lineId }
                        if (actualLine != null) {
                            val absentFields = absentFieldsElem.jsonArray.map { it.jsonPrimitive.content }
                            for (field in absentFields) {
                                when (field) {
                                    "amount" -> if (actualLine.amount != null) failures.add("[$name] line $lineId expected amount to be absent but was ${actualLine.amount}")
                                    "nm" -> if (actualLine.nm != null) failures.add("[$name] line $lineId expected nm to be absent but was ${actualLine.nm}")
                                    "inputText" -> if (actualLine.inputText != null) failures.add("[$name] line $lineId expected inputText to be absent but was ${actualLine.inputText}")
                                    else -> failures.add("[$name] unhandled absent check: $field")
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                failures.add("[$name] threw ${t::class.simpleName}: ${t.message}")
            }
        }

        if (failures.isNotEmpty()) {
            fail("Failures (${failures.size}):\n" + failures.joinToString("\n"))
        }
    }

    @Test
    fun testUnknownAnswerIsRefused() {
        val f = Fitting(
            id = "f", seq = 1, status = FittingStatus.draft, noteText = "",
            lines = emptyList(), remarks = emptyList(), removedKeys = emptyList(), asymOk = emptyList(),
        )
        assertFailsWith<IllegalArgumentException> {
            Answer.applyAnswer(AnswerInput(
                fitting = f,
                pin = AnswerPin(rule = "R3", vars = emptyMap()),
                answer = "unit_mm",
                clauses = emptyList(),
                newId = { "x" },
            ))
        }
    }

    @Test
    fun testAsymYesTwiceStoresDigestOnce() {
        val f = Fitting(
            id = "f", seq = 1, status = FittingStatus.draft, noteText = "",
            lines = emptyList(), remarks = emptyList(), removedKeys = emptyList(), asymOk = listOf("d"),
        )
        val r = Answer.applyAnswer(AnswerInput(
            fitting = f,
            pin = AnswerPin(rule = "R10", vars = mapOf("digest" to "d")),
            answer = "asym_yes",
            clauses = emptyList(),
            newId = { "x" },
        ))
        assertEquals(listOf("d"), r.fitting.asymOk)
    }

    @Test
    fun testChooseCutStoresChoiceForExactInstructionReplacingOldOne() {
        val old = listOf(
            CutChoice(
                key = "leg_hem|left|LENGTH",
                choice = "turn_up",
                nm = 10000000L,
                instructionDigest = Approve.cutDigest("leg_hem|left|LENGTH", "shorten", 10000000L),
            )
        )
        val r = Answer.chooseCut(old, "leg_hem|left|LENGTH", "shorten", 20000000L, "cut")
        assertEquals(
            listOf(
                CutChoice(
                    key = "leg_hem|left|LENGTH",
                    choice = "cut",
                    nm = 20000000L,
                    instructionDigest = Approve.cutDigest("leg_hem|left|LENGTH", "shorten", 20000000L),
                )
            ),
            r,
        )
        assertEquals("turn_up", old[0].choice)
    }
}
