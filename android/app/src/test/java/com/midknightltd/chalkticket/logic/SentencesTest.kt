package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-24 (sentences, spec 6m). Fixture: shared/fixtures/sentences.json.
class SentencesTest {
    private val fx = TestShared.fixture("sentences.json")

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val lineObj = c.getValue("line").jsonObject
            val line = StateLine(
                part = Part.fromString(lineObj.getValue("part").jsonPrimitive.content),
                side = Side.fromString(lineObj.getValue("side").jsonPrimitive.content),
                op = Op.fromString(lineObj.getValue("op").jsonPrimitive.content),
                kind = EntryKind.valueOf(lineObj.getValue("kind").jsonPrimitive.content),
                nm = lineObj["nm"]?.jsonPrimitive?.long,
                unit = LineUnit.fromString(lineObj.getValue("unit").jsonPrimitive.content),
                remark = lineObj["remark"]?.jsonPrimitive?.content,
            )
            val want = c.getValue("expect").jsonPrimitive.content
            val got = Sentences.sentenceFor(line)
            if (got != want) {
                fails += "got '$got' want '$want'"
            }
        }
        assertEquals(emptyList(), fails)
    }
}
