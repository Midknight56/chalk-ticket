import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.8, R-46 (spec C: "App restart with network off after full preparation. Fonts, rules, drawings,
/// templates and required ticket history available locally."; Android OfflineRestartTest): every shared file (rules,
/// prompts, schemas, drawings, the ticket page, the fonts) is packed in the app; the ticket page links nothing on the
/// web; a restart with no network over the same folder keeps every ticket, version and fitting, and the page fills.
@MainActor
struct OfflineRestartTests {
  /// The repo's shared folder, found from this file's place in the tree.
  static let repoShared = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
    .deletingLastPathComponent().appending(path: "shared")

  func files(_ root: URL) -> [String] {
    let base = root.resolvingSymlinksInPath().path + "/"
    let walk = FileManager.default.enumerator(at: root, includingPropertiesForKeys: [.isRegularFileKey])
    return (walk?.allObjects as? [URL] ?? []).filter { (try? $0.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true }
      .map { $0.resolvingSymlinksInPath().path.replacingOccurrences(of: base, with: "") }.sorted()
  }

  @Test func everySharedFileIsPackedInTheApp() throws {
    let packed = try #require(Bundle.main.url(forResource: "shared", withExtension: nil))
    let need = files(Self.repoShared)
    for dir in ["rules/", "prompts/", "schemas/", "garments/", "ticket-template/", "fonts/"] {
      #expect(need.contains { $0.hasPrefix(dir) }, "the shared folder has \(dir) files")
    }
    for font in ["ZillaSlab-SemiBold.ttf", "Inter-Regular.ttf", "Inter-SemiBold.ttf", "IBMPlexMono-Medium.ttf"] {
      #expect(need.contains("fonts/\(font)"), "the app font \(font) is in the shared folder")
    }
    for path in need {
      let have = FileManager.default.contents(atPath: packed.appending(path: path).path)
      #expect(have == FileManager.default.contents(atPath: Self.repoShared.appending(path: path).path), "shared/\(path) is packed in the app")
    }
  }

  @Test func aRestartWithNoNetworkKeepsTheHistoryAndThePageLinksNothingOnTheWeb() throws {
    let page = TicketPageTests()
    let defaults = UserDefaults(suiteName: "chalk-offline-\(UUID().uuidString)")!
    let app = AppModel(folder: page.folder, defaults: defaults, availability: { .deviceNotEligible },
                       backend: FakeBackend([], availability: .deviceNotEligible))
    app.startShop(unit: .cm, currency: "CAD")
    let (t, v) = try page.approved(app)
    let tickets = app.tickets.map(\.id), versions = app.versions(t.id).map(\.id), fittings = app.fittings(t.id).map(\.id)

    // The network goes away and the app starts again over the same saved shop.
    let again = AppModel(folder: page.folder, defaults: defaults, availability: { .deviceNotEligible },
                         backend: FakeBackend([], availability: .deviceNotEligible))
    again.signal.forcedOffline = true
    #expect(again.shop != nil)
    #expect(again.tickets.map(\.id) == tickets && again.versions(t.id).map(\.id) == versions && again.fittings(t.id).map(\.id) == fittings)
    let t2 = try #require(again.ticket(t.id))
    let v2 = try #require(again.versions(t.id).first { $0.id == v.id })
    let html = try #require(again.ticketHtml(t2, v2, includeName: false))
    #expect(html.contains(t.number))
    let template = try #require(AppModel.ticketTemplate)
    for web in ["http://", "https://", "//fonts.", "@import", "src=\"//", "url(//"] {
      #expect(!template.contains(web) && !html.contains(web), "the ticket page links nothing on the web: \(web)")
    }
  }
}
