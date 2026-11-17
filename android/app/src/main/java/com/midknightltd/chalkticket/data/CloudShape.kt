package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.SchemaGuard
import com.midknightltd.chalkticket.logic.Shared
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The account form of each record: only the keys its schema names, checked by [SchemaGuard] before the write. */
object CloudShape {
    /** The top level keys the account's rules want as a timestamp, not as text. */
    val TIME_KEYS = setOf("createdAt", "updatedAt", "pickedUpAt", "readAt", "confirmedAt", "approvedAt", "customerAgreedAt", "startedAt", "finishedAt")

    fun schemaFor(kind: String): String = when (kind) {
        "shop" -> "shop.schema.json"
        "ticket" -> "ticket.schema.json"
        "fitting" -> "fitting.schema.json"
        "version" -> "version.schema.json"
        "price" -> "price-row.schema.json"
        else -> error("no schema for $kind")
    }

    sealed interface Result {
        data class Ok(val data: JsonObject) : Result
        data class Bad(val problems: List<String>) : Result
    }

    fun shape(kind: String, raw: JsonObject): Result {
        val file = schemaFor(kind)
        val keys = Shared.json("schemas/$file").getValue("properties").jsonObject.keys
        var o = JsonObject(raw.filterKeys { it in keys })
        if (kind == "fitting") {
            val extra = buildMap {
                if ("secondReader" !in o) put("secondReader", JsonObject(mapOf("status" to JsonPrimitive("off"), "diffs" to JsonArray(emptyList()))))
            }
            o = JsonObject(o + extra)
        }
        val problems = SchemaGuard.problems(file, o)
        return if (problems.isEmpty()) Result.Ok(o) else Result.Bad(problems)
    }
}
