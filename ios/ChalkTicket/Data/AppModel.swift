import ChalkLogic
import Foundation
import FoundationModels
import HybridKit
import HybridKitFirebase
#if DEBUG
import HybridKitTesting
#endif
import Observation
import OSLog

/// The app's state and its acts. Every record lives in the local workspace; the Firestore store takes over at the
/// first sign in.
@MainActor @Observable
final class AppModel {
  static let firstRunKey = "chalk.firstRunDone"
  static let log = Logger(subsystem: "com.midknightltd.chalkticket", category: "model")

  let rules: Rules
  let maps: GarmentMaps
  let copyTable: CopyTable
  let units: Units
  let guards: [String: SchemaGuard]
  let workspace: LocalStore
  let customerStore: LocalStore
  let gate: ModelGate
  let sharedURL: URL
  let signal = SignalHub()
  let remote = RemoteValues()
  let config: KitConfig
  /// The model backend: the real one when the build holds the Firebase config, else the no model backend. The
  /// scripted model only runs in debug screen runs (`Launch.scripted`) and in tests that pass it in.
  let backend: any ModelBackend
  @ObservationIgnored private let credentialClock: any HybridKit.Clock
  #if DEBUG
  let fake: FakeBackend?
  #endif
  /// Every What goes up question, one sheet at a time.
  let asks: AskQueue
  var read: ReadService!
  var prices: PriceService!
  var second: SecondReadService!
  /// Every model run on this device, for S14 (kept in the defaults).
  private(set) var ledger = Ledger()
  var copy: CopyService!
  /// Usage counts (PRIVACY.md): names only, no text, id, name or time.
  var usage: Usage!

  var shop: Shop?
  var tickets: [Ticket] = []
  var customers: [Customer] = []
  var gateState: ModelGate.State
  var firstRunDone: Bool
  var signedIn = false
  /// The Google or Apple account linked to this shop, for S15.
  var linkedEmail: String?
  /// Link this shop (Firebase in the app, a fake in tests, nil with no config).
  @ObservationIgnored var linker: (any AccountLinker)?
  @ObservationIgnored lazy var link = LinkFlow(app: self)
  var storeUnreadable = false
  var lastError: String?
  /// Why the last local save failed, until a save works: err.notSaved shows above every screen (spec line 4034).
  var saveError: String?
  /// The device is full (16.A15): edits stay in memory and err.storage shows with Save a backup file.
  var storageFull = false
  /// Bumped on every store write, so screens that read fittings, versions or prices redraw.
  var revision = 0
  /// The account the records sync to (`shops/{uid}`): Firestore in the real app, a test account in tests, else nil.
  @ObservationIgnored var account: (any ChalkAccount)?
  /// Workspace keys saved here and not yet in the account (kept in unsynced.json beside the workspace).
  var unsynced: Set<String> = []
  /// Records that fail their schema: they are not sent (key: problems).
  var syncProblems: [String: [String]] = [:]
  /// The account refused a write for its service quota (spec C line 4053): records wait on the device until a write
  /// goes through.
  var syncBusy = false
  /// Sync runs one after another on this chain.
  @ObservationIgnored var syncTask: Task<Void, Never>?
  /// True while Delete my data runs: no sync starts.
  @ObservationIgnored var deleting = false
  /// The version each Hold to approve press made (T-48): a press that fires twice gives back the same version.
  @ObservationIgnored var pressVersions: [String: String] = [:]

