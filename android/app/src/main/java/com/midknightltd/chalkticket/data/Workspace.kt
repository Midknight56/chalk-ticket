package com.midknightltd.chalkticket.data

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything the shop keeps, as one value. The screens read it; every change makes a new one. */
@Serializable
data class Workspace(
    val shop: Shop? = null,
    val tickets: Map<String, Ticket> = emptyMap(),
    val fittings: Map<String, List<StoredFitting>> = emptyMap(),
    val versions: Map<String, List<Version>> = emptyMap(),
    val priceRows: List<PriceRowRec> = emptyList(),
    /** Masked note drafts by ticket id, kept until the note is read or discarded. */
    val drafts: Map<String, String> = emptyMap(),
    val lastSent: SentRecord? = null,
    /** Record paths (shops/{uid}/...) written on this device and not yet acknowledged by the account. */
    val unsynced: Set<String> = emptySet(),
    val tourDone: Boolean = false,
    /** The signed in user these records belong to (R-23). Another user's sign in parks them (Core.adoptOwner). */
    val ownerUid: String? = null,
) {
    fun ticket(id: String): Ticket? = tickets[id]
    fun fittingsOf(id: String): List<StoredFitting> = fittings[id].orEmpty().sortedBy { it.seq }
    fun versionsOf(id: String): List<Version> = versions[id].orEmpty().sortedByDescending { it.n }
    val openTickets: List<Ticket> get() = tickets.values.filter { it.state in OPEN_STATES }
    val closedTickets: List<Ticket> get() = tickets.values.filter { it.state !in OPEN_STATES }

    companion object {
        val OPEN_STATES = setOf("draft", "fitted", "approved", "in_work", "ready")
    }
}

/** Customers live in their own file so no account write ever reads them. */
@Serializable
data class CustomerBook(val customers: Map<String, Customer> = emptyMap())

val StoreJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** One file per kind under the app's no backup folder. Each write goes to a temp file and is then moved in place. */
interface DeviceStore {
    fun loadWorkspace(): Workspace
    fun saveWorkspace(w: Workspace)
    fun loadCustomers(): CustomerBook
    fun saveCustomers(c: CustomerBook)
    /** Keeps a copy of this device's workspace as a file (archive/), for "Open it" on another account's shop. */
    fun archive(name: String, text: String)
    fun clear()
    /** A file kept by [archive], or null when there is none. A store that keeps no files reads none. */
    fun readArchive(name: String): String? = null
    fun removeArchive(name: String): Unit = error("not removed: this store keeps no files")
    /** The names of the files kept by [archive] (Older shops reads the workspace ones). A store that keeps none lists none. */
    fun archiveNames(): List<String> = emptyList()
}

class FileStore(private val dir: File) : DeviceStore {
    private val workspaceFile get() = File(dir, "local/workspace.json")
    private val customerFile get() = File(dir, "local/customers.json")

    override fun loadWorkspace(): Workspace = load(workspaceFile) { StoreJson.decodeFromString(Workspace.serializer(), it) } ?: Workspace()
    override fun saveWorkspace(w: Workspace) = write(workspaceFile, StoreJson.encodeToString(Workspace.serializer(), w))
    override fun loadCustomers(): CustomerBook = load(customerFile) { StoreJson.decodeFromString(CustomerBook.serializer(), it) } ?: CustomerBook()
    override fun saveCustomers(c: CustomerBook) = write(customerFile, StoreJson.encodeToString(CustomerBook.serializer(), c))
    override fun archive(name: String, text: String) = write(File(dir, "archive/$name"), text)
    override fun readArchive(name: String): String? = File(dir, "archive/$name").takeIf { it.exists() }?.readText(Charsets.UTF_8)
    override fun removeArchive(name: String) { File(dir, "archive/$name").delete() }
    override fun archiveNames(): List<String> = File(dir, "archive").listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.map { it.name }.orEmpty()

    override fun clear() {
        workspaceFile.delete()
        customerFile.delete()
    }

    /** No file yet is a new shop. A file that is there but cannot be read throws: it is never taken as empty. */
    private fun read(f: File): String? = if (f.exists()) f.readText(Charsets.UTF_8) else null

    /** Reads and decodes [f]. On a failure it first keeps a copy beside it (`<name>.damaged`), then throws. */
    private fun <T> load(f: File, decode: (String) -> T): T? = try {
        read(f)?.let(decode)
    } catch (e: Exception) {
        runCatching { val copy = File(f.parentFile, f.name + ".damaged"); if (!copy.exists()) f.copyTo(copy) }
        throw e
    }

    private fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "could not save ${f.name}" }
        }
    }
}

/**
 * Data safety: used when a saved file is there but could not be read. Every write is refused, so the empty start can
 * never be saved over the real records. The file stays as it is for the next start (or a repair).
 */
class ReadOnlyStore(private val real: DeviceStore) : DeviceStore {
    /** Set by Core.retryLoad once the files read again: writes go through from then on. */
    @Volatile var open = false
    override fun loadWorkspace(): Workspace = real.loadWorkspace()
    override fun saveWorkspace(w: Workspace) = if (open) real.saveWorkspace(w) else error("not saved: the saved work could not be read")
    override fun loadCustomers(): CustomerBook = real.loadCustomers()
    override fun saveCustomers(c: CustomerBook) = if (open) real.saveCustomers(c) else error("not saved: the saved work could not be read")
    override fun archive(name: String, text: String) = if (open) real.archive(name, text) else error("not saved: the saved work could not be read")
    override fun readArchive(name: String): String? = real.readArchive(name)
    override fun archiveNames(): List<String> = real.archiveNames()
    override fun clear() = if (open) real.clear() else error("not cleared: the saved work could not be read")
}

/** For tests and captures: keeps everything in memory. */
class MemoryStore(var workspace: Workspace = Workspace(), var customers: CustomerBook = CustomerBook(), var failWrites: Boolean = false) : DeviceStore {
    override fun loadWorkspace() = workspace
    /** Tests only: runs before each workspace write, to hold a write at a chosen moment. */
    var onSave: ((Workspace) -> Unit)? = null
    override fun saveWorkspace(w: Workspace) {
        check(!failWrites) { "write failed" }
        onSave?.invoke(w)
        workspace = w
    }
    override fun loadCustomers() = customers
    override fun saveCustomers(c: CustomerBook) {
        check(!failWrites) { "write failed" }
        customers = c
    }
    val archives = mutableMapOf<String, String>()
    override fun archive(name: String, text: String) {
        check(!failWrites) { "write failed" }
        archives[name] = text
    }
    override fun clear() {
        workspace = Workspace()
        customers = CustomerBook()
    }
    override fun readArchive(name: String): String? = archives[name]
    override fun removeArchive(name: String) { check(!failWrites) { "write failed" }; archives.remove(name) }
    override fun archiveNames(): List<String> = archives.keys.toList()
}

/** What one signed in user's records are kept as while another user is signed in (R-23, Core.adoptOwner). */
@kotlinx.serialization.Serializable
data class OwnerPark(val workspace: Workspace, val customers: CustomerBook)

/** The file name of a user's kept records. Only letters, digits, - and _ of the user id are used. */
internal fun ownerPark(uid: String): String = "owner-" + uid.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + ".json"
