package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.ai.ReadAnswer
import com.midknightltd.chalkticket.ai.ReadLine
import com.midknightltd.chalkticket.ai.ReadWholeAnswer
import com.midknightltd.chalkticket.ai.firebaseAISchema
import com.midknightltd.chalkticket.logic.Check
import com.midknightltd.chalkticket.logic.CheckChunk
import com.midknightltd.chalkticket.logic.CheckInput
import com.midknightltd.chalkticket.logic.Chunk
import com.midknightltd.chalkticket.logic.Clause
import com.midknightltd.chalkticket.logic.ClauseDecision
import com.midknightltd.chalkticket.logic.ClauseReview
import com.midknightltd.chalkticket.logic.Dates
import com.midknightltd.chalkticket.logic.Digest
import com.midknightltd.chalkticket.logic.FittingReview
import com.midknightltd.chalkticket.logic.Garment
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.Mask
import com.midknightltd.chalkticket.logic.PlanRead
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.State
import com.midknightltd.chalkticket.logic.StateLogic
import com.midknightltd.chalkticket.logic.StateOptions
import com.midknightltd.chalkticket.logic.TicketNumber
import com.midknightltd.chalkticket.logic.WireLine
import com.midknightltd.hybridkit.ai.CloudSwitch
import com.midknightltd.hybridkit.ai.Feature
import com.midknightltd.hybridkit.ai.HybridRouter
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.KitSchema
import com.midknightltd.hybridkit.ai.ModelEngine
import com.midknightltd.hybridkit.ai.RunListener
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.base.ModelConfig
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.core.Clock
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.Ids
import com.midknightltd.hybridkit.core.KeyValueStore
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.core.SignalSource
import com.midknightltd.hybridkit.gate.DeviceModelControl
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.hybridkit.gate.ModelGate
import com.midknightltd.hybridkit.ledger.HybridLedger
import com.midknightltd.hybridkit.ledger.LedgerStore
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.DenyList
import com.midknightltd.hybridkit.preview.DenyRule
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.preview.PayloadLog
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.midknightltd.hybridkit.preview.WhatGoesUp
import com.midknightltd.hybridkit.queue.CloudQueue
import com.midknightltd.hybridkit.queue.ExponentialBackoff
import com.midknightltd.hybridkit.queue.HandlerResult
import com.midknightltd.hybridkit.queue.JobStatus
import com.midknightltd.hybridkit.queue.JobStore
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Everything the core needs from outside. The app builds the real one; tests and captures build one from fakes. */
class Env(
    val store: DeviceStore,
    val account: Account,
    val engine: ModelEngine,
    val deviceControl: DeviceModelControl,
    val prefs: KeyValueStore,
    val signal: SignalSource,
    val configValue: (String) -> String?,
    val refreshConfig: suspend () -> Boolean,
    val ledgerStore: LedgerStore,
    val jobStore: JobStore,
    val clock: Clock,
    val deviceId: String,
    val scope: CoroutineScope,
    val today: () -> String = { Dates.todayLocal() },
    /** Debug builds and tests refuse a usage name not in the table; a release build drops it quietly. */
    val strictEvents: Boolean = true,
    /** Delete my data, last step: removes what the app keeps on the device outside these stores (MainActivity: DeviceWipe). */
    val wipeDevice: () -> Boolean = { true },
    /** The kit's Firestore offline cache (MainActivity: KitFirebase). Delete my data clears it. */
    val localCache: com.midknightltd.hybridkit.core.LocalCache? = null,
    /** Refresh App Check and sign in after the cloud refused a queued job (MainActivity: KitFirebase). */
    val refreshAuth: (suspend () -> Unit)? = null,
) {
    /** The same outside world with another device store. */
    fun withStore(s: DeviceStore) = Env(s, account, engine, deviceControl, prefs, signal, configValue, refreshConfig, ledgerStore, jobStore, clock, deviceId, scope, today, strictEvents, wipeDevice, localCache, refreshAuth)
}

/** How a note read is going, for S5 and S6. */
/** A second reading of a fitting that had model lines, held off the draft until "Use new lines" (16.A1 step 12). */
data class ReadProposal(val lines: List<Line> = emptyList(), val dropped: List<DroppedAnswer> = emptyList(), val sides: Set<Side> = emptySet())

data class ReadProgress(
    val fittingId: String,
    val part: Int,
    val of: Int,
    val running: Boolean,
    val signalLostParts: Int = 0,
    val waitingCloud: Boolean = false,
    val lastFailure: FailureKind? = null,
)

/** Who will read a note now, for the line under the S5 field. */
enum class Reader { DEVICE, CLOUD, DEVICE_ONLY_WAIT, NONE, QUEUE }

/** A request for the "What goes up" sheet, answered by the screen. */
data class SheetRequest(val payload: Payload, val answer: CompletableDeferred<Decision>)

object Features {
    const val READ = "read_note"
    const val SECOND = "second_read"
    const val PRICES = "price_list"
    const val COPY = "customer_copy"
    val all = listOf(READ, SECOND, PRICES, COPY)
}

/**
 * The shop's state and every act on it. Each act writes the device store first; only then does the screen say
 * "Saved on this device". Records go up to the account in the background, by id, so a repeat makes no copies.
 */
class Core(env0: Env) {
    // Data safety: a saved file that is there but cannot be read (damaged, or a read error) is never taken as an empty
    // shop. The app starts on an empty view, says the load failed, and every write is refused until it can be read.
    private val loadedWs = runCatching { env0.store.loadWorkspace() }
    private val loadedBook = runCatching { env0.store.loadCustomers() }
    private val failedFlow = MutableStateFlow(loadedWs.isFailure || loadedBook.isFailure)
    /** The saved work could not be read: every write is refused until [retryLoad] reads it (spec S2 Error, line 137). */
    val loadFailed: Boolean get() = failedFlow.value
    val loadState: StateFlow<Boolean> = failedFlow.asStateFlow()
    private val guard: ReadOnlyStore? = if (failedFlow.value) ReadOnlyStore(env0.store) else null
    val env: Env = if (guard != null) env0.withStore(guard) else env0

    private val ws = MutableStateFlow(loadedWs.getOrElse { Workspace() })
    val workspace: StateFlow<Workspace> = ws.asStateFlow()

    private val book = MutableStateFlow(loadedBook.getOrElse { CustomerBook() })
    val customers: StateFlow<CustomerBook> = book.asStateFlow()

    private val badFlow = MutableStateFlow<List<BadRecord>>(emptyList())
    /** Account records that failed their schema (spec C 3655), for the "Cannot open this record" view. */
    val badRecords: StateFlow<List<BadRecord>> = badFlow.asStateFlow()

    /** Adds records from an account read that failed their schema; one per path, the newest kept. */
    fun noteBadRecords(add: List<BadRecord>) {
        if (add.isNotEmpty()) badFlow.update { old -> (old.filter { o -> add.none { it.path == o.path } } + add) }
    }

    private val writeError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = writeError.asStateFlow()
    private val fullFlow = MutableStateFlow(false)
    /** A write found the device full (spec 16.A15): edits since then live only in memory, and every screen says so. */
    val storageFull: StateFlow<Boolean> = fullFlow.asStateFlow()

    private val readsFlow = MutableStateFlow<Map<String, ReadProgress>>(emptyMap())
    val reads: StateFlow<Map<String, ReadProgress>> = readsFlow.asStateFlow()
    private val proposalsFlow = MutableStateFlow<Map<String, ReadProposal>>(emptyMap())
    /** Waiting second readings by fitting id, for S6's "Use new lines". */
    val proposals: StateFlow<Map<String, ReadProposal>> = proposalsFlow.asStateFlow()

