package com.midknightltd.chalkticket.debug

import com.midknightltd.chalkticket.logic.Chunk
import com.midknightltd.chalkticket.logic.Mask
import com.midknightltd.hybridkit.fake.FakeAnswer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Device answers for a batch proof with no model (an emulator, a JVM test): for each golden note, one answer per small
 * chunk, holding the lines of shared/fixtures/model-answers whose quote sits in that chunk. Used once each, in order.
 */
object GoldenFakeAnswers {
    fun of(golden: List<String>, answers: Map<String, String>): List<FakeAnswer> = golden.flatMap { text ->
        val gold = Json.parseToJsonElement(text).jsonObject
        val id = gold.getValue("id").jsonPrimitive.content
        val note = gold.getValue("fittings").jsonArray.first().jsonObject.getValue("note").jsonPrimitive.content
        val lines = answers[id]?.let { Json.parseToJsonElement(it).jsonObject.getValue("fittings").jsonArray.first().jsonObject.getValue("lines").jsonArray }.orEmpty()
        val name = (gold["customer"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        // The prompt holds the note as the app stores it: masked, then normalised.
        Chunk.smallChunks(Chunk.normalizeNote(Mask.mask(note, name))).map { chunk ->
            val mine = lines.filter { l -> chunk.text.contains(l.jsonObject["quote"]?.jsonPrimitive?.content ?: "\u0000") }
            FakeAnswer("read_note", match = chunk.text, side = "device", times = 1, obj = JsonObject(mapOf("lines" to JsonArray(mine))))
        }
    }
}
