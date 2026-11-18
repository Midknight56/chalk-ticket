package com.midknightltd.chalkticket

import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.chalkticket.data.GoldenProof
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec P-A4: every golden note in shared/fixtures/golden (the first fitting's note of each file) read the way the app
 * reads a note on the device (Core.proofRead: the app's small chunks, read prompt, schema and read check, every call
 * pinned to the device model), then scored against its labels with the 9g field score (GoldenScore). Build and run:
 * see android/kit/proof.gradle. Arguments: `only` (row ids, comma separated) and `limit` (first N).
 * Output: one CSV row per note plus an ALL row, in the am instrument output, in logcat (tag BatchProof), and in
 * <app external files>/proof/chalk-golden.csv.
 */
@RunWith(AndroidJUnit4::class)
class BatchProofTest {
    @Test fun batch() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        ActivityScenario.launch(MainActivity::class.java).use {
            val app = inst.targetContext.applicationContext as ChalkTicketApp
            var core = app.core
            while (core == null) { delay(200); core = app.core }
            val assets = inst.context.assets
            val only = args.getString("only")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            var names = assets.list("golden").orEmpty().filter { it.endsWith(".json") }.sorted()
            if (only != null) names = names.filter { it.removeSuffix(".json") in only }
            args.getString("limit")?.toIntOrNull()?.let { names = names.take(it) }
            val files = names.map { f -> assets.open("golden/$f").use { it.readBytes().toString(Charsets.UTF_8) } }
            // The gate reads the model state when the app starts; give it time before the first device call.
            val readyBy = System.currentTimeMillis() + 30_000
            while (!core.gate.isReady && System.currentTimeMillis() < readyBy) delay(500)
            if (core.shop == null) core.startShop("cm", "USD")
            status(inst, "BatchProof chalk-golden: ${files.size} notes, model ready ${core.gate.isReady}\n")
            val rows = GoldenProof.readAll(core, files) { r ->
                Log.i(TAG, GoldenProof.csvLine(r))
                status(inst, GoldenProof.csvLine(r) + "\n")
            }
            val csv = GoldenProof.csv(rows)
            val file = File(File(inst.targetContext.getExternalFilesDir(null), "proof").also { it.mkdirs() }, "chalk-golden.csv")
            file.writeText(csv)
            status(inst, "BatchProof chalk-golden: file $file\n$csv")
            Log.i(TAG, "chalk-golden end rows=${rows.size} file=$file")
        }
        Unit
    }

    private fun status(inst: Instrumentation, text: String) =
        inst.sendStatus(2, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, text) })

    private companion object { const val TAG = "BatchProof" }
}
