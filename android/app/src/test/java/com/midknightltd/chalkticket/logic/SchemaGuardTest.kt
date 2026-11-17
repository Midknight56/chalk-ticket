package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SchemaGuardTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val price = """{"schemaVersion":1,"id":"01JD3QYV6M2ZK8X4R5T7W9A1BC","label":"Hem","garment":"any","part":"any","op":"shorten",
        "priceMinor":2000,"currency":"USD","chargeScope":"both","origin":"manual","createdAt":"2026-11-17T21:00:00.000Z","updatedAt":"2026-11-17T21:00:00.000Z"}"""

    @Test fun aGoodRecordHasNoProblems() {
        assertEquals(emptyList(), SchemaGuard.problems("price-row.schema.json", Json.parseToJsonElement(price)))
    }

    @Test fun eachBadFieldIsNamed() {
        val bad = price.replace("\"op\":\"shorten\"", "\"op\":\"stretch\"").replace("\"priceMinor\":2000", "\"priceMinor\":-1")
            .replace("\"origin\":\"manual\",", "").replace("\"label\":\"Hem\"", "\"label\":\"Hem\",\"ticketId\":\"x\"")
        val p = SchemaGuard.problems("price-row.schema.json", Json.parseToJsonElement(bad))
        assertTrue(p.any { it.startsWith("$.op:") }, p.toString())
        assertTrue(p.any { it.startsWith("$.priceMinor: under") }, p.toString())
        assertTrue(p.any { it == "$: origin is missing" }, p.toString())
        assertTrue(p.any { it == "$: ticketId is not allowed" }, p.toString())
    }

    @Test fun refsAndNestedItemsAreChecked() {
        val f = """{"schemaVersion":1,"id":"01JD3QYV6M2ZK8X4R5T7W9A1BC","seq":1,"noteText":"Shorten 2 cm","readBy":"manual","status":"draft",
            "lines":[{"id":"short"}],"remarks":[],"dropped":[],"removedKeys":[],"asymOk":[],"secondReader":{"status":"off","diffs":[]},
            "review":{"noteDigest":"abc","clauses":[]},"createdOn":"android","createdAt":"2026-11-17T21:00:00.000Z","updatedAt":"2026-11-17T21:00:00.000Z"}"""
        val p = SchemaGuard.problems("fitting.schema.json", Json.parseToJsonElement(f))
        assertTrue(p.any { it.startsWith("$.lines[0]") }, p.toString())
        assertTrue(p.any { it == "$.review.noteDigest: shorter than 64" }, p.toString())
    }
}
