package com.midknightltd.chalkticket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Env
import com.midknightltd.chalkticket.data.FileJobStore
import com.midknightltd.chalkticket.data.FileStore
import com.midknightltd.chalkticket.data.FirestoreAccount
import com.midknightltd.chalkticket.debug.DebugHook
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.ui.ChalkApp
import com.midknightltd.hybridkit.ai.FirebaseEngine
import com.midknightltd.hybridkit.base.AndroidSignal
import com.midknightltd.hybridkit.base.KitFirebase
import com.google.firebase.appcheck.appCheck
import kotlinx.coroutines.tasks.await
import com.midknightltd.hybridkit.core.Clock
import com.midknightltd.hybridkit.core.PrefsKeyValueStore
import com.midknightltd.hybridkit.gate.FirebaseDeviceControl
import com.midknightltd.hybridkit.ledger.FileLedgerStore
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        com.midknightltd.chalkticket.ui.Faces.load(assets) // Zilla Slab, Inter, IBM Plex Mono from shared/fonts
        val core = DebugHook.core(this, lifecycleScope) ?: realCore()
        // The palette follows the phone's light or dark setting. A change recreates the activity, so this runs again.
        com.midknightltd.chalkticket.ui.Tokens.dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        setContent { ChalkApp(core) }
    }

    private fun realCore(): Core {
        val app = application as ChalkTicketApp
        return app.core ?: run {
            // Remote Config starts from the shared defaults; "cloud_enabled" stays off until a fresh fetch says on.
            val defaults: Map<String, Any> = buildMap {
                Shared.json("rules/models.allow.json")["defaults"]?.jsonObject?.forEach { (k, v) -> put(k, v.jsonPrimitive.content) }
                put("cloud_enabled", "false")
            }
            val kit = KitFirebase(applicationContext, BuildConfig.DEBUG, defaults).also { it.start() }
            if (BuildConfig.DEBUG) com.midknightltd.chalkticket.data.RunTrace.sink = { android.util.Log.w("ChalkRun", it) }
            val engine = FirebaseEngine()
            val prefs = PrefsKeyValueStore(applicationContext)
            val deviceId = prefs.getString("device.id") ?: UUID.randomUUID().toString().also { prefs.putString("device.id", it) }
            val local = noBackupFilesDir
            Core(
                Env(
                    store = FileStore(local),
                    account = FirestoreAccount(kit),
                    engine = engine,
                    deviceControl = FirebaseDeviceControl(engine),
                    prefs = prefs,
                    signal = AndroidSignal(applicationContext),
                    configValue = { kit.configValue(it) },
                    refreshConfig = { kit.refreshConfig() },
                    ledgerStore = FileLedgerStore(File(local, "local/ledger.json")),
                    jobStore = FileJobStore(File(local, "local/jobs.json")),
                    clock = Clock { System.currentTimeMillis() },
                    deviceId = deviceId,
                    scope = app.scope,
                    strictEvents = BuildConfig.DEBUG,
                    wipeDevice = { com.midknightltd.chalkticket.data.DeviceWipe.run(applicationContext) },
                    localCache = kit,
                    // Kit ac38d71: after an App Check or sign in refusal, a fresh App Check token and a sign in check.
                    refreshAuth = {
                        runCatching { com.google.firebase.Firebase.appCheck.getAppCheckToken(true).await() }
                        kit.ensureSignedIn(true)
                    },
                ),
            ).also { app.core = it }
        }
    }
}
