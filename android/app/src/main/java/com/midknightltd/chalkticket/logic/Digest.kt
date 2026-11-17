package com.midknightltd.chalkticket.logic

import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

data class CodeLine(
    val key: String,
    val nm: Long? = null,
    val cut: String,
    val priceMinor: Long,
)

data class VersionCodeInput(
    val number: String,
    val n: Int,
    val lines: List<CodeLine>,
    val totalMinor: Long,
)

/** SHA-256, canonical JSON (16.A4) and the version's short code (6j). Pure code, the same on every platform. */
object Digest {
    fun sha256Hex(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun escapeJsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (i in 0 until s.length) {
            val c = s[i]
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code in 0..0x1f) {
                        sb.append(String.format("\\u%04x", c.code))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun canonicalJson(v: Any?): String = when (v) {
        null, is JsonNull -> "null"
        is Boolean -> v.toString()
        is String -> escapeJsonString(v)
        is JsonPrimitive -> {
            if (v.isString) {
                escapeJsonString(v.content)
            } else if (v.content == "true" || v.content == "false") {
                v.content
            } else {
                val d = v.content.toDoubleOrNull()
                val l = v.content.toLongOrNull()
                if (l != null && (d == null || d == l.toDouble())) {
                    l.toString()
                } else {
                    throw IllegalArgumentException("canonicalJson: only whole numbers")
                }
            }
        }
        is Byte, is Short, is Int, is Long -> v.toString()
        is Float, is Double -> {
            val d = (v as Number).toDouble()
            if (d % 1.0 != 0.0 || d > 9007199254740991.0 || d < -9007199254740991.0) {
                throw IllegalArgumentException("canonicalJson: only whole numbers")
            }
            d.toLong().toString()
        }
        is JsonArray -> "[${v.joinToString(",") { canonicalJson(it) }}]"
        is List<*> -> "[${v.joinToString(",") { canonicalJson(it) }}]"
        is Array<*> -> "[${v.joinToString(",") { canonicalJson(it) }}]"
        is JsonObject -> {
            val keys = v.keys.sorted()
            "{${keys.joinToString(",") { k -> "${escapeJsonString(k)}:${canonicalJson(v.getValue(k))}" }}}"
        }
        is Map<*, *> -> {
            val keys = v.keys.filter { v[it] != null }.map { it.toString() }.sorted()
            "{${keys.joinToString(",") { k -> "${escapeJsonString(k)}:${canonicalJson(v[k])}" }}}"
        }
        else -> {
            val elem = runCatching { Json.encodeToJsonElement(v) }.getOrNull()
                ?: throw IllegalArgumentException("canonicalJson: unsupported value $v")
            canonicalJson(elem)
        }
    }

    fun approvalDigest(draft: Any?): String = sha256Hex(canonicalJson(draft))

    fun versionCode(v: VersionCodeInput): String {
        val linesStr = v.lines.joinToString("") { l ->
            "${l.key}=${l.nm ?: 0}:${l.cut}:${l.priceMinor};"
        }
        val text = "${v.number}|${v.n}|$linesStr|${v.totalMinor}"
        return sha256Hex(text).take(4).uppercase()
    }
}