    private val sheetFlow = MutableStateFlow<SheetRequest?>(null)
    val sheet: StateFlow<SheetRequest?> = sheetFlow.asStateFlow()
    private val sheetLock = kotlinx.coroutines.sync.Mutex()
    /** A price list that waited for signal and has now been read: its rows wait for review on S13. */
    val queuedPrices = MutableStateFlow<ImportResult.Rows?>(null)
    /** Fittings whose second reading is running or asking now. */
    internal val secondRunning: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val lock = Mutex()
    private val readJobs = mutableMapOf<String, Job>()

    val allow: JsonObject = Shared.json("rules/models.allow.json")
    private val defaults: Map<String, String> = buildMap {
        allow["defaults"]?.jsonObject?.forEach { (k, v) -> put(k, v.jsonPrimitive.content) }
        put("cloud_enabled", "false")
        put("second_reader_enabled", "true")
        put("android_model_option", "PREVIEW")
        put("copy_languages", "es,fr")
    }
    val config = ModelConfig(env.configValue, defaults, allow.getValue("models").jsonArray.map { it.jsonPrimitive.content }.toSet())

    val gate = ModelGate(env.deviceControl, env.prefs) { config.deviceOption() }

    val ledger = HybridLedger(env.ledgerStore, env.clock)

    /** Usage counts (spec 4h): the 48 names only, nothing while "Share usage counts" is off. */
    val usage = Usage(enabled = { ws.value.shop?.shareUsage != false }, strict = env.strictEvents)
    private var lastUsageFlushMs = 0L

    /** True once the shop record is in the account: there is a shop and it is not waiting to sync. */
    private fun shopInAccount(): Boolean = ws.value.let { it.shop != null && "shop" !in it.unsynced }

    /** Sends the waiting counts to shops/{uid}/usage/{month}: at most once a minute unless [force]. */
    suspend fun flushUsage(force: Boolean = false, shopSent: Boolean = shopInAccount()) {
        if (deleting) return
        val signed = env.account.state.value as? SignInState.SignedIn ?: return
        // The rules take usage only once shops/{uid} exists, and Firestore drops a refused write: the counts wait.
        if (!shopSent) return
        val now = env.clock.nowMs()
        if (!force && now - lastUsageFlushMs < 60_000) return
        lastUsageFlushMs = now
        usage.flush { month, incs -> env.account.addCounts("shops/${signed.uid}/usage/$month", month, incs) }
    }

    val router = HybridRouter(
        engine = env.engine,
        gate = gate,
        signal = env.signal,
        cloud = CloudSwitch { cloudState() == CloudState.ON },
        clock = env.clock,
        // Spec 5c, Android ErrorCode.BUSY: wait 2 s, 4 s, 8 s and try again, then the busy words.
        deviceBusyWaitsMs = listOf(2_000L, 4_000L, 8_000L),
        listener = RunListener { r ->
            if (r.failure == FailureKind.RATE_LIMITED) usage.count("cloud_429")
            ledger.onRun(r)
        },
    )

