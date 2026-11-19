package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.base.KitFirebase
import com.midknightltd.hybridkit.base.LinkResult
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The shop's account: sign in, and the writes that copy device records into it. */
interface Account {
    val state: StateFlow<SignInState>
    suspend fun ensure(online: Boolean): SignInState
    /** Writes one record. True once the account has it. */
    suspend fun write(path: String, data: JsonObject): Boolean
    /** The last write was refused for the account's service quota (Firestore RESOURCE_EXHAUSTED, spec 16.A15). */
    val lastWriteBusy: Boolean get() = false
    suspend fun delete(path: String): Boolean
    /** Adds usage counts to shops/{uid}/usage/{month} with increment (spec 4h). True once the account has them. */
    suspend fun addCounts(path: String, month: String, incs: Map<String, Int>): Boolean
    /** The ids in one collection, or null when the account could not be read. */
    suspend fun listIds(collection: String): List<String>?
    /** Deletes the sign in account itself. False when Firebase wants a fresh sign in first. */
    suspend fun deleteUser(): Boolean
    suspend fun signOut()
    /** Link Google with an ID token from the picker; the shop keeps its user id (S15). */
    suspend fun linkGoogle(idToken: String): LinkResult
    /** Reads the shop of the account behind [credential] without leaving this sign in. Null when that fails. */
    suspend fun peekShop(credential: Any): ShopTree?
    /** Signs in as the account behind [credential]. Its user id, or null when that failed. */
    suspend fun signInWith(credential: Any): String?
    /** "Search all tickets" (16.A15 S2): this account's tickets that match, with their fittings and versions. Null when unread. */
    suspend fun searchTickets(search: String): ShopTree? = null
}

/** No account at all (tests, captures, and a first run before sign in works). */
class LocalOnlyAccount(initial: SignInState = SignInState.NeedsSignal, var acceptWrites: Boolean = false) : Account {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<SignInState> get() = s
    // A background sync writes while a test reads: every change holds [lock], and every read is a copy taken under it.
    private val lock = Any()
    private val store = LinkedHashMap<String, JsonObject>()
    private val logged = ArrayList<Logged>()
    /** What the account holds now: a copy, safe to walk while the sync writes. */
    val written: Map<String, JsonObject> get() = synchronized(lock) { LinkedHashMap(store) }
    /** Every write, in order, as FirestoreAccount would send it (tests save it for the rules replay). */
    data class Logged(val op: String, val path: String, val data: Map<String, Any?>?)
    /** A copy of the writes so far. */
    val log: List<Logged> get() = synchronized(lock) { ArrayList(logged) }
    override suspend fun ensure(online: Boolean): SignInState = s.value
    /** Test hook: a write over one of these paths, once it exists, is refused (one rule saying no to the change). */
    val refuseChange: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Test hook: these paths are left out of the next listing of their collection (a copy that did not see them yet). */
    val hideOnce: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Test hook: every write is refused for the service quota, as Firestore's RESOURCE_EXHAUSTED. */
    @Volatile var quotaBusy = false
    override val lastWriteBusy: Boolean get() = quotaBusy
    override suspend fun write(path: String, data: JsonObject): Boolean {
        if (quotaBusy) return false
        synchronized(lock) {
            if (!acceptWrites || (path in refuseChange && path in store)) return false
            store[path] = data
            logged += Logged("set", path, cloudFields(data))
        }
        return true
    }
    override suspend fun delete(path: String): Boolean {
        synchronized(lock) {
            store.remove(path)
            if (acceptWrites) logged += Logged("delete", path, null)
        }
        return acceptWrites
    }
    /** Read from the test thread while a background sync writes: safe across threads. */
    val counts: MutableMap<String, MutableMap<String, Int>> = java.util.concurrent.ConcurrentHashMap()
    override suspend fun addCounts(path: String, month: String, incs: Map<String, Int>): Boolean {
        if (!acceptWrites) return false
        synchronized(lock) { logged += Logged("merge", path, countFields(month, incs)) }
        val m = counts.getOrPut(path) { java.util.concurrent.ConcurrentHashMap() }
        for ((k, n) in incs) m.merge(k, n, Int::plus)
        return true
    }
    override suspend fun listIds(collection: String): List<String>? {
        if (!acceptWrites) return null
        val keys = synchronized(lock) { store.keys.toList() }.filter { it.startsWith("$collection/") && it.removePrefix("$collection/").none { c -> c == '/' } }
        val hidden = keys.filter { it in hideOnce }.toSet()
        hideOnce -= hidden
        return keys.filter { it !in hidden }.map { it.substringAfterLast('/') }
    }
    var userDeleted = false
    /** Test hook: the sign in cannot be deleted (Firebase "requires recent login"). */
    var refuseUserDelete = false
    override suspend fun deleteUser(): Boolean {
        if (!acceptWrites || refuseUserDelete) return false
        userDeleted = true
        s.value = SignInState.Unknown
        return true
    }
    override suspend fun signOut() {
        s.value = SignInState.Unknown
    }
    var linkAnswer: LinkResult = LinkResult.Failed("no account")
    var linkedWith: String? = null
        private set
    override suspend fun linkGoogle(idToken: String): LinkResult {
        linkedWith = idToken
        val a = linkAnswer
        val now = s.value
        if (a is LinkResult.Linked && now is SignInState.SignedIn) s.value = now.copy(linkedEmail = a.email)
        return a
    }
    /** The other account's shop for [peekShop]; null means it could not be read. */
    var otherShop: ShopTree? = null
    /** The other account's user id for [signInWith]; null means the sign in fails. */
    var otherUid: String? = "uid-account"
    override suspend fun peekShop(credential: Any): ShopTree? = otherShop