  init(shared: URL? = nil, folder: URL? = nil, defaults: UserDefaults = .standard,
       availability: (@Sendable () -> DeviceAvailability)? = nil,
       backend: (any ModelBackend)? = nil, account: (any ChalkAccount)? = nil,
       credentialClock: any HybridKit.Clock = SystemClock()) {
    let sharedURL = shared ?? Bundle.main.url(forResource: "shared", withExtension: nil)!
    #if DEBUG
    let availability = Launch.availability ?? availability
    #endif
    self.sharedURL = sharedURL
    rules = try! Rules(shared: sharedURL)
    Words.shared = rules
    maps = try! GarmentMaps(shared: sharedURL, rules: rules)
    copyTable = try! CopyTable(rules: rules)
    Drawings.maps = maps
    units = Units(rules)
    guards = (try? SchemaGuard.folder(sharedURL.appending(path: "schemas"))) ?? [:]
    workspace = LocalStore(file: "workspace.json", folder: folder, guards: guards)
    customerStore = LocalStore(file: "customers.json", folder: folder, guards: guards)
    let made: any ModelBackend
    #if DEBUG
    if let backend {
      made = backend
      fake = nil
    } else if Launch.scripted {
      let scripted = FakeBackend([], availability: (availability ?? AppModel.appleAvailability)())
      made = scripted
      fake = scripted
    } else {
      made = HybridStart.backend(appCheck: .debug, remoteDefaults: Self.configDefaults(sharedURL))
      fake = nil
    }
    #else
    made = backend ?? HybridStart.backend(appCheck: .appAttest, remoteDefaults: Self.configDefaults(sharedURL))
    #endif
    self.backend = made
    self.credentialClock = credentialClock
    // The gate asks the backend unless a test or a screen run names the device state.
    let scripted = availability?()
    gate = scripted.map { state in ModelGate(read: { state }, initial: state) } ?? ModelGate(backend: made)
    gateState = gate.state
    let real = made is FirebaseBackend
    config = Self.kitConfig(sharedURL, source: real ? RemoteConfigSource() : remote, defaults: defaults)
    self.defaults = defaults
    asks = AskQueue(memory: AskQueue.memory(defaults))
    ledger = Ledger(store: DefaultsLedgerStore(defaults))
    firstRunDone = defaults.bool(forKey: Self.firstRunKey)
    reload()
    unsynced = loadUnsynced()
    self.account = account
    if account == nil, real { self.account = FirestoreChalkAccount() }
    if real { linker = FirebaseAccountLinker() }
    usage = Usage(shared: sharedURL) { [weak self] in self?.shop?.shareUsage ?? true }
    read = ReadService(app: self)
    copy = CopyService(app: self)
    prices = PriceService(app: self)
    second = SecondReadService(app: self)
    signal.path.onChange = { [weak self] on in
      Task { @MainActor in
        self?.read.signalChanged(on)
        await self?.prices.signalChanged(on)
        await self?.second.signalChanged(on)
        // Sync when the signal returns (CH-IOS-GAPS 1.3).
        if on { await self?.syncNow() }
      }
    }
    workspace.onSaved = { [weak self] keys in self?.markUnsynced(keys) }
    for store in [workspace, customerStore] {
      store.onResult = { [weak self] error in
        self?.saveError = error
        if error == nil { self?.storageFull = false }
      }
      store.onFull = { [weak self] in self?.storageFull = true }
    }
    #if DEBUG
    if Launch.seed { seedForScreens() }
    applyModelFlags()
    #endif
    if real {
      usage.writer = FirestoreUsageWriter(online: { [signal] in signal.isOnline }, shop: { [weak self] in await self?.shop })
      usage.start()
      localCache = FirebaseLocalCache()
      connect()
    }
  }

  func modelRouter(credentialWait: CredentialWait? = nil) -> HybridRouter {
    HybridRouter(
      backend: backend, gate: gate, signal: signal, cloudSwitch: config, ledger: ledger,
      credentialClock: credentialClock, onCredentialWait: { [weak self] _ in
        guard let self, let credentialWait, !Task.isCancelled else { return }
        await self.showCredentialWait(credentialWait)
      })
  }

  func runModel<T: Generable>(_ feature: FeatureSpec, prompt: String, generating type: T.Type,
                              credentialWait: CredentialWait?,
                              check: @escaping @Sendable (T) -> HybridKit.CheckResult = { _ in .pass }) async -> RunOutcome<T> {
    defer { credentialWait?.text = nil }
    return await modelRouter(credentialWait: credentialWait).run(feature, prompt: prompt, generating: type, check: check)
  }

  private func showCredentialWait(_ wait: CredentialWait) {
    let hasUID = backend is FirebaseBackend ? FirebaseBase.uid != nil : signedIn
    wait.text = hasUID ? T("ai.wait.cloud") : T("ai.wait.signIn")
  }

  /// 10.2b: the install id delete that waited for signal. A failure stays pending for the next start.
  static func retryInstallDelete(pending: Bool, delete: () async throws -> Void) async {
    guard pending else { return }
    try? await delete()
  }

  /// Signs in and fetches Remote Config; the cloud follows the live config from then on.
  private func connect() {
    Task {
      let fetched = await HybridStart.connect()
      // A Delete my data with no signal could not delete the install id then: try again at each start.
      await Self.retryInstallDelete(pending: FirebaseBase.installationsDeletePending) { try await FirebaseBase.deleteInstallation() }
      if fetched { config.markFetched() }
      signedIn = FirebaseBase.uid != nil
      await refreshGate()
      // Sync at start (CH-IOS-GAPS 1.3).
      await syncNow()
      #if DEBUG
      Self.log.info("connect: signed in \(self.signedIn), fetched \(fetched), sign in error \(FirebaseBase.lastSignInError ?? "none", privacy: .public), cloud_enabled \(self.config.string("cloud_enabled") ?? "nil", privacy: .public), cloud on \(self.config.isCloudOn)")
      #endif
    }
  }