    val whatGoesUp = WhatGoesUp(
        prefs = env.prefs,
        deny = DenyList(
            listOf(
                DenyRule("email", Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")),
                DenyRule("phone", Regex("\\+?\\d[\\d ()-]{7,}\\d")),
            ),
        ),
        log = PayloadLog(env.prefs),
        clock = env.clock,
        // One sheet at a time: the second reader can ask on its own while the person asks for something else, and a
        // second ask written over the first would leave the first waiting for ever.
        presenter = PreviewPresenter { payload -> sheetLock.withLock {
            val req = SheetRequest(payload, CompletableDeferred())
            sheetFlow.value = req
            usage.count("preview_shown")
            val d = try { req.answer.await() } finally { sheetFlow.value = null }
            if (d == Decision.NOT_NOW) usage.count("preview_refused")
            if (d == Decision.PRIVATE) usage.count("private_on")
            d
        } },
    ).also { g ->
        // 16.A7, R-16: only C7 (the customer copy, fixed text the code builds) may remember a yes; every other yes is a
        // receipt for one payload. The signed in uid is part of each receipt, so another account is asked again.
        g.canRememberFor = { it == Features.COPY }
        g.account = { (env.account.state.value as? SignInState.SignedIn)?.uid }
    }

    val queue = CloudQueue(
        store = env.jobStore,
        policy = ExponentialBackoff(),
        models = { kind -> stepDown() },
        deviceId = env.deviceId,
        clock = env.clock,
        // Spec C asks before every read, second reading and price list (the What goes up sheet with alwaysAsk), so no
        // job kind has a standing yes: a job runs only when it was made after the person pressed Send (approved).
        hasStandingYes = { false },
        // R-15 (kit 0f0a83a): read at each run. With Device model only on, the region rule or no fresh config, a waiting
        // job is not claimed or tried; it runs once the cloud is on again.
        isCloudOn = { cloudState() == CloudState.ON },
        // Kit ac38d71 (V48): an App Check or sign in refusal refreshes both once; a second one ends the job BLOCKED.
        refreshAuth = env.refreshAuth,
        // Spec C 3747: a queued read whose draft the tailor changed by hand before the answer came is SUPERSEDED.
        sourceVersion = { job -> job.target?.let { t -> fittingAt(t)?.let(::handVersion) ?: "gone" } },
        // T-33: a job that ran is deleted; its answer is in the fitting. A DONE job would keep the note on the device.
        removeWhenDone = true,
    )

    private fun fittingAt(target: String): StoredFitting? =
        target.split('/').takeIf { it.size == 2 }?.let { (t, f) -> ws.value.fittings[t]?.firstOrNull { it.id == f } }

    /**
     * Spec C 3747: the tailor's own work on a draft, as one value: the state, the note and every line made or changed by
     * hand. The model's untouched lines are left out, so a read that adds them does not change it. As web handVersion.
     */
    fun handVersion(f: StoredFitting): String = Digest.sha256Hex(buildString {
        append(f.status).append('\n').append(f.noteText)
        for (l in f.lines) if (l.origin == LineOrigin.manual || l.status != LineStatus.proposed) {
            append('\n').append(listOf(l.id, l.part, l.op, l.side, l.nm, l.unit, l.status, l.origin).joinToString("|"))
        }
    })

    init {
        // Device answer caps: READ 256 (spec C 5c, OnDeviceConfig maxOutputTokens = 256); COPY 120, as iPhone (spec C 5i gives about 120 out).
        router.register(Feature(Features.READ, Mode.PREFER_ON_DEVICE, { stepDown(config.models("model_read_cloud")) }, deviceAnswerTokens = 256))
        // The second reader reads the whole note on a larger model in the background, 2048 tokens out (spec C5). A model
        // that does not answer is left after 20 seconds, so the next one is asked while the tailor is still on Approve.
        router.register(Feature(Features.SECOND, Mode.ONLY_IN_CLOUD, { secondChain() }, cloudTimeoutMs = 20_000, maxOutputTokens = 2048))
        router.register(Feature(Features.PRICES, Mode.ONLY_IN_CLOUD, { stepDown(config.models("model_long")) }))
        router.register(Feature(Features.COPY, Mode.PREFER_IN_CLOUD, { stepDown(config.models("model_copy")) }, deviceAfterQuota = false, deviceAnswerTokens = 120))
        queue.register("second_read") { job, _ ->
            val (t, f) = (job.target ?: return@register HandlerResult.Fail("no target")).split('/').let { it[0] to it[1] }
            runSecondRead(t, f, ask = false, jobId = job.id)
        }
        queue.register("price_list") { job, _ -> runQueuedPrices(job.payload.orEmpty(), job.id) }
        queue.register("read_note") { job, _ -> runQueuedRead(job.id, job.target ?: return@register HandlerResult.Fail("no target"), job.sourceVersion) }
    }

    /** The first model, then the step down list without repeats. */
    private fun stepDown(first: List<String> = emptyList()): List<String> = (first + config.models("model_step_down")).distinct()

    /**
     * The second reader's models, as web setup.ts (spec 5e): never the first reading's model while another is left. When
     * model_second_reader also names that model, it is the last resort, and the ticket says it read with the same model.
     */
    private fun secondChain(): List<String> {
        val first = config.models("model_read_cloud").firstOrNull()
        val second = config.models("model_second_reader")
        val rest = stepDown(second).filter { it != first }
        if (rest.isEmpty()) return listOfNotNull(first)
        return if (first != null && first in second) rest + first else rest
    }

    // ---- the shop ----

    val shop: Shop? get() = ws.value.shop
    val unit: LengthUnit get() = LengthUnit.parse(shop?.unit ?: "cm")
    fun now(): String = Instant.ofEpochMilli(env.clock.nowMs()).toString()
    fun newId(): String = Ids.ulid(env.clock)

    /** The cloud as the router sees it: the user's switch, a fresh fetch, and the region rule. */
    fun cloudState(): CloudState = config.cloudState(userSwitch = shop?.deviceOnly != true)

    /** True when the region or a missing fetch keeps the cloud off (not the user's own switch). */
    val cloudNotOffered: Boolean get() = config.cloudState(userSwitch = true) != CloudState.ON

    val online: Boolean get() = env.signal.online.value

    private val startJob = java.util.concurrent.atomic.AtomicReference<Job?>(null)

    /**
     * The launch start, once per core, in the core's own scope: an activity made again while it runs does not stop it
     * (20 Nov emulator: "settings fetch failed: ForgottenCoroutineScopeException"). The screen calls this, not [start].
     */
    fun launchStart(): Job {
        startJob.get()?.let { return it }
        val job = env.scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { start() }
        return if (startJob.compareAndSet(null, job)) job.also { it.start() } else { job.cancel(); startJob.get()!! }
    }

    /**
     * Signal seen by the screen: [onSignal] in the core's scope, after the launch start, so a launch with signal fetches
     * the settings once (it fetched twice, 27 ms apart, in 4 of 5 release starts on 20 Nov).
     */
    fun launchOnSignal(): Job = env.scope.launch { launchStart().join(); onSignal() }

    suspend fun start() {
        gate.refresh()
        if (online) {
            if (env.refreshConfig()) config.markFresh()
            val s = env.account.ensure(true)
            if (s is SignInState.SignedIn) syncNow()
        }
    }

    /** Called when signal returns. */
    suspend fun onSignal() {
        if (!online) return
        if (!config.freshThisSession && env.refreshConfig()) config.markFresh()
        if (env.account.ensure(true) is SignInState.SignedIn) syncNow()
        queue.runDue(true)
    }

    /**
     * Every read, change and write of the workspace holds this lock, so a save on the screen and the sync's last step
     * never put back an older copy (a ticket saved while the sync wrote its result was lost without it).
     */
    private val wsLock = Any()

    /**
     * S2 "Try again" after a load error (spec line 137): reads the saved work again. Only when both files read does the
     * app open them and allow writes; until then nothing is written over them.
     */
    fun retryLoad(): Boolean {
        if (!failedFlow.value) return true
        val w = runCatching { env.store.loadWorkspace() }.getOrNull() ?: return false
        val b = runCatching { env.store.loadCustomers() }.getOrNull() ?: return false
        synchronized(wsLock) { ws.value = w; book.value = b }
        guard?.open = true
        failedFlow.value = false
        return true
    }

    /**
     * S2 pull down (spec line 136): re-reads the tickets saved on this device; it never blocks. Each save writes the store
     * first, so the store holds every edit, except while the device is full or a write failed: then nothing is re-read.
     */
    fun rereadCache(): Boolean {
        if (failedFlow.value || fullFlow.value || writeError.value != null) return false
        val w = runCatching { env.store.loadWorkspace() }.getOrNull() ?: return false
        synchronized(wsLock) { if (w != ws.value) ws.value = w }
        return true
    }

    private fun save(change: (Workspace) -> Workspace, vararg dirty: String): Boolean {
        val ok = synchronized(wsLock) {
            val (counted, more) = withPinCounts(change(ws.value), dirty)
            val next = counted.copy(unsynced = counted.unsynced + dirty + more)
            try {
                env.store.saveWorkspace(next)
                ws.value = next
                writeError.value = null
                true
            } catch (e: Exception) {
                if (noSpace(e)) {
                    // Spec 16.A15 "Storage quota": keep the edit in memory (a backup still holds it) and say so.
                    ws.value = next
                    fullFlow.value = true
                    true
                } else {
                    writeError.value = e.message ?: "write failed"
                    false
                }
            }
        }
        if (ok && dirty.isNotEmpty()) env.scope.launch { syncNow() }
        return ok
    }

    private fun saveBook(change: (CustomerBook) -> CustomerBook): Boolean {
        val next = change(book.value)
        return try {
            env.store.saveCustomers(next)
            book.value = next
            writeError.value = null
            true
        } catch (e: Exception) {
            if (noSpace(e)) { book.value = next; fullFlow.value = true; true } // spec 16.A15, as save()
            else { writeError.value = e.message ?: "write failed"; false }
        }
    }

    /** First run only: over a saved shop it writes nothing and says false, so the saved shop is never replaced (20 Nov). */
    fun startShop(unitWord: String, currency: String): Boolean {
        if (shop != null) return false
        val t = now()
        val s = Shop(shopId = newId(), unit = unitWord, currency = currency, createdAt = t, updatedAt = t)
        val ok = save({ it.copy(shop = s, tourDone = true) }, "shop")
        if (ok) usage.count("tour_end")
        return ok
    }

    fun updateShop(change: (Shop) -> Shop): Boolean {
        val s = shop ?: return false
        return save({ it.copy(shop = change(s).copy(updatedAt = now())) }, "shop")
    }

    // ---- account sync ----

    /** Records that the account does not have yet, for the sync chip. */
    val waitingCount: Int get() = ws.value.unsynced.size

    private val syncLock = Mutex()

    private val problemsFlow = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** Records the schema guard refused, by record key. They stay on the device and out of the account. */
    val syncProblems: StateFlow<Map<String, List<String>>> = problemsFlow.asStateFlow()
    private val busyFlow = MutableStateFlow(false)
    /** The account refused a write for its service quota (spec 16.A15): work waits on the device until a write goes. */
    val syncBusy: StateFlow<Boolean> = busyFlow.asStateFlow()

    /** True while Delete my data runs: no sync and no usage counts go up, as web stops its writer first. */
    @Volatile internal var deleting = false

    suspend fun syncNow() = syncLock.withLock {
        if (deleting) return@withLock
        val signed = env.account.state.value as? SignInState.SignedIn ?: return@withLock
        if (!adoptOwner(signed.uid)) return@withLock
        val w = ws.value
        val done = mutableSetOf<String>()
        val problems = mutableMapOf<String, List<String>>()
        var busy: Boolean? = null // null: no write was tried this pass
        // Parents before children: shop, tickets, then fittings, versions and prices.
        val order = listOf("shop", "ticket", "fitting", "version", "price")
        for (key in w.unsynced.sortedBy { order.indexOf(it.substringBefore('/')) }) {
            when (val r = cloudRecord(signed.uid, key, w)) {
                null -> done += key
                is CloudRecord.Bad -> problems[key] = r.problems
                is CloudRecord.Ok -> if (env.account.write(r.path, r.data)) { done += key; if (busy == null) busy = false }
                    else if (env.account.lastWriteBusy) busy = true
            }
        }
        problemsFlow.value = problems
        busy?.let { busyFlow.value = it }
        flushUsage(shopSent = w.shop != null && ("shop" !in w.unsynced || "shop" in done))
        if (done.isNotEmpty()) synchronized(wsLock) {
            val next = ws.value.copy(unsynced = ws.value.unsynced - done)
            runCatching { env.store.saveWorkspace(next) }
            ws.value = next
        }
    }

    sealed interface CloudRecord {
        data class Ok(val path: String, val data: JsonObject) : CloudRecord
        data class Bad(val problems: List<String>) : CloudRecord
    }

    /** The account path and form of one record key, or null when the record is gone. */
    fun cloudRecord(uid: String, key: String, w: Workspace = ws.value): CloudRecord? {
        val base = "shops/$uid"
        val p = key.split('/')
        fun <T> enc(s: kotlinx.serialization.KSerializer<T>, v: T) = StoreJson.encodeToJsonElement(s, v).jsonObject
        val (path, raw) = when (p[0]) {
            "shop" -> w.shop?.let { base to enc(Shop.serializer(), it) }
            "ticket" -> w.tickets[p[1]]?.let { "$base/tickets/${it.id}" to enc(Ticket.serializer(), it) }
            "fitting" -> w.fittings[p[1]]?.firstOrNull { it.id == p[2] }?.let { "$base/tickets/${p[1]}/fittings/${it.id}" to enc(StoredFitting.serializer(), it) }
            "version" -> w.versions[p[1]]?.firstOrNull { it.id == p[2] }?.let { "$base/tickets/${p[1]}/versions/${it.id}" to enc(Version.serializer(), it) }
            "price" -> w.priceRows.firstOrNull { it.id == p[1] }?.let { "$base/priceRows/${it.id}" to enc(PriceRowRec.serializer(), it) }
            else -> null
        } ?: return null
        return when (val r = CloudShape.shape(p[0], raw)) {
            is CloudShape.Result.Ok -> CloudRecord.Ok(path, r.data)
            is CloudShape.Result.Bad -> CloudRecord.Bad(r.problems)
        }
    }

    // ---- tickets ----

    fun takenNumbers(): Set<String> = ws.value.tickets.values.map { it.number }.toSet()
    fun newNumber(): String = TicketNumber.newNumber(takenNumbers())

    data class TicketDraft(
        val number: String,
        val garment: String,
        val label: String,
        val dueDate: String,
        val rush: Boolean,
        val customer: Customer? = null,
    )

    /** Saves a new ticket and returns its id, or null when the device store refused the write. */
    fun createTicket(d: TicketDraft): String? {
        val t = now()
        val id = newId()
        var ref: String? = null
        if (d.customer != null && d.customer.name.isNotBlank()) {
            ref = d.customer.id
            if (!saveBook { it.copy(customers = it.customers + (d.customer.id to d.customer)) }) return null
        }
        val ticket = Ticket(
            id = id, number = d.number, garment = d.garment, label = d.label.take(60), dueDate = d.dueDate, rush = d.rush,
            customerRef = ref, createdAt = t, updatedAt = t,
        )
        if (!save({ it.copy(tickets = it.tickets + (id to ticket)) }, "ticket/$id")) return null
        usage.count("ticket_new_end")
        return id
    }

    fun updateTicket(id: String, change: (Ticket) -> Ticket): Boolean {
        val old = ws.value.tickets[id] ?: return false
        val next = afterDetails(old, change(old)).copy(updatedAt = now())
        return save({ it.copy(tickets = it.tickets + (id to next)) }, "ticket/$id")
    }

    /** The approved version's snapshot no longer matches the ticket's number, garment, label, due date or rush. */
    fun detailsChanged(t: Ticket): Boolean {
        val v = t.currentVersionId?.let { vid -> ws.value.versionsOf(t.id).firstOrNull { it.id == vid } } ?: return false
        val s = v.ticketSnapshot
        return s.number != t.number || s.garment != t.garment || s.label != t.label || s.dueDate != t.dueDate || s.rush != t.rush
    }

    /**
     * R-10 (16.A17), as web work.afterDetails: details changed after approval. The version keeps its snapshot; an
     * approved ticket or one in work goes out of date and back to fitted, so the current work needs a new approval.
     */
    private fun afterDetails(old: Ticket, next: Ticket): Ticket {
        if (next.stale || (old.state != "approved" && old.state != "in_work") || !detailsChanged(next)) return next
        return next.copy(stale = true, state = "fitted")
    }

    fun customerOf(t: Ticket): Customer? = t.customerRef?.let { book.value.customers[it] }

    fun saveCustomer(c: Customer): Boolean = saveBook { it.copy(customers = it.customers + (c.id to c)) }

    fun removeCustomer(id: String): Boolean {
        val ok = saveBook { it.copy(customers = it.customers - id) }
        if (ok) ws.value.tickets.values.filter { it.customerRef == id }.forEach { t -> updateTicket(t.id) { it.copy(customerRef = null) } }
        return ok
    }

    fun removeAllCustomers(): Boolean {
        val ids = book.value.customers.keys.toList()
        return ids.all { removeCustomer(it) }
    }

    fun ticketsFor(customerId: String): Int = ws.value.tickets.values.count { it.customerRef == customerId }

    // ---- fittings and the work state ----

    fun state(ticketId: String, uptoSeq: Int? = null): State {
        val fs = ws.value.fittingsOf(ticketId).filter { it.confirmed }.map { it.logic() }
        return StateLogic.computeState(fs, StateOptions(unit, uptoSeq))
    }

    fun saveDraft(ticketId: String, text: String): Boolean =
        save({ it.copy(drafts = it.drafts + (ticketId to Mask.mask(text, customerName(ticketId)))) })

    fun discardDraft(ticketId: String): Boolean = save({ it.copy(drafts = it.drafts - ticketId) })

    private fun customerName(ticketId: String): String? = ws.value.tickets[ticketId]?.let { customerOf(it)?.name }

    /** The newest fitting that is still a draft, if any. */
    fun openFitting(ticketId: String): StoredFitting? = ws.value.fittingsOf(ticketId).lastOrNull { !it.confirmed }

    /** Makes the next fitting from a note (masked here), or reuses the open draft. */
    fun newFitting(ticketId: String, rawNote: String, readBy: String): StoredFitting? {
        val note = prepareNote(ticketId, rawNote)
        val fs = ws.value.fittingsOf(ticketId)
        val open = fs.lastOrNull { !it.confirmed }
        val t = now()
        val clauses = Chunk.splitClauses(note).map { c -> ClauseReview(newId(), c.start, c.end, ClauseDecision.pending, emptyList()) }
        val f = (open ?: StoredFitting(
            id = newId(), ticketId = ticketId, seq = (fs.maxOfOrNull { it.seq } ?: 0) + 1,
            basedOn = fs.lastOrNull { it.confirmed }?.id, createdAt = t, updatedAt = t,
        )).copy(
            noteText = note, readBy = readBy, lines = emptyList(), dropped = emptyList(), updatedAt = t,
            review = FittingReview(Digest.sha256Hex(note), clauses),
        )
        val ok = save({ w ->
            val list = w.fittings[ticketId].orEmpty().filter { it.id != f.id } + f
            w.copy(fittings = w.fittings + (ticketId to list), drafts = w.drafts - ticketId)
        }, "fitting/$ticketId/${f.id}")
        return if (ok) f else null
    }

    fun updateFitting(ticketId: String, fittingId: String, change: (StoredFitting) -> StoredFitting): Boolean {
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return false
        if (f.confirmed) return false
        val next = change(f).copy(updatedAt = now())
        return save({ w -> w.copy(fittings = w.fittings + (ticketId to (w.fittings[ticketId].orEmpty().map { if (it.id == fittingId) next else it }))) }, "fitting/$ticketId/$fittingId")
    }

    fun upsertLine(ticketId: String, fittingId: String, line: Line): Boolean {
        // 16.A15 S6: at 40 lines a new line is refused (S6 turns "Add line" off and says so); none is pushed out.
        val f0 = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId }
        if (f0 != null && f0.lines.none { it.id == line.id } && f0.lines.size >= LINES_PER_FITTING) return false
        return upsertLineRaw(ticketId, fittingId, line)
    }

