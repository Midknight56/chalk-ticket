import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// An account that answers Search all tickets from a fixed list and counts the asks.
nonisolated final class SearchAccount: ChalkAccount, @unchecked Sendable {
  private let lock = NSLock()
  private var asked: [String] = []
  let found: ShopFound
  var searches: [String] { lock.withLock { asked } }
  init(_ found: ShopFound) { self.found = found }

  func signIn() async -> String? { "uid-test" }
  func write(_ path: String, _ data: JSONValue) async -> Bool { true }
  func delete(_ path: String) async -> Bool { true }
  func listIds(_ collection: String) async -> [String]? { [] }
  func deleteUser() async -> Bool { true }
  func searchTickets(_ search: String) async -> ShopFound? {
    lock.withLock { asked.append(search) }
    return found
  }
}

/// CH-IOS-GAPS 16, queue pages and Search all tickets (spec 16.A15 S2, web search-all.test.tsx, Android SearchAllTest):
/// 50 at a time in due date then id order with Load 50 more; a search looks in the loaded tickets until Search all
/// tickets, which looks in every ticket and, with signal, asks the account for matching tickets this device lacks.
@MainActor
struct SearchAllTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-search-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-search-\(UUID().uuidString)")!

  func rig(account: (any ChalkAccount)? = nil, online: Bool = true) -> AppModel {
    let a = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    a.signal.forcedOffline = !online
    a.startShop(unit: .cm, currency: "CAD")
    for n in 1...60 {
      let t = a.makeTicket(number: String(format: "N%03d", n), garment: .trousers, label: n == 55 ? "blue suit" : "grey",
                           due: String(format: "2026-12-%02d", 1 + n / 3), rush: false, customerRef: nil)
      a.saveTicket(t)
    }
    return a
  }

  func page(_ a: AppModel, _ q: String = "", shown: Int = 50, all: Bool = false) -> QueuePage {
    QueuePage(tickets: a.tickets, holds: { TicketState.open.contains($0) }, search: q, shown: shown, all: all)
  }

  @Test func sixtyTicketsShowFiftyThenLoadMoreShowsSixty() {
    let a = rig()
    let first = page(a)
    #expect(first.list.count == 50 && first.more)
    #expect(first.list.map(\.dueDate) == first.list.map(\.dueDate).sorted())
    let next = page(a, shown: 100)
    #expect(next.list.count == 60 && !next.more)
  }

  @Test func aSearchLooksOnlyInTheLoadedTicketsUntilSearchAll() {
    let a = rig()
    #expect(page(a, "blue").list.isEmpty)
    #expect(page(a, "blue", all: true).list.map(\.number) == ["N055"])
    #expect(!page(a, "blue").more)
  }

  @Test func searchAllWithSignalAsksTheAccountAndAddsWhatThisDeviceLacks() async throws {
    let tid = ULID.make()
    let ticket: JSONValue = try JSONValue(data: JSONEncoder().encode(
      Ticket(id: tid, number: "Z999", garment: .jeans, label: "blue jeans", dueDate: "2026-12-30", rush: false,
             createdAt: Dates.stamp(), updatedAt: Dates.stamp())))
    let acc = SearchAccount(ShopFound(tickets: [ticket], fittings: [:], versions: [:]))
    let a = rig(account: acc)
    await a.searchAccount("blue")
    #expect(acc.searches == ["blue"])
    #expect(a.ticket(tid)?.number == "Z999")
    // It came from the account, so it does not wait to go up again.
    #expect(!a.unsynced.contains("ticket/\(tid)"))
  }

  @Test func searchAllWithNoSignalDoesNotAsk() async {
    let acc = SearchAccount(ShopFound(tickets: [], fittings: [:], versions: [:]))
    let a = rig(account: acc, online: false)
    await a.searchAccount("blue")
    #expect(acc.searches.isEmpty)
  }

  @Test func aTicketMatchesByNumberLabelOrGarment() {
    let a = rig()
    let t = a.tickets.first { $0.number == "N055" }!
    #expect(AppModel.ticketMatches(t, "n055") && AppModel.ticketMatches(t, "BLUE") && AppModel.ticketMatches(t, "trousers"))
    #expect(!AppModel.ticketMatches(t, "  ") && !AppModel.ticketMatches(t, "jeans"))
  }
}
