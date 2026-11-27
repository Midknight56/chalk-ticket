package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.*
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.failureText
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.core.Side as ReadSide
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(Parameterized::class)
class PhoneReplayBankTest(private val id: String, private val entry: JsonObject) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun entries(): List<Array<Any>> = Json.parseToJsonElement(
            TestShared.dir.resolve("fixtures/phone-replay-bank.json").readText(),
        ).jsonArray.map { row -> arrayOf(row.jsonObject.text("id"), row.jsonObject) }
    }

    @Test fun replaysSavedAnswers() = runTest {
        TestShared.install()
        val feature = when (entry.text("read")) {
            "c1_read" -> Features.READ
            "c7_copy" -> Features.COPY
            else -> error("Unknown read for $id")
        }
        val replies = entry.getValue("raw").jsonArray.map { raw ->
            if (raw is JsonPrimitive && raw.isString) FakeAnswer(feature, text = raw.content, times = 1)
            else FakeAnswer(feature, obj = raw.jsonObject, times = 1)
        }
        val world = DebugWorld(
            scope = backgroundScope,
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true, online = false),
            config = mutableMapOf(),
            online = false,
            answers = replies,
        )
        val core = world.core
        assertTrue(core.startShop(entry.text("unit"), "USD"))
        core.updateShop { it.copy(deviceOnly = true) }
        core.gate.refresh()
        val ticket = assertNotNull(core.createTicket(Core.TicketDraft(
            core.newNumber(), entry.text("garment"), "", core.env.today(), rush = false,
        )))
        val shown = if (feature == Features.READ) replayNote(core, ticket) else replayCopy(core, ticket)
        assertEquals(entry.getValue("shown").jsonObject.getValue("android"), shown, id)
        val expectedCalls = if (id == "s3-note-emoji") 1 else replies.size
        assertEquals(List(expectedCalls) { feature to Mode.ONLY_ON_DEVICE },
            world.engine.calls.map { it.spec.feature to it.spec.mode }, id)
    }

    private suspend fun replayNote(core: Core, ticket: String): JsonObject {
        val draft = assertNotNull(core.readNote(ticket, entry.text("input")))
        val progress = core.reads.first { it[ticket]?.running == false }.getValue(ticket)
        val fitting = core.workspace.value.fittings.getValue(ticket).single { it.id == draft.id }

        return buildJsonObject {
            put("lines", JsonArray(fitting.lines.map { line ->
                val fields = StoreJson.encodeToJsonElement(line).jsonObject
                JsonObject(fields - setOf("id", "sourceClauseIds"))
            }))
            put("dropped", StoreJson.encodeToJsonElement(fitting.dropped))
            put("readBy", fitting.readBy)
            val message = progress.lastFailure?.let(::failureText)
                ?: if (fitting.lines.isEmpty()) S("s6.empty") else ""
            put("message", message)
        }
    }

    private suspend fun replayCopy(core: Core, ticket: String): JsonObject {
        val fitting = assertNotNull(core.addByHand(ticket, ""))
        for (item in entry.getValue("lines").jsonArray) {
            val spec = item.jsonObject
            val unit = LineUnit.fromString(spec["unit"]?.jsonPrimitive?.content ?: "none")
            val inputText = spec["amount"]?.jsonPrimitive?.content
            val amount = inputText?.let { assertIs<FieldResult.Ok>(Units.parseAmountField(it)).value }
            val nm = amount?.let { Units.nmOf(it, if (unit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN).nm }
            assertTrue(core.upsertLine(ticket, fitting.id, Line(
                id = core.newId(), part = Part.fromString(spec.text("part")), op = Op.fromString(spec.text("op")),
                side = Side.fromString(spec.text("side")), unit = unit, inputText = inputText,
                basis = spec["basis"]?.jsonPrimitive?.content?.let(Basis::fromString) ?: Basis.unstated,
                amount = amount?.let { it.num.toDouble() / it.den }, nm = nm, origin = LineOrigin.manual,
                quoteStart = -1, quoteEnd = -1,
            )))
        }
        assertTrue(core.confirmLines(ticket, fitting.id))
        val result = assertIs<CopyResult.Ready>(core.copyIn(ticket, entry.text("language")))
        assertEquals(ReadSide.DEVICE, result.side)
        return buildJsonObject {
            put("source", StoreJson.encodeToJsonElement(core.sheetLines(ticket).map { it.sentence }))
            put("sentences", StoreJson.encodeToJsonElement(result.sentences))
        }
    }
}

private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content