    private fun upsertLineRaw(ticketId: String, fittingId: String, line: Line): Boolean = updateFitting(ticketId, fittingId) { f ->
        val exists = f.lines.any { it.id == line.id }
        f.copy(lines = if (exists) f.lines.map { if (it.id == line.id) line else it } else f.lines + line)
    }

    /**
     * "Add the instruction to the note" (16.A15 S7): a line with no note source gets its code built sentence at the
     * end of the note, as a new clause linked to the line. The earlier clauses and their marks stay (web: work.addToNote).
     */
    fun addToNote(ticketId: String, fittingId: String, lineId: String): Boolean {
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return false
        val l = f.lines.firstOrNull { it.id == lineId } ?: return false
        if (l.quote.isNotBlank()) return false
        val sentence = com.midknightltd.chalkticket.logic.Sentences.sentenceFor(
            com.midknightltd.chalkticket.logic.StateLine(part = l.part, side = l.side, op = l.op, kind = com.midknightltd.chalkticket.logic.EntryKind.change, nm = l.nm, unit = l.unit),
        )
        val sep = if (f.noteText.isNotEmpty() && !f.noteText.last().isWhitespace()) " " else ""
        val start = f.noteText.length + sep.length
        val end = start + sentence.length
        val max = Shared.json("rules/limits.json").getValue("noteMaxChars").jsonPrimitive.content.toInt()
        if (end > max) return false
        val note = f.noteText + sep + sentence
        val clause = ClauseReview(newId(), start, end, ClauseDecision.pending, listOf(l.id))
        return updateFitting(ticketId, fittingId) { x ->
            x.copy(
                noteText = note,
                lines = x.lines.map { if (it.id == l.id) it.copy(quote = sentence, quoteStart = start, quoteEnd = end, sourceClauseIds = listOf(clause.id)) else it },
                review = FittingReview(Digest.sha256Hex(note), x.review?.clauses.orEmpty() + clause),
            )
        }
    }

