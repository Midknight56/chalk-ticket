package com.midknightltd.chalkticket

import android.app.Instrumentation
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.chalkticket.data.GoldenProof
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.debug.GoldenFakeAnswers
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The batch proof on a phone or emulator with no device model (debug build only): the device's answers are the model
 * answers (shared/fixtures/model-answers), so the pipe and the score columns are proved where Gemini Nano is missing.
 * Writes <app external files>/proof/chalk-golden-fake.csv.
 */
@RunWith(AndroidJUnit4::class)
class GoldenProofFakeTest {
    @Test fun theProofPipeScoresTheModelAnswers() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val assets = inst.context.assets
        val golden = assets.list("golden").orEmpty().filter { it.endsWith(".json") }.sorted().map { f -> assets.open("golden/$f").use { it.readBytes().toString(Charsets.UTF_8) } }
        val answers = assets.list("model-answers").orEmpty().filter { it.endsWith(".json") }.associate { f -> f.removeSuffix(".json") to assets.open("model-answers/$f").use { it.readBytes().toString(Charsets.UTF_8) } }
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Default), FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
            answers = GoldenFakeAnswers.of(golden, answers), config = mutableMapOf("cloud_enabled" to "false", "second_reader_enabled" to "false"),
        )
        w.core.start(); w.core.gate.refresh()
        assertTrue(w.core.startShop("cm", "USD"))
        val rows = GoldenProof.readAll(w.core, golden)
        val csv = GoldenProof.csv(rows)
        val file = File(File(inst.targetContext.getExternalFilesDir(null), "proof").also { it.mkdirs() }, "chalk-golden-fake.csv")
        file.writeText(csv)
        inst.sendStatus(2, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "file $file\n$csv") })
        assertEquals(golden.size, rows.size)
        assertTrue(rows.all { it.source == "device" })
        assertEquals("100.0", csv.lines().first { it.startsWith("ALL,") }.split(',')[9])
    }
}
