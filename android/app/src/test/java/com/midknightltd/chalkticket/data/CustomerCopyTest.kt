package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side as LogicSide
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.chalkticket.ui.CopyDict
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.copyShareText
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeCall
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CustomerCopyTest {

    @Before
    fun setUp() {
        TestShared.install()
    }

    private fun answers() = listOf(
        FakeAnswer(
            feature = Features.COPY,
            text = """{"sentences":["Tomar en cintura 3 cm.","Acortar el bajo izquierdo 2 cm."]}""",
            times = 0,
        ),
    )

    private fun world(
        online: Boolean = true,
        cloud: Boolean = true,
        deviceStatus: DeviceStatus = DeviceStatus.AVAILABLE,
        answers: List<FakeAnswer> = answers(),
    ) = DebugWorld(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        device = FakeDeviceControl(status = deviceStatus),
        world = FakeWorld(deviceAvailable = deviceStatus == DeviceStatus.AVAILABLE, online = online),
        online = online,
        config = mutableMapOf("cloud_enabled" to "$cloud"),
        answers = answers,
    ).also {
        it.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        kotlinx.coroutines.runBlocking {
            it.core.start()
            it.core.gate.refresh()
        }
    }

    private suspend fun ticketWithTwoLines(core: Core): String {
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, "Take in waist 3 cm. Shorten left leg 2 cm.")!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.waist, op = Op.take_in, side = LogicSide.none, amount = 3.0, inputText = "3",
            nm = Units.nmOf(Rational(3, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = Basis.additional,
            quote = "Take in waist 3 cm", quoteStart = 0, quoteEnd = 18, status = LineStatus.confirmed, origin = LineOrigin.manual,
        ))
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = LogicSide.left, amount = 2.0, inputText = "2",
            nm = Units.nmOf(Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = Basis.additional,
            quote = "Shorten left leg 2 cm", quoteStart = 20, quoteEnd = 41, status = LineStatus.confirmed, origin = LineOrigin.manual,
        ))
        core.confirmLines(id, f.id)
        return id
    }

    private fun calls(w: DebugWorld): List<FakeCall> = synchronized(w.engine) { w.engine.calls.toList() }

    @Test
    fun copyFeatureModeIsPreferInCloud() {
        val w = world()
        assertEquals(Mode.PREFER_IN_CLOUD, w.core.router.feature(Features.COPY).mode)
    }

    @Test
    fun cloudCopySuccessReturnsSideCloud() = runTest {
        val w = world()
        val tId = ticketWithTwoLines(w.core)

        val res = w.core.copyIn(tId, "es")
        assertIs<CopyResult.Ready>(res)
        assertEquals(Side.CLOUD, res.side)
        assertEquals(listOf("Tomar en cintura 3 cm.", "Acortar el bajo izquierdo 2 cm."), res.sentences)
        // 2 sentences fit in one cloud call (< 6)
        assertEquals(1, calls(w).filter { it.spec.feature == Features.COPY }.size)
    }

    /** A phone model writes markdown ("**Tomar**"); the customer copy is plain text (kit plainAnswer). */
    @Test
    fun theCopysSentencesArePlain() = runTest {
        val marked = FakeAnswer(feature = Features.COPY, text = """{"sentences":["**Tomar** en cintura 3 cm.","Acortar el _bajo_ izquierdo 2 cm."]}""", times = 0)
        val w = world(answers = listOf(marked))
        val res = w.core.copyIn(ticketWithTwoLines(w.core), "es")
        assertIs<CopyResult.Ready>(res)
        assertEquals(listOf("Tomar en cintura 3 cm.", "Acortar el bajo izquierdo 2 cm."), res.sentences)
    }

    @Test
    fun noDeviceFallbackAfterCloudAnswerFailsCheck() = runTest {
        // Cloud returns an answer that fails check (numbers changed)
        val badCloud = listOf(
            FakeAnswer(
                feature = Features.COPY,
                text = """{"sentences":["Tomar en cintura 99 cm.","Acortar el bajo izquierdo 99 cm."]}""",
                times = 0,
            )
        )
        val w = world(answers = badCloud)
        val tId = ticketWithTwoLines(w.core)

        val res = w.core.copyIn(tId, "es")
        assertIs<CopyResult.Failed>(res)
        // Cloud answered, so no device fallback
        val deviceCalls = calls(w).filter { it.spec.feature == Features.COPY && it.spec.mode == Mode.ONLY_ON_DEVICE }
        assertTrue(deviceCalls.isEmpty(), "Should not fall back to device after cloud answer")
    }

    @Test
    fun fallbackToDeviceOnNoSignalOneSentencePerCall() = runTest {
        val deviceAnswers = listOf(
            FakeAnswer(
                feature = Features.COPY,
                text = """{"sentences":["Tomar en cintura 3 cm."]}""",
                match = "waist",
                times = 0,
            ),
            FakeAnswer(
                feature = Features.COPY,
                text = """{"sentences":["Acortar el bajo izquierdo 2 cm."]}""",
                match = "leg",
                times = 0,
            ),
        )
        // Offline -> cloud cannot run, but device is ready -> falls back to device 1 sentence at a time
        val w = world(online = false, answers = deviceAnswers)
        val tId = ticketWithTwoLines(w.core)

        val res = w.core.copyIn(tId, "es")
        assertIs<CopyResult.Ready>(res)
        assertEquals(Side.DEVICE, res.side)
        assertEquals(listOf("Tomar en cintura 3 cm.", "Acortar el bajo izquierdo 2 cm."), res.sentences)
        // Device chunk size is 1 sentence per call, so 2 calls
        val copyCalls = calls(w).filter { it.spec.feature == Features.COPY }
        assertEquals(2, copyCalls.size)
    }

    @Test
    fun deviceOnlyWhenShopDeviceOnly() = runTest {
        val deviceAnswers = listOf(
            FakeAnswer(
                feature = Features.COPY,
                text = """{"sentences":["Tomar en cintura 3 cm."]}""",
                match = "waist",
                times = 0,
            ),
            FakeAnswer(
                feature = Features.COPY,
                text = """{"sentences":["Acortar el bajo izquierdo 2 cm."]}""",
                match = "leg",
                times = 0,
            ),
        )
        val w = world(online = true, answers = deviceAnswers)
        val tId = ticketWithTwoLines(w.core)
        w.core.updateShop { it.copy(deviceOnly = true) }

        val res = w.core.copyIn(tId, "es")
        assertIs<CopyResult.Ready>(res)
        assertEquals(Side.DEVICE, res.side)
        assertEquals(listOf("Tomar en cintura 3 cm.", "Acortar el bajo izquierdo 2 cm."), res.sentences)
        // 1 sentence per call on device
        val copyCalls = calls(w).filter { it.spec.feature == Features.COPY }
        assertEquals(2, copyCalls.size)
        assertTrue(copyCalls.all { it.spec.mode == Mode.ONLY_ON_DEVICE })
    }

    @Test
    fun backupFailedStringMatchesWeb() {
        assertEquals("Could not save the backup.", S("s15.backupFailed"))
    }

    @Test
    fun deviceCopyTimeoutHasItsOwnOutcomeOnEitherAttempt() = runTest {
        for (invalidFirst in listOf(false, true)) {
            val scripted = buildList {
                if (invalidFirst) add(FakeAnswer(
                    feature = Features.COPY,
                    text = """{"sentences":["Tomar en cintura 99 cm."]}""",
                    times = 1,
                ))
                add(FakeAnswer(feature = Features.COPY, error = "timeout"))
            }
            val w = world(online = false, answers = scripted)
            val ticket = ticketWithTwoLines(w.core)
            val result = w.core.copyIn(ticket, "es")
            assertEquals(CopyResult.DeviceTimeout, result)
            assertEquals(if (invalidFirst) 2 else 1, calls(w).count { it.spec.feature == Features.COPY })
            assertEquals("This device could not read it. Try again or type it.", CopyDict.of("en").fixed["deviceTimeout"])
            val shared = copyShareText(w.core, ticket, "es", result, typedExplanation = "Mi explicación.")
            assertTrue("Mi explicación." in shared)
            assertTrue(w.core.sheetLines(ticket).all { it.sentence in shared })
        }
    }

    @Test
    fun checkCopyLogicMatchesSharedRules() {
        val en = listOf("Shorten the left leg hem by 2 cm.", "Take in the waist by 1.5 cm.")
        // Faithful translation with decimal comma passes
        assertIs<CopyCheck.Ok>(checkCopy(en, listOf("Acortar el bajo izquierdo 2 cm.", "Estrechar la cintura 1,5 cm.")))
        // Wrong count fails
        val countFail = checkCopy(en, listOf("Acortar 2 cm."))
        assertIs<CopyCheck.Failed>(countFail)
        assertEquals("count", countFail.reason)
        // Changed numbers fails
        val numFail = checkCopy(en, listOf("Acortar el bajo izquierdo 3 cm.", "Estrechar la cintura 1,5 cm."))
        assertIs<CopyCheck.Failed>(numFail)
        assertEquals("numbers", numFail.reason)
        // Lost unit fails
        val unitFail = checkCopy(en, listOf("Acortar el bajo izquierdo 2.", "Estrechar la cintura 1,5 cm."))
        assertIs<CopyCheck.Failed>(unitFail)
        assertEquals("unit", unitFail.reason)
        // Empty sentence fails
        val emptyFail = checkCopy(en, listOf("   ", "Estrechar la cintura 1,5 cm."))
        assertIs<CopyCheck.Failed>(emptyFail)
        assertEquals("empty", emptyFail.reason)
    }
}