    fun rejectLine(ticketId: String, fittingId: String, lineId: String): Boolean = updateFitting(ticketId, fittingId) { f ->
        f.copy(lines = f.lines.map { if (it.id == lineId) it.copy(status = LineStatus.rejected) else it })
    }

    fun markRemark(ticketId: String, fittingId: String, clauseId: String): Boolean {
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return false
        val c = f.review?.clauses?.firstOrNull { it.id == clauseId } ?: return false
        val text = f.noteText.substring(c.start, c.end).trim()
        return updateFitting(ticketId, fittingId) { x ->
            x.copy(
                remarks = (x.remarks + text).take(20),
                review = x.review?.copy(clauses = x.review.clauses.map { if (it.id == clauseId) it.copy(decision = ClauseDecision.remark) else it }),
            )
        }
    }

    /** Confirms every live line of the fitting and the ticket summary together (16.A9 step 5). */
    fun confirmLines(ticketId: String, fittingId: String): Boolean {
        usage.count("lines_confirm_start")
        val t = now()
        val w = ws.value
        val f = w.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return false
        val confirmed = f.copy(
            status = "confirmed", confirmedAt = t, updatedAt = t,
            lines = f.lines.map { if (it.status == LineStatus.proposed) it.copy(status = LineStatus.confirmed) else it },
        )
        val ticket = w.tickets[ticketId] ?: return false
        val fittings = w.fittings[ticketId].orEmpty().map { if (it.id == fittingId) confirmed else it }
        val versions = w.versions[ticketId].orEmpty()
        val newTicket = ticket.copy(
            fittingCount = fittings.count { it.confirmed },
            state = if (ticket.state == "draft" || ticket.state == "approved") "fitted" else ticket.state,
            stale = versions.isNotEmpty(),
            remarks = (ticket.remarks + confirmed.remarks).distinct().take(20),
            updatedAt = t,
        )
        val ok = save({ it.copy(fittings = it.fittings + (ticketId to fittings), tickets = it.tickets + (ticketId to newTicket)) },
            "fitting/$ticketId/$fittingId", "ticket/$ticketId")
        if (ok) usage.count("lines_confirm_end")
        if (ok) startSecondRead(ticketId, fittingId)
        return ok
    }

    // ---- reading a note ----

    /** Who will read the note right now (the S5 line). */
    fun reader(): Reader {
        val ready = gate.isReady
        val cloud = cloudState() == CloudState.ON
        return when {
            ready -> Reader.DEVICE
            shop?.deviceOnly == true && gate.state.value is GateState.Downloading -> Reader.DEVICE_ONLY_WAIT
            cloud && online -> Reader.CLOUD
            cloud && !online -> Reader.QUEUE
            else -> Reader.NONE
        }
    }

    /** Spec line 1315: the chunk's own parts first, then the newest others (logic/Earlier.kt, shared fixture). */
    private fun earlierLines(ticketId: String, chunk: String, cap: Int, uptoSeq: Int? = null): String =
        com.midknightltd.chalkticket.logic.Earlier.text(
            state(ticketId, uptoSeq).lines.map { com.midknightltd.chalkticket.logic.Earlier.Row(it.part.name, it.op.name, it.side.name, it.nm) },
            chunk, cap, unit,
        )

    fun promptFor(ticketId: String, text: String, small: Boolean, uptoSeq: Int? = null): String {
        val garment = ws.value.tickets[ticketId]?.garment ?: "other"
        return Shared.text("prompts/read.txt")
            .replace("{GARMENT}", garment)
            .replace("{EARLIER}", earlierLines(ticketId, text, if (small) com.midknightltd.chalkticket.logic.Earlier.SMALL else com.midknightltd.chalkticket.logic.Earlier.WHOLE, uptoSeq))
            .replace("{TEXT}", text)
    }

    private fun prepareNote(ticketId: String, rawNote: String): String =
        Chunk.normalizeNote(Mask.mask(rawNote, customerName(ticketId)))

    fun notePreview(ticketId: String, rawNote: String): Payload =
        Payload(Features.READ, promptFor(ticketId, prepareNote(ticketId, rawNote), small = false))

    /**
     * Batch proof (spec P-A4): reads [note] as a device read does (the spec's small chunks, this app's read prompt,
     * schema and read check) onto a new draft fitting of [ticketId], with every call pinned to the device model, so a
     * proof never spends the cloud. Waits for the read; returns the read fitting, or null when the store refused it.
     */
    suspend fun proofRead(ticketId: String, note: String): StoredFitting? {
        val f = newFitting(ticketId, note, readBy = "none") ?: return null
        readParts(ticketId, f.id, Chunk.smallChunks(f.noteText), small = true, force = Side.DEVICE)
        return ws.value.fittings[ticketId]?.firstOrNull { it.id == f.id }
    }

    /**
     * "Read note": saves the fitting, plans the read (spec 5c) and runs it in the background. Lines appear in the
     * fitting as each part comes back. Returns the fitting, or null when the device store refused the write.
     */
    fun readNote(ticketId: String, rawNote: String): StoredFitting? {
        val f = newFitting(ticketId, rawNote, readBy = "none") ?: return null
        usage.count("note_read_start")
        readJobs[ticketId]?.cancel()
        readJobs[ticketId] = env.scope.launch { runRead(ticketId, f.id) }
        return f
    }

    /**
     * "Read again" (spec S6): reads the same draft again. When it already has model lines, the new reading waits in
     * [proposals] until "Use new lines"; lines by hand are never wiped (16.A1 step 12).
     */
    fun readAgain(ticketId: String, fittingId: String) {
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return
        if (f.confirmed || f.noteText.isBlank()) return
        val again = f.lines.any { it.origin != LineOrigin.manual }
        usage.count("note_read_start")
        proposalsFlow.update { it - fittingId }
        readJobs[ticketId]?.cancel()
        readJobs[ticketId] = env.scope.launch { runRead(ticketId, fittingId, again) }
    }

