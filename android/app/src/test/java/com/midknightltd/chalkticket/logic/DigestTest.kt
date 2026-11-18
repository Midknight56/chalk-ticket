package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-19 (version code) and 16.A4 (digest). Fixtures: shared/fixtures/digest.json, version-code.json.
class DigestTest {
    private val digestFx = TestShared.fixture("digest.json")
    private val vcFx = TestShared.fixture("version-code.json")

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun digestCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(digestFx, "cases")) {
            if (c.containsKey("value")) {
                val value = c.getValue("value")
                val wantCanonical = c.getValue("canonical").jsonPrimitive.content
                val wantSha256 = c.getValue("sha256").jsonPrimitive.content

                val gotCanonical = Digest.canonicalJson(value)
                if (gotCanonical != wantCanonical) {
                    fails += "canonical mismatch: got '$gotCanonical' want '$wantCanonical'"
                }
                val gotSha256 = Digest.sha256Hex(gotCanonical)
                if (gotSha256 != wantSha256) {
                    fails += "sha256 mismatch: got '$gotSha256' want '$wantSha256'"
                }
            } else {
                val text = c.getValue("text").jsonPrimitive.content
                val wantSha256 = c.getValue("sha256").jsonPrimitive.content
                val gotSha256 = Digest.sha256Hex(text)
                if (gotSha256 != wantSha256) {
                    fails += "sha256 of text mismatch: got '$gotSha256' want '$wantSha256'"
                }
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun refusesANumberThatIsNotAWholeNumber() {
        assertFailsWith<IllegalArgumentException> {
            Digest.canonicalJson(mapOf("a" to 1.5))
        }
    }

    @Test
    fun versionCodeCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(vcFx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val number = c.getValue("number").jsonPrimitive.content
            val n = c.getValue("n").jsonPrimitive.int
            val totalMinor = c.getValue("totalMinor").jsonPrimitive.long
            val wantCode = c.getValue("code").jsonPrimitive.content

            val lines = c.getValue("lines").jsonArray.map { item ->
                val o = item.jsonObject
                CodeLine(
                    key = o.getValue("key").jsonPrimitive.content,
                    nm = o["nm"]?.jsonPrimitive?.long,
                    cut = o.getValue("cut").jsonPrimitive.content,
                    priceMinor = o.getValue("priceMinor").jsonPrimitive.long,
                )
            }
            val gotCode = Digest.versionCode(
                VersionCodeInput(number = number, n = n, lines = lines, totalMinor = totalMinor)
            )
            if (gotCode != wantCode) {
                fails += "$name: code got '$gotCode' want '$wantCode'"
            }
        }
        assertEquals(emptyList(), fails)
    }
}
