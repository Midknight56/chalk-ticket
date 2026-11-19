import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import PDFKit
import Testing
@testable import Chalk_Ticket

/// S18 Share (spec C S18 "Controls: Print, Share", "Platform: Same"; 16.A4 line 3344): Share hands the same rendered
/// card as Print, as a PDF, in the copy's own language; before approval it says "Not approved." too.
@MainActor
struct CopyShareTests {
  func app() -> AppModel {
    AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-share-\(UUID().uuidString)"),
             defaults: UserDefaults(suiteName: "chalk-share-\(UUID().uuidString)")!, availability: { .deviceNotEligible },
             backend: FakeBackend([], availability: .deviceNotEligible))
  }

  func text(_ card: CopyCard) throws -> String {
    let url = try #require(card.pdf(), "no PDF to share")
    return try #require(PDFDocument(url: url)?.string)
  }

  @Test func aSpanishCopyBeforeApprovalSharesItsOwnWordsAndNotApproved() throws {
    let app = app()
    let es = app.copyTable.dict(.es)
    let card = CopyCard(number: "M9GW", due: "jue, 19 nov", approved: false, rows: [], dict: es, lang: .es, english: [], state: nil,
                        customerName: "Sam Okafor")
    let t = try text(card)
    #expect(t.contains(es.fixed["title"]!) && t.contains(es.fixed["notApproved"]!) && t.contains("jue, 19 nov"), "\(t)")
    #expect(t.contains("Sam Okafor"))
    #expect(!t.contains("Ready by") && !t.contains("Not approved"), "English words in the Spanish copy: \(t)")
  }

  @Test func anApprovedCopyHasNoNotApprovedLine() throws {
    let app = app()
    let es = app.copyTable.dict(.es)
    let card = CopyCard(number: "M9GW", due: "jue, 19 nov", approved: true, rows: [], dict: es, lang: .es, english: [], state: nil)
    let t = try text(card)
    #expect(!t.contains(es.fixed["notApproved"]!))
    #expect(!t.contains("Sam Okafor"), "the name is shared with the switch off")
  }
}