    /** "Read the rest" (spec 6c step 4): the next chunk of a read that stopped at 12, kept on this device; null when none. */
    fun restOf(fittingId: String): Int? = env.prefs.getString("read.rest.$fittingId")?.toIntOrNull()

    private fun setRest(fittingId: String, next: Int?) = env.prefs.putString("read.rest.$fittingId", next?.toString())

    /** Reads the next 12 chunks of the draft onto it. */
    fun readRest(ticketId: String, fittingId: String) {
        val from = restOf(fittingId) ?: return
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return
        if (f.confirmed || f.noteText.isBlank()) return
        usage.count("note_read_start")
        readJobs[ticketId]?.cancel()
        readJobs[ticketId] = env.scope.launch { runRead(ticketId, fittingId, again = false, from = from) }
    }

    /** "Use new lines": the waiting reading replaces only the model's untouched proposals (Lines.useNew). */
    fun useNewLines(ticketId: String, fittingId: String): Boolean {
        val p = proposalsFlow.value[fittingId] ?: return false
        proposalsFlow.update { it - fittingId }
        env.scope.launch {
            env.jobStore.all().filter { it.kind == "read_note" && it.status == JobStatus.SUPERSEDED && it.target == "$ticketId/$fittingId" }
                .forEach { queue.remove(it.id) }
        }
        return updateFitting(ticketId, fittingId) { f ->
            val kept = f.lines.filter { it.origin == LineOrigin.manual || it.status != LineStatus.proposed }
            val keep = kept.map { it.id }.toSet()
            val add = fitLines(kept, p.lines).drop(kept.size) // 16.A15 S6: only what fits under the 40 line cap
            val clauses = f.review?.clauses.orEmpty().map { c ->
                c.copy(lineIds = c.lineIds.filter { it in keep } + add.filter { c.id in it.sourceClauseIds.orEmpty() }.map { it.id })
            }
            f.copy(
                lines = kept + add, dropped = p.dropped, readAt = now(),
                review = f.review?.copy(clauses = clauses),
                readBy = when {
                    p.sides.size > 1 -> "mixed"
                    Side.CLOUD in p.sides -> "cloud"
                    Side.DEVICE in p.sides -> "device"
                    else -> f.readBy
                },
            )
        }
    }

    /**
     * Spec line 3439: the What goes up sheet for a read shows the repair template a cloud read may send (spec 5d). Its
     * two slots show as plain words, so the person never sees braces; the real count and quotes go in only if it is sent.
     */
    fun repairShown(feature: String): String? =
        if (feature != Features.READ) null
        else Shared.text("prompts/repair.txt").trimEnd()
            .replace("{N}", com.midknightltd.chalkticket.ui.S("s17.repairCount"))
            .replace("{LIST}", com.midknightltd.chalkticket.ui.S("s17.repairList"))

    fun stopReading(ticketId: String) {
        readJobs.remove(ticketId)?.cancel()
        readsFlow.update { m -> m[ticketId]?.let { m + (ticketId to it.copy(running = false)) } ?: m }
    }

    fun addByHand(ticketId: String, rawNote: String): StoredFitting? = newFitting(ticketId, rawNote, readBy = "manual")

    /**
     * "Use the cloud for this note" (spec 5c): the phone has read all it can for now, so this note goes to the cloud
     * whole, through the What goes up sheet as any cloud read. Not in Device model only, and not where the cloud is off.
     */
    fun readInCloud(ticketId: String, fittingId: String) {
        if (cloudState() != CloudState.ON) return
        usage.count("note_read_start")
        readJobs[ticketId]?.cancel()
        readJobs[ticketId] = env.scope.launch { runRead(ticketId, fittingId, cloudOnly = true) }
    }

    private suspend fun runRead(ticketId: String, fittingId: String, again: Boolean = false, from: Int = 0, cloudOnly: Boolean = false) {
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return
        val cloudOn = cloudState() == CloudState.ON
        val ready = gate.isReady && !cloudOnly
        // Spec 5c planRead (T-22): the What goes up answer first, when the cloud is on and this note has no yes yet.
        var preview = PlanRead.Preview.NONE
        // The exact text the read sends: small chunks with the device model ready, the whole note in the cloud.
        val payload = Payload(Features.READ, promptFor(ticketId, f.noteText, small = ready))
        val consentKey = "consent.read.${Digest.sha256Hex(payload.text)}"
        if (cloudOn && env.prefs.getString(consentKey) == null) {
            preview = when (whatGoesUp.ask(payload, alwaysAsk = true)) {
                Decision.SEND -> PlanRead.Preview.SEND
                Decision.PRIVATE -> PlanRead.Preview.DEVICE_ONLY
                else -> PlanRead.Preview.NOT_NOW
            }
        }
        val plan = PlanRead.plan(if (ready) PlanRead.Gate.READY else PlanRead.Gate.MISSING, cloudOn, online, preview)
        if (plan.storeConsent) {
            env.prefs.putString(consentKey, now())
            save({ it.copy(lastSent = SentRecord(Features.READ, payload.text, payload.totalBytes, now())) })
        }
        if (plan.setDeviceOnly) updateShop { it.copy(deviceOnly = true) }
        when {
            plan.kind == PlanRead.Kind.CALL && plan.shape == PlanRead.Shape.SMALL -> {
                // Spec 6c step 4: chunks of one or two sentences, at most 12 in one go; the rest waits for "Read the rest".
                val all = Chunk.smallChunks(f.noteText)
                val start = from.coerceIn(0, all.size)
                val parts = all.drop(start).take(chunksPerRead)
                readParts(ticketId, fittingId, parts, small = true, force = if (plan.mode == PlanRead.ReadMode.PREFER_ON_DEVICE) null else Side.DEVICE, again = again,
                    rest = (start + parts.size).takeIf { it < all.size })
            }
            plan.kind == PlanRead.Kind.CALL -> readParts(ticketId, fittingId, Chunk.wholeChunk(f.noteText), small = false, force = Side.CLOUD, again = again)
            // A second reading with no signal waits for a tap: the queued read only fills an empty draft.
            again -> readsFlow.update { it + (ticketId to ReadProgress(
                fittingId, 0, 0, running = false, waitingCloud = plan.kind == PlanRead.Kind.QUEUE,
                lastFailure = if (!ready && plan.kind == PlanRead.Kind.HAND) FailureKind.DEVICE_MISSING else null,
            )) }
            plan.kind == PlanRead.Kind.QUEUE -> {
                queue.enqueue("read_note", payload = f.noteText, target = "$ticketId/$fittingId", approved = true, sourceVersion = handVersion(f))
                    .also { keepJobReceipt(it.id, Payload(Features.READ, promptFor(ticketId, f.noteText, small = false))) }
                readsFlow.update { it + (ticketId to ReadProgress(fittingId, 0, 0, running = false, waitingCloud = true)) }
                updateFitting(ticketId, fittingId) { it.copy(readBy = "manual") }
            }
            else -> updateFitting(ticketId, fittingId) { it.copy(readBy = "manual") }
        }
    }

