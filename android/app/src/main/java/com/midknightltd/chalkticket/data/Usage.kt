package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.hybridkit.telemetry.Telemetry
import com.midknightltd.hybridkit.telemetry.capCount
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

    /** Counts one act by its fixed name. */
    fun count(name: String) {
        if (!telemetry.log(name)) return
        if (!enabled()) return
        synchronized(buf) { buf[name] = capCount((buf[name] ?: 0) + 1) }
    }

    fun pending(): Map<String, Int> = synchronized(buf) { LinkedHashMap(buf) }

    /** Sends the waiting counts with [write]. A failed write keeps them for the next flush. */
    suspend fun flush(write: suspend (month: String, incs: Map<String, Int>) -> Boolean): Boolean {
        if (!enabled()) { clear(); return true }
        val take = synchronized(buf) { LinkedHashMap(buf).also { buf.clear() } }
        if (take.isEmpty()) return true
        val ok = runCatching { write(month(), take) }.getOrDefault(false)
        if (!ok) synchronized(buf) { for ((k, n) in take) buf[k] = capCount((buf[k] ?: 0) + n) }
        return ok
    }

    /** Delete my data: the waiting counts and the kept events go too. */
    fun clear() {
        synchronized(buf) { buf.clear() }
        telemetry.clear()
    }
}
