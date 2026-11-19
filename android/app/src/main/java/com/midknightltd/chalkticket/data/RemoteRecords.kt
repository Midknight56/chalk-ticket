package com.midknightltd.chalkticket.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject

/** One account record that failed its schema or did not decode (spec C 3655). Its raw JSON is kept for "Export". */
data class BadRecord(val path: String, val kind: String, val json: String, val problems: List<String>)

/**
 * Spec C 3655: records read from the account are checked against their schema, as writes are. A record that fails never
 * reaches the workspace, approval or the ticket page; it goes to the "Cannot open this record" view with an export.
 */
object RemoteRecords {
    /** The record when it fits [kind]'s schema and decodes; else null, and a [BadRecord] is added to [bad]. */
    fun <T> check(kind: String, path: String, raw: JsonObject, s: KSerializer<T>, bad: MutableList<BadRecord>): T? {
        val problems = when (val r = CloudShape.shape(kind, raw)) {
            is CloudShape.Result.Ok -> emptyList()
            is CloudShape.Result.Bad -> r.problems
        }
        val value = if (problems.isEmpty()) runCatching { StoreJson.decodeFromJsonElement(s, raw) }.getOrNull() else null
        if (value == null) bad += BadRecord(path, kind, raw.toString(), problems.ifEmpty { listOf("does not decode") })
        return value
    }
}
