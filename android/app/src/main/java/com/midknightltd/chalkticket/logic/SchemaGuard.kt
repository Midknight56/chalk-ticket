package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Checks a record against its file in shared/schemas before it goes to the account. The account's rules check only
 * the outer shape, so the nested parts are checked here. It knows the keywords those files use: type, required,
 * properties, additionalProperties, enum, const, minLength, maxLength, minimum, maximum, exclusiveMinimum, items,
 * maxItems and a $ref to another file in the same folder.
 */
object SchemaGuard {
    /** Every problem found, as "path: reason". Empty means the record fits. */
    fun problems(schemaFile: String, value: JsonElement): List<String> {
        val out = mutableListOf<String>()
        check(Shared.json("schemas/$schemaFile"), value, "$", out)
        return out
    }

    private fun check(s: JsonObject, v: JsonElement, at: String, out: MutableList<String>) {
        s["\$ref"]?.let { ref ->
            check(Shared.json("schemas/${ref.jsonPrimitive.content}"), v, at, out)
            return
        }
        s["const"]?.let { if (it != v) out += "$at: must be $it" }
        s["enum"]?.let { e -> if (e.jsonArray.none { it == v }) out += "$at: $v is not one of ${e.jsonArray.size} words" }
        s["type"]?.let { t ->
            val types = if (t is JsonArray) t.map { it.jsonPrimitive.content } else listOf(t.jsonPrimitive.content)
            if (types.none { fits(it, v) }) {
                out += "$at: not ${types.joinToString("|")}"
                return
            }
        }
        when (v) {
            is JsonObject -> {
                val props = s["properties"]?.jsonObject ?: JsonObject(emptyMap())
                s["required"]?.jsonArray?.forEach { k -> if (k.jsonPrimitive.content !in v) out += "$at: ${k.jsonPrimitive.content} is missing" }
                for ((k, child) in v) {
                    val cs = props[k]?.jsonObject
                    if (cs == null) {
                        if (s["additionalProperties"]?.jsonPrimitive?.booleanOrNull == false) out += "$at: $k is not allowed"
                    } else {
                        check(cs, child, "$at.$k", out)
                    }
                }
            }
            is JsonArray -> {
                s["maxItems"]?.jsonPrimitive?.longOrNull?.let { if (v.size > it) out += "$at: more than $it items" }
                s["items"]?.jsonObject?.let { item -> v.forEachIndexed { i, e -> check(item, e, "$at[$i]", out) } }
            }
            is JsonPrimitive -> {
                if (v.isString) {
                    val n = v.content.codePointCount(0, v.content.length)
                    s["minLength"]?.jsonPrimitive?.longOrNull?.let { if (n < it) out += "$at: shorter than $it" }
                    s["maxLength"]?.jsonPrimitive?.longOrNull?.let { if (n > it) out += "$at: longer than $it" }
                } else if (v !is JsonNull) {
                    val d = v.doubleOrNull
                    if (d != null) {
                        s["minimum"]?.jsonPrimitive?.doubleOrNull?.let { if (d < it) out += "$at: under $it" }
                        s["maximum"]?.jsonPrimitive?.doubleOrNull?.let { if (d > it) out += "$at: over $it" }
                        s["exclusiveMinimum"]?.jsonPrimitive?.doubleOrNull?.let { if (d <= it) out += "$at: must be over $it" }
                    }
                }
            }
        }
    }

    private fun fits(type: String, v: JsonElement): Boolean = when (type) {
        "object" -> v is JsonObject
        "array" -> v is JsonArray
        "string" -> v is JsonPrimitive && v.isString
        "boolean" -> v is JsonPrimitive && !v.isString && v.booleanOrNull != null
        "integer" -> v is JsonPrimitive && !v.isString && (v.longOrNull != null || v.doubleOrNull?.let { it == Math.floor(it) && !it.isInfinite() } == true)
        "number" -> v is JsonPrimitive && !v.isString && v.doubleOrNull != null
        "null" -> v is JsonNull
        else -> true
    }
}