    /** `source`: the draft's [handVersion] when the read was queued (null on jobs saved before spec C 3747 was built). */
    private suspend fun runQueuedRead(jobId: String, target: String, source: String?): HandlerResult {
        val (ticketId, fittingId) = target.split('/').let { it[0] to it[1] }
        val f = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return HandlerResult.Done(null)
        if (source != null) {
            // Spec C 3747: confirmed while the read waited. It stops for good and sends nothing. A draft edited by hand
            // still reads once: readParts keeps the answer apart (guard), and the queue marks the job SUPERSEDED.
            if (f.confirmed) { queue.supersede(jobId); return HandlerResult.Done(null) }
        } else if (f.confirmed || f.lines.isNotEmpty()) return HandlerResult.Done(null)
        // The yes was taken back after queueing (Keep on this device, or the cloud turned off): nothing goes up.
        if (cloudState() != CloudState.ON) return HandlerResult.Fail("cloud off")
        // 16.A7: the text built now must be the text approved at Send, or the sheet asks again.
        if (!jobStillApproved(jobId, Payload(Features.READ, promptFor(ticketId, f.noteText, small = false)))) {
            readsFlow.update { it + (ticketId to ReadProgress(fittingId, 0, 0, running = false)) }
            return HandlerResult.Done(null)
        }
        val kept = readParts(ticketId, fittingId, Chunk.wholeChunk(f.noteText), small = false, force = Side.CLOUD, queueOn429 = false, guard = source)
        val failed = readsFlow.value[ticketId]?.takeIf { it.fittingId == fittingId }?.lastFailure
        // Still 429: the same job waits again (the queue's quota wait), never a second job.
        if (failed == FailureKind.RATE_LIMITED) return HandlerResult.Retry(com.midknightltd.hybridkit.core.KitFailure(failed, "read"))
        // No access (App Check or sign in): the queue refreshes once, then holds the job as BLOCKED for "Try now".
        if (failed == FailureKind.APP_CHECK || failed == FailureKind.UNAUTHENTICATED) {
            return HandlerResult.Retry(com.midknightltd.hybridkit.core.KitFailure(failed, "read"))
        }
        // An answer that found the draft changed waits for "Use new lines"; the queue sees the new handVersion and keeps
        // this result on the SUPERSEDED job for S14's "Review returned lines".
        return HandlerResult.Done(if (kept > 0) """{"lines":$kept}""" else null)
    }

    private val chunksPerRead: Int by lazy { Shared.json("rules/limits.json").getValue("chunksPerRead").jsonPrimitive.content.toInt() }

    private suspend fun readParts(
        ticketId: String, fittingId: String, parts: List<com.midknightltd.chalkticket.logic.Span>, small: Boolean, force: Side?,
        again: Boolean = false, rest: Int? = null,
        /** False inside the read_note job itself: its 429 goes back to the queue, not into a second job. */
        queueOn429: Boolean = true,
        /**
         * Spec C 3747: the draft's handVersion when a queued read was saved. An answer that finds it changed by hand goes to
         * [proposals] ("Use new lines"), never onto the draft.
         */
        guard: String? = null,
    ): Int {
        var keptAside = 0
        val fit = ws.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return 0
        val note = fit.noteText
        val garment = Garment.fromString(ws.value.tickets[ticketId]?.garment ?: "other")
        // The fitting's own clause ids, so each line's sourceClauseIds point at stored clauses and fit the schema.
        val clauses = fit.review?.clauses.orEmpty().map { Clause(it.id, it.start, it.end) }
        var lost = 0
        var sides = mutableSetOf<Side>()
        var lastFailure: FailureKind? = null
        var retryAfterMs: Long? = null
        for ((i, part) in parts.withIndex()) {
            readsFlow.update { it + (ticketId to ReadProgress(fittingId, i + 1, parts.size, running = true, signalLostParts = lost)) }
            val prompt = KitPrompt(promptFor(ticketId, part.text, small))
            suspend fun readChunk(p: KitPrompt, side: Side?) = if (small) {
                router.obj(Features.READ, p, KitSchema(ReadAnswer.serializer(), "schemas/ai/read.wire.json") { ReadAnswer.firebaseAISchema() }, side)
                    .map { a -> a.lines.map { it.wire() } }
            } else {
                router.obj(Features.READ, p, KitSchema(ReadWholeAnswer.serializer(), "schemas/ai/read-whole.wire.json") { ReadWholeAnswer.firebaseAISchema() }, side)
                    .map { a -> a.lines.map { it.wire() } }.capped(com.midknightltd.chalkticket.ai.MAX_LINES)
            }
            // Spec 5c: an answer that throws on decode is asked once more. A second bad answer leaves the chunk with
            // no line, so rule R6 boxes its sentences.
            var result = readChunk(prompt, force)
            if (result is Mapped.Failed && result.askAgain) result = readChunk(prompt, force)
            when (result) {
                is Mapped.Ok -> {
                    fun check(wire: List<com.midknightltd.chalkticket.logic.WireLine>, side: Side) = Check.checkRead(
                        CheckInput(wire, CheckChunk(part.text, part.start), note, clauses, garment, if (side == Side.CLOUD) LineOrigin.cloud else LineOrigin.device) { newId() },
                    )
                    var side = result.side
                    var checked = check(result.value, side)
                    // Spec 5d (call C4), once per chunk: quotes not in the note get one repair turn on the same side,
                    // the C1 prompt, a blank line, then repair.txt. The repaired answer replaces the first; a line that
                    // still fails is dropped and its sentence boxed (R6). A repair call that fails keeps the first answer.
                    val failed = checked.dropped.filter { it.reason == "quote_not_in_note" }
                    if (failed.isNotEmpty()) {
                        val repair = Shared.text("prompts/repair.txt").trimEnd()
                            .replace("{N}", failed.size.toString())
                            .replace("{LIST}", failed.joinToString("\n") { "- \"${it.quote}\"" })
                        val fixed = readChunk(KitPrompt(prompt.text + "\n\n" + repair), side)
                        if (fixed is Mapped.Ok) { side = fixed.side; checked = check(fixed.value, side) }
                    }
                    sides += side
                    val changed = guard != null && fittingAt("$ticketId/$fittingId").let { it == null || it.confirmed || handVersion(it) != guard }
                    if (changed) keptAside += checked.lines.size
                    if (again || changed) {
                        val add = ReadProposal(checked.lines, checked.dropped.map { DroppedAnswer(it.reason, it.quote) }, setOf(side))
                        proposalsFlow.update { m -> val o = m[fittingId] ?: ReadProposal(); m + (fittingId to ReadProposal(o.lines + add.lines, o.dropped + add.dropped, o.sides + add.sides)) }
                    } else updateFitting(ticketId, fittingId) { x ->
                        x.copy(
                            lines = fitLines(x.lines, checked.lines), // 16.A15 S6: the 40 line cap
                            dropped = (x.dropped + checked.dropped.map { DroppedAnswer(it.reason, it.quote) }).take(40), // schema maxItems 40, as web
                            readAt = now(),
                            readBy = when {
                                sides.size > 1 -> "mixed"
                                Side.CLOUD in sides -> "cloud"
                                else -> "device"
                            },
                        )
                    }
                }
                is Mapped.Failed -> {
                    lastFailure = result.kind
                    // Spec 5c: a model answered twice with something that is not a reading. The fitting counts as read,
                    // so R6 boxes the chunk's sentences. The shape says the side: small on the device, whole in the cloud.
                    if (result.kind == FailureKind.BAD_OUTPUT && !again && (guard == null || fittingAt("$ticketId/$fittingId")?.let { !it.confirmed && handVersion(it) == guard } == true)) {
                        sides += force ?: if (small) Side.DEVICE else Side.CLOUD
                        updateFitting(ticketId, fittingId) { x ->
                            x.copy(readAt = now(), readBy = when { sides.size > 1 -> "mixed"; Side.CLOUD in sides -> "cloud"; else -> "device" })
                        }
                    }
                    if (result.kind == FailureKind.OFFLINE) lost++
                    if (result.kind == FailureKind.RATE_LIMITED) retryAfterMs = result.retryAfterMs ?: retryAfterMs
                }
            }
        }
        // Spec 5c "On a 429": every model in the step down list said 429. The note waits as a read_note job (its yes
        // is the Send already given, bound to this text) and reads when the cloud is free; the box says why.
        if (lastFailure == FailureKind.RATE_LIMITED && queueOn429 && !again && force != Side.DEVICE) {
            val job = queue.enqueue("read_note", payload = note, target = "$ticketId/$fittingId", approved = true, sourceVersion = guard ?: handVersion(fit))
            keepJobReceipt(job.id, Payload(Features.READ, promptFor(ticketId, note, small = false)))
            retryAfterMs?.let { wait -> env.jobStore.put(job.copy(nextTryAt = env.clock.nowMs() + wait)) }
        }
        setRest(fittingId, rest)
        readsFlow.update { it + (ticketId to ReadProgress(fittingId, parts.size, parts.size, running = false, signalLostParts = lost, lastFailure = lastFailure)) }
        if (lastFailure == null) usage.count("note_read_end") else usage.count("note_read_fail")
        return keptAside
    }

