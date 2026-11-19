package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * C12: fills shared/ticket-template/ticket.html, the same way as web (shared/logic/template.ts). {{name}} is escaped
 * text. {{#name}}...{{/name}}: a list repeats the part once per item, any other value that is not empty shows it once.
 * {{^name}}...{{/name}} shows the part only when the value is empty. {{.}} is the list item. A name not found on the
 * item is looked up outside it. Nothing else: no script, no raw HTML.
 */
object TicketHtml {
    private val tag = Regex("""\{\{([#^]?)\s*([\w.]+)\s*\}\}""")
    private val anyTag = Regex("""\{\{([#^/])\s*([\w.]+)\s*\}\}""")

    fun fill(template: String, data: JsonObject): String = render(template, listOf(data))

    private fun esc(s: String): String = buildString {
        for (c in s) append(when (c) { '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"; '\'' -> "&#39;"; else -> c.toString() })
    }

    private fun lookup(stack: List<JsonElement>, name: String): JsonElement? {
        if (name == ".") return stack.last()
        for (c in stack.asReversed()) if (c is JsonObject && name in c) return c[name]
        return null
    }

    private fun empty(v: JsonElement?): Boolean = when (v) {
        null, JsonNull -> true
        is JsonArray -> v.isEmpty()
        is JsonPrimitive -> if (v.isString) v.content.isEmpty() else v.content == "false"
        else -> false
    }

    /** Where the {{/name}} that closes a part opened before [from] starts, and the index just past it. */
    private fun close(t: String, name: String, from: Int): IntRange {
        var depth = 1
        for (m in anyTag.findAll(t, from)) {
            if (m.groupValues[2] != name) continue
            if (m.groupValues[1] == "/") { if (--depth == 0) return m.range } else depth++
        }
        error("ticket template: {{$name}} is not closed")
    }

    private fun render(t: String, stack: List<JsonElement>): String {
        val out = StringBuilder()
        var i = 0
        while (true) {
            val m = tag.find(t, i) ?: break
            out.append(t, i, m.range.first)
            val kind = m.groupValues[1]
            val name = m.groupValues[2]
            val v = lookup(stack, name)
            if (kind.isEmpty()) {
                if (v is JsonPrimitive && !empty(v)) out.append(esc(v.content))
                i = m.range.last + 1
                continue
            }
            val c = close(t, name, m.range.last + 1)
            val body = t.substring(m.range.last + 1, c.first)
            when {
                kind == "^" -> if (empty(v)) out.append(render(body, stack))
                v is JsonArray -> v.forEach { out.append(render(body, stack + it)) }
                !empty(v) -> out.append(render(body, stack + v!!))
            }
            i = c.last + 1
        }
        out.append(t, i, t.length)
        return out.toString()
    }
}
