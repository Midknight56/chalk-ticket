package com.midknightltd.chalkticket

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.hybridkit.proof.BatchProof
import com.midknightltd.hybridkit.proof.BatchProofPhone
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec P-A4: every golden note in shared/fixtures/golden (the first fitting's note of each file), read through the
 * app's real router (kit BatchProofPhone). Build and run: see android/kit/proof.gradle. One CSV row per call.
 */
@RunWith(AndroidJUnit4::class)
class BatchProofTest {
    @Test fun batch() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use {
            val app = inst.targetContext.applicationContext as ChalkTicketApp
            var core = app.core
            while (core == null) { delay(200); core = app.core }
            val assets = inst.context.assets
            val rows = assets.list("golden").orEmpty().filter { it.endsWith(".json") }.sorted().flatMap { f ->
                val json = assets.open("golden/$f").use { it.readBytes().toString(Charsets.UTF_8) }
                BatchProof.rowsFromJson(json, Features.READ, "fittings.0.note")
            }
            BatchProofPhone.run(inst, InstrumentationRegistry.getArguments(), core.router, core.gate, rows, "chalk-golden")
        }
        Unit
    }
}
