package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * C12, as web (shared/logic/template.test.ts): the job ticket page is filled the same way on every platform, and the
 * golden data makes the golden page byte for byte.
 */
class TicketHtmlTest {
    private val shared = File(System.getProperty("kit.fixtures") ?: "../../shared/fixtures").parentFile

    private fun o(vararg p: Pair<String, Any?>): JsonObject = JsonObject(p.associate { (k, v) -> k to j(v) })
    private fun j(v: Any?): kotlinx.serialization.json.JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map { j(it) })
        is kotlinx.serialization.json.JsonElement -> v
        else -> error("no")
    }

    @Test fun fillsANameAndEscapesIt() =
        assertEquals("<p>Navy &lt;suit&gt; &amp; &quot;co&quot; &#39;x&#39;</p>", TicketHtml.fill("<p>{{a}}</p>", o("a" to "Navy <suit> & \"co\" 'x'")))

    @Test fun aMissingNameIsEmpty() = assertEquals("[]", TicketHtml.fill("[{{nope}}]", o()))

    @Test fun aListRepeatsWithEachItem() {
        assertEquals("<a><b>", TicketHtml.fill("{{#xs}}<{{.}}>{{/xs}}", o("xs" to listOf("a", "b"))))
        assertEquals("[1][2]", TicketHtml.fill("{{#rows}}[{{k}}]{{/rows}}", o("rows" to listOf(o("k" to 1), o("k" to 2)))))
    }

    @Test fun aValueShowsItsPartOnceAndEmptyShowsNothing() {
        assertEquals("yes x", TicketHtml.fill("{{#a}}yes {{a}}{{/a}}", o("a" to "x")))
        for (a in listOf<Any?>("", false, emptyList<String>(), null)) assertEquals("", TicketHtml.fill("{{#a}}yes{{/a}}", o("a" to a)), "$a")
        assertEquals("", TicketHtml.fill("{{#a}}yes{{/a}}", o()))
    }

    @Test fun anInvertedPartShowsOnlyWhenEmpty() {
        assertEquals("none", TicketHtml.fill("{{^a}}none{{/a}}", o("a" to "")))
        assertEquals("", TicketHtml.fill("{{^a}}none{{/a}}", o("a" to "x")))
    }

    @Test fun insideAListANameNotOnTheItemComesFromOutside() =
        assertEquals("1cm 2cm ", TicketHtml.fill("{{#rows}}{{k}}{{unit}} {{/rows}}", o("unit" to "cm", "rows" to listOf(o("k" to 1), o("k" to 2)))))

    @Test fun aPartInsideAPartOfAnotherNameWorks() =
        assertEquals("<h>Notes</h>-a-b", TicketHtml.fill("{{#t}}<h>{{t}}</h>{{#xs}}-{{.}}{{/xs}}{{/t}}", o("t" to "Notes", "xs" to listOf("a", "b"))))

    @Test fun theJobTicketFilledFromTheGoldenDataIsTheGoldenPage() {
        val tpl = File(shared, "ticket-template/ticket.html").readText()
        val data = Json.parseToJsonElement(File(shared, "fixtures/ticket/data.json").readText()).jsonObject
        assertEquals(File(shared, "fixtures/ticket/filled.html").readText(), TicketHtml.fill(tpl, data))
    }

    @Test fun sixtyLinesFillSixtyRowsEachLineOnce() { // R-45, as web shared/logic/template.test.ts
        val tpl = File(shared, "ticket-template/ticket.html").readText()
        val data = Json.parseToJsonElement(File(shared, "fixtures/ticket/long-60.json").readText()).jsonObject
        val html = TicketHtml.fill(tpl, data)
        assertEquals(60, Regex("""<div class="row"><span class="c part">""").findAll(html).count())
        for (i in 1..60) assertEquals(1, html.split("row ${i.toString().padStart(2, '0')}<").size - 1, "row $i")
    }

    @Test fun eachLineOfWorkIsOneBlockAPageBreakNeverCuts() { // 28.7, as web shared/logic/template.test.ts
        val tpl = File(shared, "ticket-template/ticket.html").readText()
        assertFalse(Regex("""<(table|tr|td|th)\b""").containsMatchIn(tpl), "no table row on the page")
        val rule = Regex("""\n\.row \{([^}]*)\}""").find(tpl)?.groupValues?.get(1) ?: ""
        assertTrue(rule.contains("break-inside: avoid;"), "row keeps whole: $rule")
        assertTrue(rule.contains("page-break-inside: avoid;"), "row keeps whole (older engines): $rule")
        assertTrue(Regex("""\{\{#rows\}\}<div class="row">.*</div>\n\{\{/rows\}\}""").containsMatchIn(tpl), "each row is one block")
    }
}
