import ChalkLogic
import Foundation
import FoundationModels
import HybridKit
import HybridKitTesting
import Observation

/// The app's state and its acts. Until Firebase config files arrive, every record lives in the local workspace
///; the Firestore store takes over at the first sign in.
@MainActor @Observable
final class AppModel {
  static let firstRunKey = "chalk.firstRunDone"

  let rules: Rules
  let maps: GarmentMaps
  let units: Units
  let guards: [String: SchemaGuard]
  let workspace: LocalStore
  let customerStore: LocalStore
  let gate: ModelGate
  let sharedURL: URL
  let signal = SignalHub()
  let remote = RemoteValues()
  let config: KitConfig
  /// The model backend. Until the Firebase config files arrive it is the kit's scripted model with an empty script.
  let backend: any ModelBackend
  let fake: FakeBackend?
  var read: ReadService!

  var shop: Shop?
  var tickets: [Ticket] = []
  var customers: [Customer] = []
  var gateState: ModelGate.State
  var firstRunDone: Bool
  var signedIn = false
  var lastError: String?
  /// Bumped on every store write, so screens that read fittings, versions or prices redraw.
  var revision = 0

  init(shared: URL? = nil, folder: URL? = nil, defaults: UserDefaults = .standard,
       availability: @escaping @Sendable () -> DeviceAvailability = AppModel.appleAvailability,
       backend: (any ModelBackend)? = nil) {
    let sharedURL = shared ?? Bundle.main.url(forResource: "shared", withExtension: nil)!
    #if DEBUG
    let availability = Launch.availability ?? availability
    #endif
    self.sharedURL = sharedURL
    rules = try! Rules(shared: sharedURL)
    Words.shared = rules
    maps = try! GarmentMaps(shared: sharedURL, rules: rules)
    Drawings.maps = maps
    units = Units(rules)
    guards = (try? SchemaGuard.folder(sharedURL.appending(path: "schemas"))) ?? [:]
    workspace = LocalStore(file: "workspace.json", folder: folder, guards: guards)
    customerStore = LocalStore(file: "customers.json", folder: folder, guards: guards)
    gate = ModelGate(read: availability)
    gateState = gate.state
    let fakeBackend = FakeBackend([], availability: availability())
    fake = backend == nil ? fakeBackend : nil
    self.backend = backend ?? fakeBackend
    config = Self.kitConfig(sharedURL, remote: remote, defaults: defaults)
    self.defaults = defaults
    firstRunDone = defaults.bool(forKey: Self.firstRunKey)
    reload()
    read = ReadService(app: self)
    signal.path.onChange = { [weak self] on in Task { @MainActor in self?.read.signalChanged(on) } }
    #if DEBUG
    if Launch.seed { seedForScreens() }
    applyModelFlags()
    #endif
  }

  let defaults: UserDefaults

  /// Remote Config defaults and the allow list, from the shared model file. The cloud stays off until a fetch says so.
  static func kitConfig(_ shared: URL, remote: RemoteValues, defaults: UserDefaults) -> KitConfig {
    let file = (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/models.allow.json")))) as? [String: Any] ?? [:]
    var values = (file["defaults"] as? [String: String]) ?? [:]
    values["cloud_enabled"] = "false"
    values["second_reader_enabled"] = "true"
    return KitConfig(defaults: values, allowList: Set(file["models"] as? [String] ?? []), source: remote,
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

  func reload() {
    shop = workspace.all("shop", as: Shop.self).first
    tickets = workspace.all("ticket", as: Ticket.self).sorted { ($0.dueDate, $0.id) < ($1.dueDate, $1.id) }
    customers = customerStore.all("customer", as: Customer.self).sorted { $0.name.lowercased() < $1.name.lowercased() }
    gateState = gate.state
  }

  func refreshGate() { gateState = gate.state }

  // MARK: Words for the top bar

  var syncWords: String {
    if !signedIn { return "Not saved to your account yet" }
    return "All saved"
  }

  var modelChipWords: String {
    switch gateState {
    case .ready: return "On this device ready"
    case .missing(.modelDownloading): return "Getting the model"
    case .missing: return shop?.deviceOnly == true ? "Device model only" : "Cloud only"
    }
  }

  /// S0 words for iPhone.
  var gateSentence: String {
    switch gateState {
    case .ready: "This device reads your notes by itself."
    case .missing(.deviceNotEligible): "This iPhone does not have Apple Intelligence."
    case .missing(.appleIntelligenceOff): "Apple Intelligence is off. Turn it on in Settings, then come back."
    case .missing(.modelDownloading): "Apple is still getting the model ready. Try again soon."
    case .missing(.unknown): "The model is not ready on this iPhone."
    }
  }

  // MARK: Acts

  func startShop(unit: ChalkLogic.Unit, currency: String) {
    let now = Dates.stamp()
    let new = Shop(shopId: ULID.make(), unit: unit.rawValue, currency: currency, createdAt: now, updatedAt: now)
    do {
      try workspace.put([("shop", new.shopId, new)])
      shop = new
      firstRunDone = true
      defaults.set(true, forKey: Self.firstRunKey)
    } catch {
      lastError = "Could not save. \(error)"
    }
  }

  func saveShop(_ updated: Shop) {
    var next = updated
    next.updatedAt = Dates.stamp()
    do {
      try workspace.put([("shop", next.shopId, next)])
      shop = next
    } catch {
      lastError = "Not saved. \(error)"
    }
  }

  var takenNumbers: Set<String> { Set(tickets.map(\.number)) }

  func newNumber() -> String { TicketNumber.new(taken: takenNumbers) }

  @discardableResult
  func saveTicket(_ ticket: Ticket) -> Bool {
    var next = ticket
    next.updatedAt = Dates.stamp()
    do {
      try workspace.put([("ticket", next.id, next)])
      reload()
      return true
    } catch {
      lastError = "Not saved. \(error)"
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
      lastError = "Not saved. \(error)"
      return false
    }
  }

  func removeCustomer(_ customer: Customer) {
    try? customerStore.remove("customer", customer.id)
    reload()
  }

  func removeAllCustomers() {
    try? customerStore.clear()
    reload()
  }

  func customer(_ id: String?) -> Customer? { id.flatMap { id in customers.first { $0.id == id } } }

  func ticketCount(for customer: Customer) -> Int { tickets.filter { $0.customerRef == customer.id }.count }
}
