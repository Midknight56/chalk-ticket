package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.CopyResult
import com.midknightltd.chalkticket.data.Customer
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.data.copyIn
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * R-17 (spec 16.A6, E14; D8): the customer copy (C7) sends only the code built sentences of the version. A remark in
 * the note that names a person, the customer's name, the ticket number and the prices never enter the model request.
 */
class CopyRemarkPrivacyTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aRemarkThatNamesAPersonNeverGoesUpInTheCopy() = runBlocking {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Default), FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = listOf(FakeAnswer(feature = Features.COPY, text = """{"sentences":["Tomar en cintura 3 cm.","Acortar el bajo izquierdo 2 cm."]}""")),
        )
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        core.start()
        Seed.shop(core)
        Seed.prices(core)
        val customer = Customer(core.newId(), "Dana Reyes", "555 0142", null, core.now(), core.now())
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false, customer = customer))!!
        val number = core.workspace.value.tickets.getValue(id).number
        val note = "Shorten left leg 2 cm. Take in waist 3 cm. Marta Quinn will collect it on Friday."
        val f = core.newFitting(id, note, "mixed")!!
        val clauses = f.review!!.clauses
        fun at(q: String) = note.indexOf(q).let { s -> clauses.filter { s >= it.start && s < it.end }.map { it.id } }
        core.upsertLine(id, f.id, Seed.line(core, note, "Shorten left leg 2 cm", Part.leg_hem, Op.shorten, Side.left, 2, LineOrigin.manual, at("Shorten left leg 2 cm")))
        core.upsertLine(id, f.id, Seed.line(core, note, "Take in waist 3 cm", Part.waist, Op.take_in, Side.none, 3, LineOrigin.manual, at("Take in waist 3 cm")))
        core.markRemark(id, f.id, core.workspace.value.fittings[id]!!.first { it.id == f.id }.review!!.clauses.last().id)
        assertTrue(core.confirmLines(id, f.id), "confirmed")
        val cuts = core.sheetLines(id).filter { it.isShorten }.associate { it.key to "cut" }
        core.approve(id, core.newId(), cuts, emptyMap(), customerAgreed = true, secondReader = "off")!!
        val r = core.copyIn(id, "es")
        assertTrue(r is CopyResult.Ready, "the copy is made: $r calls=" + w.engine.calls.map { it.spec.toString().take(80) + " :: " + it.prompt.takeLast(400) })
        val sent = w.engine.calls.filter { it.spec.feature == Features.COPY }.map { it.prompt }
        assertTrue(sent.isNotEmpty(), "the copy went to the model: ${w.engine.calls.map { it.spec }}")
        for (p in sent) {
            for (bad in listOf("Marta", "Quinn", "Friday", "Dana", "Reyes", "555 0142", number, "18.00", "25.00", "$")) {
                assertTrue(bad !in p, "\"$bad\" is not in the copy request:\n$p")
            }
        }
        assertTrue(sent.any { "Shorten" in it || "2 cm" in it }, "the code built sentences did go up")
    }
}
