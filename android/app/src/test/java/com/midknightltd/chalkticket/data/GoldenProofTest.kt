package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.debug.GoldenFakeAnswers
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The batch proof's pipe (spec P-A4) with the model answers as the device's answers: every golden note is read through
 * the app's prompt, schema and read check, pinned to the device, and scored with 9g. Prints the CSV.
 */
class GoldenProofTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun everyGoldenNoteIsReadOnTheDeviceAndScored() = runBlocking {
        val dir = File(TestShared.dir, "fixtures")
        val golden = File(dir, "golden").listFiles { f -> f.name.endsWith(".json") }!!.sortedBy { it.name }.map { it.readText(Charsets.UTF_8) }
        val answers = File(dir, "model-answers").listFiles { f -> f.name.endsWith(".json") }!!.associate { it.name.removeSuffix(".json") to it.readText(Charsets.UTF_8) }
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Default), FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = GoldenFakeAnswers.of(golden, answers), config = mutableMapOf("cloud_enabled" to "false", "second_reader_enabled" to "false"),
        )
        w.core.start(); w.core.gate.refresh()
        assertTrue(w.core.startShop("cm", "USD"))
        val rows = GoldenProof.readAll(w.core, golden)
        val csv = GoldenProof.csv(rows)
        println(csv)
        assertEquals(golden.size, rows.size)
        assertTrue(rows.all { it.source == "device" }, "every note read on the device: ${rows.filter { it.source != "device" }.map { it.id + ":" + it.source + ":" + it.error }}")
        assertTrue(w.engine.calls.none { it.spec.mode.name.contains("CLOUD") }, "no call went to the cloud")
        assertEquals(GoldenProof.HEADER, csv.lines().first())
        val all = csv.lines().first { it.startsWith("ALL,") }.split(',')
        assertTrue(all[9].toDouble() >= 95.0, "the model answers score at least the 9g bar: ${all.joinToString(",")}")
    }
}
