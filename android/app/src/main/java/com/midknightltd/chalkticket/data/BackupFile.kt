package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.SchemaGuard
import com.midknightltd.chalkticket.logic.Shared
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The backup file (spec C 4g), in the shape of shared/schemas/backup.schema.json, the same file web and iPhone write:
 * { schemaVersion, app, exportedAt, includesCustomers, shop, tickets: [{ ticket, fittings, versions }], priceRows,
 * customers }. Each record holds only the keys its schema names. Android files saved before 18 Nov 2026 held
 * { app, schemaVersion, savedAt, workspace }; they still open.
 */
internal object BackupFile {
    private fun keysOf(schema: String): Set<String> = Shared.json("schemas/$schema").getValue("properties").jsonObject.keys

    private fun <T> rec(s: KSerializer<T>, v: T, schema: String): JsonObject {
        val keys = keysOf(schema)
        return JsonObject(StoreJson.encodeToJsonElement(s, v).jsonObject.filterKeys { it in keys })
    }

    private fun fitting(f: StoredFitting): JsonObject {
        val o = rec(StoredFitting.serializer(), f, "fitting.schema.json")
        // As the account form: a fitting with no second reader record says "off".
        return if ("secondReader" in o) o else JsonObject(o + ("secondReader" to JsonObject(mapOf("status" to JsonPrimitive("off"), "diffs" to JsonArray(emptyList())))))
    }

    fun write(w: Workspace, customers: Collection<Customer>, includeCustomers: Boolean, now: String): JsonObject {
        val shop = w.shop ?: error("no shop")
        return buildJsonObject {
            put("schemaVersion", 1)
            put("app", "chalk-ticket")
            put("exportedAt", now)
            put("includesCustomers", includeCustomers)
            put("shop", rec(Shop.serializer(), shop, "shop.schema.json"))
            put("tickets", JsonArray(w.tickets.values.sortedBy { it.createdAt }.map { t ->
                buildJsonObject {
                    // A standard backup holds no customer field or reference (spec C R-18).
                    put("ticket", rec(Ticket.serializer(), if (includeCustomers) t else t.copy(customerRef = null), "ticket.schema.json"))
                    put("fittings", JsonArray(w.fittings[t.id].orEmpty().sortedBy { it.seq }.map { fitting(it) }))
                    put("versions", JsonArray(w.versions[t.id].orEmpty().sortedBy { it.n }.map { rec(Version.serializer(), it, "version.schema.json") }))
                }
            }))
            put("priceRows", JsonArray(w.priceRows.map { rec(PriceRowRec.serializer(), it, "price-row.schema.json") }))
            put("customers", JsonArray(if (includeCustomers) customers.sortedBy { it.createdAt }.map { rec(Customer.serializer(), it, "customer.schema.json") } else emptyList()))
        }
    }

    /** What a file holds once read: the records that fit their schemas, and how many did not. */
    data class Read(val workspace: Workspace, val customers: List<Customer>?, val invalid: Int)

    /** Null when the file is not a Chalk Ticket backup at all. */
    fun read(text: String): Read? {
        val o = runCatching { StoreJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if ((o["app"] as? JsonPrimitive)?.content != "chalk-ticket") return null
        if ((o["schemaVersion"] as? JsonPrimitive)?.intOrNull != 1) return null
        return when {
            o["tickets"] is JsonArray -> readShared(o)
            o["workspace"] is JsonObject -> readOldAndroid(o)
            else -> null
        }
    }

    private fun readOldAndroid(o: JsonObject): Read? {
        val w = runCatching { StoreJson.decodeFromJsonElement(Workspace.serializer(), o.getValue("workspace")) }.getOrNull() ?: return null
        val book = (o["customers"] as? JsonObject)?.let { runCatching { StoreJson.decodeFromJsonElement(CustomerBook.serializer(), it) }.getOrNull() }
        return Read(w, book?.customers?.values?.toList(), 0)
    }

    private fun readShared(o: JsonObject): Read {
        var invalid = 0
        /** The record when it fits its schema and decodes; else it is counted as not valid and skipped (as web). */
        fun <T> take(schema: String, v: JsonElement?, s: KSerializer<T>, extra: Map<String, JsonElement> = emptyMap()): T? {
            val obj = v as? JsonObject
            if (obj == null || SchemaGuard.problems(schema, obj).isNotEmpty()) { invalid++; return null }
            return runCatching { StoreJson.decodeFromJsonElement(s, JsonObject(obj + extra)) }.getOrNull() ?: run { invalid++; null }
        }
        val shop = take("shop.schema.json", o["shop"], Shop.serializer())
        val tickets = mutableMapOf<String, Ticket>()
        val fittings = mutableMapOf<String, List<StoredFitting>>()
        val versions = mutableMapOf<String, List<Version>>()
        for (item in (o["tickets"] as JsonArray)) {
            val x = item as? JsonObject ?: run { invalid++; null } ?: continue
            val t = take("ticket.schema.json", x["ticket"], Ticket.serializer()) ?: continue
            tickets[t.id] = t
            val parent = mapOf("ticketId" to JsonPrimitive(t.id))
            fittings[t.id] = (x["fittings"] as? JsonArray).orEmpty().mapNotNull { take("fitting.schema.json", it, StoredFitting.serializer(), parent) }
            versions[t.id] = (x["versions"] as? JsonArray).orEmpty().mapNotNull { take("version.schema.json", it, Version.serializer(), parent) }
        }
        val prices = (o["priceRows"] as? JsonArray).orEmpty().mapNotNull { take("price-row.schema.json", it, PriceRowRec.serializer()) }
        val withCustomers = (o["includesCustomers"] as? JsonPrimitive)?.content == "true"
        val customers = if (withCustomers) (o["customers"] as? JsonArray).orEmpty().mapNotNull { take("customer.schema.json", it, Customer.serializer()) } else null
        return Read(Workspace(shop = shop, tickets = tickets, fittings = fittings, versions = versions, priceRows = prices), customers, invalid)
    }
}