    private fun ReadLine.wire() = WireLine(part, op, side, amount, unit, basis, quote)

    // ---- prices, versions and the rest live in CoreActs.kt ----

    internal fun saveRaw(change: (Workspace) -> Workspace, vararg dirty: String): Boolean = save(change, *dirty)

    /** Link Google and the "This account has a shop" choice (S15). */
    val linkFlow: LinkFlow by lazy { LinkFlow(this) }

    /** Keeps this device's workspace as a file. False when the file could not be written. */
    internal fun archiveWorkspace(): Boolean = runCatching {
        env.store.archive("workspace-${env.clock.nowMs()}.json", StoreJson.encodeToString(Workspace.serializer(), ws.value))
        true
    }.getOrDefault(false)

    /**
     * Signs in to another account and puts [next] in place, with sync held so no record of this device reaches the
     * other account before the person's choice is in the workspace. False when the sign in or the save failed.
     */
    internal suspend fun switchAccount(credential: Any, next: (Workspace) -> Workspace): Boolean {
        val ok = syncLock.withLock {
            val uid = env.account.signInWith(credential) ?: return@withLock false
            synchronized(wsLock) {
                // The chosen records now belong to this account (R-23), so the next sync does not park them.
                val n = next(ws.value).copy(ownerUid = uid)
                try {
                    env.store.saveWorkspace(n)
                    ws.value = n
                    writeError.value = null
                    true
                } catch (e: Exception) {
                    writeError.value = e.message ?: "write failed"
                    false
                }
            }
        }
        if (ok) env.scope.launch { syncNow() }
        return ok
    }
    internal fun saveBookRaw(change: (CustomerBook) -> CustomerBook): Boolean = saveBook(change)

    /**
     * Acceptance row R-23: the records on this device belong to one signed in user. When another user is signed in,
     * the owner's workspace and customer book are kept as archive/owner-<uid>.json and the screens start empty; when
     * that user signs in again, they come back. Records nobody owned yet (first sign in, or an older build) are taken
     * by the user now signed in. False when a file could not be written: then nothing changes and nothing syncs.
     */
    internal fun adoptOwner(uid: String): Boolean = synchronized(wsLock) {
        val cur = ws.value
        val owner = cur.ownerUid
        if (owner == uid) return@synchronized true
        try {
            if (owner != null) env.store.archive(ownerPark(owner), StoreJson.encodeToString(OwnerPark.serializer(), OwnerPark(cur, book.value)))
            val back = env.store.readArchive(ownerPark(uid))?.let { runCatching { StoreJson.decodeFromString(OwnerPark.serializer(), it) }.getOrNull() }
            // Records nobody owned are kept whole as a file before a returning user's records take their place.
            if (owner == null && back != null && (cur.shop != null || cur.tickets.isNotEmpty())) check(archiveWorkspace()) { "could not keep the records" }
            val nextWs = when {
                back != null -> back.workspace
                owner == null -> cur
                else -> Workspace(tourDone = cur.tourDone)
            }.copy(ownerUid = uid)
            val nextBook = back?.customers ?: if (owner == null) book.value else CustomerBook()
            env.store.saveWorkspace(nextWs)
            env.store.saveCustomers(nextBook)
            ws.value = nextWs
            book.value = nextBook
            if (back != null) env.store.removeArchive(ownerPark(uid))
            writeError.value = null
            true
        } catch (e: Exception) {
            writeError.value = e.message ?: "write failed"
            false
        }
    }

    init {
        // R-23: when a different user is signed in (sign out, then another sign in), sync at once, which parks the
        // records of the user before, so nothing of theirs stays on screen.
        env.scope.launch {
            env.account.state.collect { s ->
                val owner = ws.value.ownerUid
                if (s is SignInState.SignedIn && owner != null && s.uid != owner) syncNow()
            }
        }
    }
    internal fun setRead(ticketId: String, p: ReadProgress?) = readsFlow.update { if (p == null) it - ticketId else it + (ticketId to p) }
}

/** Debug builds only: MainActivity sets a sink that logs why a model call failed. Release builds leave it null. */
object RunTrace {
    @Volatile var sink: ((String) -> Unit)? = null
}

/** The device is full: Android's IOException carries "ENOSPC (No space left on device)". */
internal fun noSpace(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(6).any { it is java.io.IOException && it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m } }

/** A model result reduced to what the screens need. */
sealed interface Mapped<out T> {
    data class Ok<T>(val value: T, val side: Side, val model: String?) : Mapped<T>
    /**
     * [retryAfterMs]: the wait a 429 asked for ("Please retry in 11h24m"), or null.
     * A refusal (safety, blocked words, personal data, recitation, an unsupported language; spec line 3815) comes from
     * the kit as [FailureKind.GUARDRAIL]. It opens manual work: it is never asked again or repaired.
     */
    data class Failed(val kind: FailureKind, val retryAfterMs: Long? = null) : Mapped<Nothing> {
        /** Spec 5c: a broken answer is asked once more. A refusal is GUARDRAIL, never BAD_OUTPUT, so it is not. */
        val askAgain: Boolean get() = kind == FailureKind.BAD_OUTPUT
    }
}

/** A list over the shared cap is a bad answer, as the full schema says (the model schema leaves the cap out). */
fun <T> Mapped<List<T>>.capped(max: Int): Mapped<List<T>> =
    if (this is Mapped.Ok && value.size > max) Mapped.Failed(FailureKind.BAD_OUTPUT) else this

fun <T, R> RunResult<T>.map(f: (T) -> R): Mapped<R> = when (this) {
    is RunResult.Ok -> Mapped.Ok(f(reply.value), reply.side, reply.cloudModel ?: reply.deviceModelName)
    is RunResult.Failed -> {
        RunTrace.sink?.invoke(
            "${failure.kind.word} http=${failure.httpStatus} tried=$triedModels | " +
                generateSequence(failure as Throwable) { it.cause }.take(6).joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message?.take(300)}" },
        )
        Mapped.Failed(failure.kind, failure.retryAfterMs)
    }
}

/** Spec 16.A15 S6: the most lines one fitting holds (`shared/rules/limits.json` linesPerFitting, 40). */
val LINES_PER_FITTING: Int by lazy { (Shared.json("rules/limits.json").getValue("linesPerFitting") as kotlinx.serialization.json.JsonPrimitive).content.toInt() }

/** Lines added to a fitting up to the cap: none already there moves, and lines past the cap are not added (their
 * clauses stay unread in the note, and S6 says "This fitting has 40 lines. Continue in another fitting."). */
fun fitLines(have: List<com.midknightltd.chalkticket.logic.Line>, add: List<com.midknightltd.chalkticket.logic.Line>): List<com.midknightltd.chalkticket.logic.Line> =
    have + add.take(maxOf(0, LINES_PER_FITTING - have.size))