    /** Test hook: what this account holds for "Search all tickets", and each search asked of it. */
    @Volatile var accountTree: ShopTree? = null
    val searches: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    override suspend fun searchTickets(search: String): ShopTree? {
        searches += search
        val tree = accountTree ?: return null
        val found = tree.tickets.filter { ticketMatches(it, search) }
        val ids = found.map { it.id }.toSet()
        return ShopTree(null, found, tree.fittings.filterKeys { it in ids }, tree.versions.filterKeys { it in ids }, emptyList())
    }
    override suspend fun signInWith(credential: Any): String? = otherUid?.also { s.value = SignInState.SignedIn(it, null) }
}

/** Firestore under shops/{uid}. Firestore keeps unsent writes in its own cache across a restart. */
class FirestoreAccount(private val kit: KitFirebase) : Account {
    override val state: StateFlow<SignInState> get() = kit.signInState
    override suspend fun ensure(online: Boolean): SignInState = kit.ensureSignedIn(online)

    @Volatile private var busy = false
    override val lastWriteBusy: Boolean get() = busy

    override suspend fun write(path: String, data: JsonObject): Boolean = try {
        kit.firestore.document(path).set(cloudFields(data)).await()
        busy = false
        true
    } catch (e: Exception) {
        busy = generateSequence(e as Throwable) { it.cause }.take(6).any {
            (it is com.google.firebase.firestore.FirebaseFirestoreException && it.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED) ||
                "RESOURCE_EXHAUSTED" in it.message.orEmpty()
        }
        false
    }

    override suspend fun delete(path: String): Boolean = runCatching {
        kit.firestore.document(path).delete().await()
        true
    }.getOrDefault(false)

    override suspend fun addCounts(path: String, month: String, incs: Map<String, Int>): Boolean = runCatching {
        kit.firestore.document(path).set(countFields(month, incs), com.google.firebase.firestore.SetOptions.merge()).await()
        true
    }.getOrDefault(false)

    /** From the server, never the cache: Delete my data must see what the account really holds. */
    override suspend fun listIds(collection: String): List<String>? = runCatching {
        kit.firestore.collection(collection).get(com.google.firebase.firestore.Source.SERVER).await().documents.map { it.id }
    }.getOrNull()

    override suspend fun deleteUser(): Boolean = runCatching {
        kit.auth.currentUser?.delete()?.await()
        true
    }.getOrDefault(false)

    override suspend fun signOut() = kit.signOut()

    override suspend fun linkGoogle(idToken: String): LinkResult = kit.linkGoogle(idToken)

    override suspend fun peekShop(credential: Any): ShopTree? =
        (credential as? com.google.firebase.auth.AuthCredential)?.let { c -> kit.peek(c) { db, uid -> readTree(db, uid) } }

