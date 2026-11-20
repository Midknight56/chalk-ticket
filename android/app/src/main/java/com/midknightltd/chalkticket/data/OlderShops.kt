package com.midknightltd.chalkticket.data

import java.time.Instant
import kotlinx.coroutines.launch

/**
 * Older shops (S15, spec line 3497: "Open it" keeps the guest workspace on this device, unselected). Each is a kept
 * workspace file, archive/workspace-<ms>.json, written by [Core.archiveWorkspace] before an open or a move.
 */
data class OlderShop(val name: String, val savedAt: String?, val workspace: Workspace)

private val KEPT = Regex("""^workspace-(\d+)\.json$""")

/** The kept shops on this device, newest first. A file that does not read as a workspace is left out (and left in place). */
fun Core.olderShops(): List<OlderShop> = env.store.archiveNames().mapNotNull { name ->
    val ms = KEPT.find(name)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
    val ws = env.store.readArchive(name)?.let { runCatching { StoreJson.decodeFromString(Workspace.serializer(), it) }.getOrNull() } ?: return@mapNotNull null
    OlderShop(name, Instant.ofEpochMilli(ms).toString(), ws)
}.sortedByDescending { it.savedAt }

/**
 * "Use this shop here": the shop in use is kept first (if that fails, nothing changes), then the kept one replaces it
 * for the account in use, every record marked to go up (sync never removes a record from the account). The kept file
 * goes once its shop is in use. Customers stay as they are: they never leave this device. False when it did not open.
 */
fun Core.useOlderShop(name: String): Boolean {
    val kept = olderShops().firstOrNull { it.name == name }?.workspace ?: return false
    if (!archiveWorkspace()) return false
    val cur = workspace.value
    // The account's shop record keeps its shopId and createdAt (firestore.rules refuses a change to either); the kept
    // shop's settings (name, unit, currency, tax and the rest) come back into it.
    val shop = kept.shop?.let { k -> cur.shop?.let { c -> k.copy(shopId = c.shopId, createdAt = c.createdAt, updatedAt = now()) } ?: k }
    val next = kept.copy(shop = shop, ownerUid = cur.ownerUid, unsynced = emptySet(), tourDone = true, lastSent = cur.lastSent)
    val dirty = buildList {
        if (next.shop != null) add("shop")
        next.tickets.keys.forEach { add("ticket/$it") }
        next.fittings.forEach { (t, fs) -> fs.forEach { add("fitting/$t/${it.id}") } }
        next.versions.forEach { (t, vs) -> vs.forEach { add("version/$t/${it.id}") } }
        next.priceRows.forEach { add("price/${it.id}") }
    }
    if (!saveRaw({ next }, *dirty.toTypedArray())) return false
    runCatching { env.store.removeArchive(name) }
    env.scope.launch { syncNow() }
    return true
}
