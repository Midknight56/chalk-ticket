package com.midknightltd.chalkticket.debug

import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Env
import com.midknightltd.chalkticket.data.LocalOnlyAccount
import com.midknightltd.chalkticket.data.MemoryStore
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.core.Clock
import com.midknightltd.hybridkit.core.DeviceOption
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.core.MemoryKeyValueStore
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeEngine
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceModelControl
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.DownloadEvent
import com.midknightltd.hybridkit.ledger.MemoryLedgerStore
import com.midknightltd.hybridkit.queue.MemoryJobStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** A phone's on device model state, set by tests and the debug build's fake mode. */
class FakeDeviceControl(var status: DeviceStatus = DeviceStatus.UNAVAILABLE, var name: String? = "nano-v4-full") : DeviceModelControl {
    var downloadPercents: List<Int> = listOf(25, 60, 100)
    /** When set, the download waits here after its progress, so a test can read a screen while it runs. */
    var holdAfterProgress: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    var failStatusCheck = false
    @Volatile var statusChecks = 0
    override suspend fun status(option: DeviceOption): DeviceStatus {
        statusChecks++
        check(!failStatusCheck) { "Readiness check failed" }
        return if (option == DeviceOption.PREVIEW) status else DeviceStatus.UNAVAILABLE
    }
    override fun download(option: DeviceOption): Flow<DownloadEvent> = flow {
        emit(DownloadEvent.Started(100))
        for (p in downloadPercents) emit(DownloadEvent.Progress(p.toLong()))
        holdAfterProgress?.await()
        status = DeviceStatus.AVAILABLE
        emit(DownloadEvent.Completed)
    }
    override suspend fun warmUp(option: DeviceOption) {}
    override suspend fun modelName(option: DeviceOption): String? = name
}

/** A clock that moves only when told. */
class StepClock(var ms: Long = 1_794_945_600_000L) : Clock {
    override fun nowMs(): Long = ms++
}

/** Everything a Core needs, kept in memory. */
class DebugWorld(
    val scope: CoroutineScope,
    val device: FakeDeviceControl = FakeDeviceControl(),
    val world: FakeWorld = FakeWorld(),
    answers: List<FakeAnswer> = emptyList(),
    val config: MutableMap<String, String> = mutableMapOf("cloud_enabled" to "true"),
    online: Boolean = true,
    signedIn: Boolean = false,
    today: String = "2026-11-17",
    /** Where the shop is kept: in memory (store) by default; a FileStore here keeps it across a real process death (E-A2). */
    deviceStore: com.midknightltd.chalkticket.data.DeviceStore? = null,
) {
    val engine = FakeEngine(world, answers)
    val store = MemoryStore()
    val signal = FixedSignal(online)
    val account = LocalOnlyAccount(if (signedIn) SignInState.SignedIn("uid-test", null) else SignInState.NeedsSignal, acceptWrites = signedIn)
    val clock = StepClock()
    /** How many times the queue asked to refresh App Check and sign in (kit refreshAuth). */
    @Volatile var authRefreshes = 0
    val env = Env(
        store = deviceStore ?: store,
        account = account,
        engine = engine,
        deviceControl = device,
        prefs = MemoryKeyValueStore(),
        signal = signal,
        configValue = { config[it] },
        refreshConfig = { signal.online.value },
        ledgerStore = MemoryLedgerStore(),
        jobStore = MemoryJobStore(),
        clock = clock,
        deviceId = "debug-device",
        scope = scope,
        today = { today },
        refreshAuth = { authRefreshes++ },
    )
    val core = Core(env)
}