    override suspend fun searchTickets(search: String): ShopTree? = runCatching {
        val uid = kit.auth.currentUser?.uid ?: return null
        readTree(kit.firestore, uid) { ticketMatches(it, search) }
    }.getOrNull()

    override suspend fun signInWith(credential: Any): String? =
        ((credential as? com.google.firebase.auth.AuthCredential)?.let { kit.signInWith(it) } as? SignInState.SignedIn)?.uid

    /**
     * One account's shop, tickets, fittings, versions and prices. Each record is checked against its schema (spec C 3655);
     * one that fails or does not decode stays out and is listed in [ShopTree.bad] for "Cannot open this record".
     */
    private suspend fun readTree(db: com.google.firebase.firestore.FirebaseFirestore, uid: String, only: ((Ticket) -> Boolean)? = null): ShopTree {
        val base = "shops/$uid"
        fun obj(m: Map<String, Any?>, extra: Map<String, String> = emptyMap()) =
            JsonObject(m.mapValues { fromCloud(it.value) } + extra.mapValues { JsonPrimitive(it.value) })
        val bad = mutableListOf<BadRecord>()
        suspend fun docs(path: String) = db.collection(path).get().await().documents.mapNotNull { d -> d.data?.let { "$path/${d.id}" to it } }
        val shop = if (only != null) null else db.document(base).get().await().data?.let { RemoteRecords.check("shop", base, obj(it), Shop.serializer(), bad) }
        val tickets = docs("$base/tickets").mapNotNull { (p, m) -> RemoteRecords.check("ticket", p, obj(m), Ticket.serializer(), bad) }.filter { only?.invoke(it) ?: true }
        val fittings = tickets.associate { t -> t.id to docs("$base/tickets/${t.id}/fittings").mapNotNull { (p, m) -> RemoteRecords.check("fitting", p, obj(m, mapOf("ticketId" to t.id)), StoredFitting.serializer(), bad) } }
        val versions = tickets.associate { t -> t.id to docs("$base/tickets/${t.id}/versions").mapNotNull { (p, m) -> RemoteRecords.check("version", p, obj(m, mapOf("ticketId" to t.id)), Version.serializer(), bad) } }
        val prices = if (only != null) emptyList() else docs("$base/priceRows").mapNotNull { (p, m) -> RemoteRecords.check("price", p, obj(m), PriceRowRec.serializer(), bad) }
        return ShopTree(shop, tickets, fittings, versions, prices, bad)
    }

    /** A Firestore value as the device store keeps it: timestamps back to ISO text. */
    private fun fromCloud(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is com.google.firebase.Timestamp -> JsonPrimitive(v.toDate().toInstant().toString())
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to fromCloud(it.value) })
        is List<*> -> JsonArray(v.map { fromCloud(it) })
        else -> JsonPrimitive(v.toString())
    }

}

/**
 * A record as the Firestore fields FirestoreAccount sends. Top level time keys become Firestore timestamps; the rules
 * refuse them as text. Tests save this map for the rules replay (shared/fixtures/sync-payloads/android.json).
 */
internal fun cloudFields(o: JsonObject): Map<String, Any?> = o.mapValues { (k, v) ->
    if (k in CloudShape.TIME_KEYS && v is JsonPrimitive && v.isString) {
        com.google.firebase.Timestamp(java.util.Date.from(java.time.Instant.parse(v.content)))
    } else {
        plain(v)
    }
}

/** A month's usage counts as sent with merge: each count is FieldValue.increment (spec 4h). */
internal fun countFields(month: String, incs: Map<String, Int>): Map<String, Any?> = mapOf(
    "schemaVersion" to 1, "month" to month, "platform" to "android",
    "counts" to incs.mapValues { com.google.firebase.firestore.FieldValue.increment(it.value.toLong()) },
)

private fun toMap(o: JsonObject): Map<String, Any?> = o.mapValues { plain(it.value) }

private fun plain(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> toMap(e)
    is JsonArray -> e.map { plain(it) }
    is JsonPrimitive -> when {
        e.isString -> e.content
        e.booleanOrNull != null -> e.booleanOrNull
        e.longOrNull != null -> e.longOrNull
        else -> e.doubleOrNull
    }
}
