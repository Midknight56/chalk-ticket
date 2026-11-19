import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.6, R-35 (a resumed import, a second tap, S13 opened again on the same rows; Android
/// PriceImportOnceTest): saving the same reviewed rows three times keeps each row once, as the first save wrote it, and
/// a later save counts the rows but writes nothing again.
@MainActor
struct PriceImportOnceTests {
  @Test func aReviewSavedThreeTimesAddsEachRowOnce() async {
    let base = PriceImportTests()
    let (app, fake) = base.rig()
    fake.push(.answer(PriceImportTests.answer, source: .inCloud, model: "m"))
    let a = base.answering(app, .send)
    guard case var .rows(rows, _, _) = await app.prices.importList(PriceImportTests.list) else { a.cancel(); Issue.record("no rows"); return }
    a.cancel()
    for i in rows.indices { rows[i].keep = true }
    #expect(app.prices.save(rows + [rows[0]]) == 2)
    let first = Dictionary(uniqueKeysWithValues: app.priceRows.map { ($0.id, $0) })
    #expect(first.count == 2)
    let revision = app.revision
    for _ in 0..<2 { #expect(app.prices.save(rows) == 2) }
    #expect(app.priceRows.count == 2)
    #expect(Set(app.priceRows.map(\.label)) == ["Hem trousers", "Dress hem"])
    for r in app.priceRows { #expect(r.importId == first[r.id]?.importId && r.updatedAt == first[r.id]?.updatedAt, "\(r.label) written again") }
    #expect(app.revision == revision, "a saved again review wrote rows")
  }
}
