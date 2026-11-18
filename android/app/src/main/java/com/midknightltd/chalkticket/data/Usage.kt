package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.hybridkit.telemetry.Telemetry
import com.midknightltd.hybridkit.telemetry.capCount
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Usage counts (spec 4h), as web: the app counts its own acts. No analytics library. Only the names in
 * shared/rules/events.json get through (the kit's event logger refuses any other name and every parameter). Counts wait
 * in memory, at most 999 per name, and go to shops/{uid}/usage/{YYYY-MM} with increment. Nothing is counted or sent
 * while "Share usage counts" is off.
 */
class Usage(
    private val enabled: () -> Boolean,
    strict: Boolean,
    private val month: () -> String = { LocalDate.now().toString().take(7) },
) {
    companion object {
        val NAMES: List<String> get() = Shared.json("rules/events.json").keys.filter { !it.startsWith("$") }
    }

    /** The kit's logger: refuses names not in the table (throws when strict). */
    val telemetry = Telemetry(NAMES.associateWith { emptyMap() }, strict)
    private val buf = LinkedHashMap<String, Int>()
    /** Counts on their way to the account: still counts until the write answers (guarded by [buf]). */
    private val sending = LinkedHashMap<String, Int>()

    /** Counts one act by its fixed name. */
    fun count(name: String) {
        if (!telemetry.log(name)) return
        if (!enabled()) return
        synchronized(buf) { buf[name] = capCount((buf[name] ?: 0) + 1) }
    }

    /** Counts not yet in the account: waiting, or in a write that has not answered. */
    fun pending(): Map<String, Int> = synchronized(buf) {
        LinkedHashMap(buf).also { out -> for ((k, n) in sending) out[k] = (out[k] ?: 0) + n }
    }

    /** Sends the waiting counts with [write]. A failed write keeps them for the next flush. */
    private val flushing = kotlinx.coroutines.sync.Mutex()

    /** Runs [read] when no send is running, so a count is in one place only: here or in the account. */
    suspend fun <T> settled(read: () -> T): T = flushing.withLock { read() }

    suspend fun flush(write: suspend (month: String, incs: Map<String, Int>) -> Boolean): Boolean = flushing.withLock { flushNow(write) }

    private suspend fun flushNow(write: suspend (month: String, incs: Map<String, Int>) -> Boolean): Boolean {
        if (!enabled()) { clear(); return true }
        val take = synchronized(buf) {
            LinkedHashMap(buf).also { t -> buf.clear(); for ((k, n) in t) sending[k] = (sending[k] ?: 0) + n }
        }
        if (take.isEmpty()) return true
        val ok = runCatching { write(month(), take) }.getOrDefault(false)
        synchronized(buf) {
            for ((k, n) in take) { val left = (sending[k] ?: 0) - n; if (left > 0) sending[k] = left else sending.remove(k) }
            if (!ok) for ((k, n) in take) buf[k] = capCount((buf[k] ?: 0) + n)
        }
        return ok
    }

    /** Delete my data: the waiting counts and the kept events go too. */
    fun clear() {
        synchronized(buf) { buf.clear(); sending.clear() }
        telemetry.clear()
    }
}