  let defaults: UserDefaults
  /// The Firestore offline cache and the install id, cleared by Delete my data. Nil in tests and screen runs.
  var localCache: (any LocalCache)?

  /// Remote Config defaults, from the shared model file. The cloud stays off until a fetch says so.
  static func configDefaults(_ shared: URL) -> [String: String] {
    var values = (modelFile(shared)["defaults"] as? [String: String]) ?? [:]
    values["cloud_enabled"] = "false"
    values["second_reader_enabled"] = "true"
    return values
  }

  private static func modelFile(_ shared: URL) -> [String: Any] {
    (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/models.allow.json")))) as? [String: Any] ?? [:]
  }

  /// The defaults and the allow list over a config source: the live Remote Config, or the app's own values.
  static func kitConfig(_ shared: URL, source: any ConfigSource, defaults: UserDefaults) -> KitConfig {
    KitConfig(defaults: configDefaults(shared), allowList: Set(modelFile(shared)["models"] as? [String] ?? []), source: source,
              store: UserDefaultsStore(defaults, prefix: "chalk-ticket."))
  }

  nonisolated static func appleAvailability() -> DeviceAvailability {
    switch SystemLanguageModel.default.availability {
    case .available: .available
    case .unavailable(.deviceNotEligible): .deviceNotEligible
    case .unavailable(.appleIntelligenceNotEnabled): .appleIntelligenceNotEnabled
    case .unavailable(.modelNotReady): .modelNotReady
    case let .unavailable(other): .unknown(String(describing: other))
    }
  }

  /// A local file could not be read (damaged or locked): the screen says so, and nothing is saved over it until
  /// Try again reads it.
  func retryLoad() {
    for s in [workspace, customerStore] { s.load() }
    reload()
  }

  func reload() {
    storeUnreadable = [workspace, customerStore].contains { $0.loadError != nil }
    shop = workspace.all("shop", as: Shop.self).first
    tickets = workspace.all("ticket", as: Ticket.self).sorted { ($0.dueDate, $0.id) < ($1.dueDate, $1.id) }
    customers = customerStore.all("customer", as: Customer.self).sorted { $0.name.lowercased() < $1.name.lowercased() }
    gateState = gate.state
  }

  func refreshGate() async { gateState = await gate.check() }

  // MARK: Words for the top bar

  /// As Android `barState` and web `sync.ts`: records that wait say how many, unless the account is busy or not signed
  /// in (the band above the screen says why); nothing waiting is All saved.
  var syncWords: String {
    let waiting = unsynced.count
    if waiting > 0 && (syncBusy || !signedIn) { return T("chip.sync.notYet") }
    if waiting > 0 { return T("chip.sync.waiting", ["n": "\(waiting)"]) }
    return T("chip.sync.allSaved")
  }

  var modelChipWords: String {
    switch gateState {
    case .ready: return T("chip.model.ready")
    case .missing(.modelDownloading): return T("chip.model.downloadingNoPct")
    case .checkFailed: return T("chip.model.checkFailed")
    case .missing, .checking: return T(shop?.deviceOnly == true ? "chip.model.deviceOnly" : "chip.model.cloudOnly")
    }
  }

  /// S0 words for iPhone.
  var gateSentence: String {
    switch gateState {
    case .ready: T("s0.ready")
    case .missing(.deviceNotEligible): T("s0.ios.notEligible")
    case .missing(.appleIntelligenceOff): T("s0.ios.off")
    case .missing(.modelDownloading): T("s0.ios.notReady")
    case .missing(.unknown): T("s0.ios.other")
    case .checkFailed: T("gate.check_failed")
    case .checking: T("s0.downloadingNoPct")
    }
  }

  // MARK: Acts

  @discardableResult
  func startShop(unit: ChalkLogic.Unit, currency: String) -> Bool {
    // First run only: read the store again, and a saved shop opens instead of a new one written over it.
    if let saved = workspace.all("shop", as: Shop.self).first {
      shop = saved
      firstRunDone = true
      defaults.set(true, forKey: Self.firstRunKey)
      return false
    }
    let now = Dates.stamp()
    let new = Shop(shopId: ULID.make(), unit: unit.rawValue, currency: currency, createdAt: now, updatedAt: now)
    do {
      try workspace.put([("shop", new.shopId, new)])
      shop = new
      firstRunDone = true
      defaults.set(true, forKey: Self.firstRunKey)
      return true
    } catch {
      lastError = String(describing: error)
      return false
    }
  }

  func saveShop(_ updated: Shop) {
    var next = updated
    next.updatedAt = Dates.stamp()
    let was = shop?.deviceOnly
    do {
      try workspace.put([("shop", next.shopId, next)])
      if let was, was != next.deviceOnly { usage.count(next.deviceOnly ? "private_on" : "private_off") }
      shop = next
    } catch {
      lastError = String(describing: error)
    }
  }

  var takenNumbers: Set<String> { Set(tickets.map(\.number)) }

  func newNumber() -> String { TicketNumber.new(taken: takenNumbers) }

  @discardableResult
  func saveTicket(_ ticket: Ticket) -> Bool {
    var next = afterDetails(self.ticket(ticket.id), ticket)
    next.updatedAt = Dates.stamp()
    do {
      try workspace.put([("ticket", next.id, next)])
      reload()
      return true
    } catch {
      lastError = String(describing: error)
      return false
    }
  }

  func makeTicket(number: String, garment: Garment, label: String, due: String, rush: Bool, customerRef: String?) -> Ticket {
    let now = Dates.stamp()
    return Ticket(id: ULID.make(), number: number, garment: garment, label: String(label.prefix(60)), dueDate: due,
                  rush: rush, customerRef: customerRef, createdAt: now, updatedAt: now)
  }

  func cancelTicket(_ ticket: Ticket) {
    var next = ticket
    next.state = .cancelled
    saveTicket(next)
  }

  func ticket(_ id: String) -> Ticket? { tickets.first { $0.id == id } }

  @discardableResult
  func saveCustomer(_ customer: Customer) -> Bool {
    var next = customer
    next.updatedAt = Dates.stamp()
    do {
      try customerStore.put([("customer", next.id, next)])
      reload()
      return true
    } catch {
      lastError = String(describing: error)
      return false
    }
  }

  func removeCustomer(_ customer: Customer) {
    try? customerStore.remove("customer", customer.id)
    reload()
  }

  /// Delete my data (16.A8, the same order as the web): the account's documents first, then every record here. A
  /// failed account delete keeps the device as it was, so the person can try again.
  func deleteMyData() async -> Bool {
    usage.count("delete_start")
    do {
      if account != nil {
        // Nothing new goes up while the account empties; a sync already running finishes first.
        deleting = true
        await syncTask?.value
        let done = await deleteAccountCopy()
        deleting = false
        guard done else { throw DeleteStopped() }
      }
      try await usage.writer?.deleteAccount()
    } catch {
      usage.count("delete_fail")
      lastError = "\(error)"
      return false
    }
    wipeDevice()
    // The kit's part (10.2): every app key in the defaults, the ledger and the Firestore offline cache. Every step
    // runs even when one fails.
    do {
      try await deleteDeviceData(stores: [UserDefaultsStore(defaults, prefix: "chalk"), UserDefaultsStore(defaults)],
                                 ledger: DefaultsLedgerStore(defaults), cache: localCache)
    } catch {
      usage.count("delete_fail")
      lastError = "\(error)"
      return false
    }
    signedIn = false
    usage.clear()
    usage.count("delete_end")
    return true
  }

  /// Every record and every waiting job on this device, as Delete my data and Clear this device both leave it.
  func wipeDevice() {
    try? workspace.clear()
    saveUnsynced([])
    syncProblems = [:]
    try? customerStore.clear()
    for key in [Self.firstRunKey, ReadService.queueKey, ReadService.lastSentKey, PriceService.queueKey, SecondReadService.queueKey, DefaultsLedgerStore.key, Self.ownerKey] {
      defaults.removeObject(forKey: key)
    }
    read.lastSent = nil
    prices.found = nil
    firstRunDone = false
    reload()
    revision += 1
  }

  /// The account delete stopped (no signal, a refused or failed step): the device copy stays.
  struct DeleteStopped: Error {}

  func removeAllCustomers() {
    try? customerStore.clear()
    reload()
  }

  func customer(_ id: String?) -> Customer? { id.flatMap { id in customers.first { $0.id == id } } }

  func ticketCount(for customer: Customer) -> Int { tickets.filter { $0.customerRef == customer.id }.count }
}
