package com.midknightltd.chalkticket.logic

import com.midknightltd.chalkticket.ai.CopyAnswer
import com.midknightltd.chalkticket.ai.MAX_LINES
import com.midknightltd.chalkticket.ai.MAX_PRICE_ROWS
import com.midknightltd.chalkticket.ai.PriceLine
import com.midknightltd.chalkticket.ai.PricesAnswer
import com.midknightltd.chalkticket.ai.ReadAnswer
import com.midknightltd.chalkticket.ai.ReadLine
import com.midknightltd.chalkticket.ai.ReadWholeAnswer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-17 (spec 9a) on Android: the Kotlin answer classes the models fill have the wire files' field names, and the caps
 * the code keeps (MAX_LINES, MAX_PRICE_ROWS) are the wire files' maxItems. Then tools/parity_gate.mjs, which also reads
 * the value lists and the Swift types.
 */
class ParityGateTest {
    @Before fun setUp() { TestShared.install(); Shared.clear() }

    private fun wire(name: String) = Shared.json("schemas/ai/$name")
    private fun names(s: KSerializer<*>) = (0 until s.descriptor.elementsCount).map { s.descriptor.getElementName(it) }
    private fun rowFields(name: String, list: String) = wire(name).getValue("properties").jsonObject.getValue(list).jsonObject.getValue("items").jsonObject.getValue("properties").jsonObject.keys.toList()
    private fun max(name: String, list: String) = wire(name).getValue("properties").jsonObject.getValue(list).jsonObject.getValue("maxItems").jsonPrimitive.int

    @Test fun fieldNamesMatchTheWireFiles() {
        assertEquals(listOf("lines"), names(ReadAnswer.serializer()))
        assertEquals(listOf("lines"), names(ReadWholeAnswer.serializer()))
        assertEquals(listOf("rows"), names(PricesAnswer.serializer()))
        assertEquals(listOf("sentences"), names(CopyAnswer.serializer()))
        assertEquals(rowFields("read.wire.json", "lines"), names(ReadLine.serializer()))
        assertEquals(rowFields("read-whole.wire.json", "lines"), names(ReadLine.serializer()))
        assertEquals(rowFields("prices.wire.json", "rows"), names(PriceLine.serializer()))
    }

    @Test fun theCodeCapsAreTheWireSizes() {
        assertEquals(max("read-whole.wire.json", "lines"), MAX_LINES)
        assertEquals(max("prices.wire.json", "rows"), MAX_PRICE_ROWS)
    }

    @Test fun parityGatePasses() {
        val node = System.getenv("PATH").orEmpty().split(File.pathSeparator).flatMap { listOf(File(it, "node.exe"), File(it, "node")) }.firstOrNull { it.isFile }
        assumeTrue("node is not on PATH", node != null)
        val repo = TestShared.dir.absoluteFile.parentFile
        val p = ProcessBuilder(node!!.path, "tools/parity_gate.mjs").directory(repo).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(0, p.waitFor(), out)
        assertTrue(out.contains("parity_gate: PASS"), out)
    }
}
