import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import PDFKit
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 22.12, C12 on iPhone, as web (ticket-print.test.tsx) and Android (TicketHtmlTest, TicketPageTest,
/// TicketPdfTest): Print and Share use the one shared ticket page (shared/ticket-template/ticket.html), filled by the
/// same rule, byte for byte the golden page from the golden data. The data comes from the version's snapshot, never
/// the live ticket (R-10); HTML in a label or a remark prints as text (R-41); the name only with the switch (16.A4).
@MainActor
struct TicketPageTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-page-\(UUID().uuidString)")
  static let shared = Bundle.main.url(forResource: "shared", withExtension: nil)!

  func rig() -> AppModel {
    let app = AppModel(folder: folder, defaults: UserDefaults(suiteName: "chalk-page-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    app.startShop(unit: .cm, currency: "CAD")
    return app
  }

  /// A ticket for Dana Reyes with one approved version.
  func approved(_ app: AppModel, label: String = "Navy suit") throws -> (Ticket, Version) {
    let c = Customer(id: ULID.make(), name: "Dana Reyes", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: label, due: "2026-12-01", rush: false, customerRef: c.id)
    app.saveTicket(t)
    var f = app.newFitting(t, note: "shorten hem 2 cm")
    f.status = "confirmed"
    _ = app.saveFitting(t, f)
    let v = try #require(app.approve(app.ticket(t.id)!, lines: [], totals: app.totals(app.ticket(t.id)!, subtotal: 0), agreedAt: nil))
    return (app.ticket(t.id)!, v)
  }

  @Test func theGoldenDataFillsTheGoldenPageByteForByte() throws {
    let template = try String(contentsOf: Self.shared.appending(path: "ticket-template/ticket.html"), encoding: .utf8)
    let data = try JSONValue(data: Data(contentsOf: Self.shared.appending(path: "fixtures/ticket/data.json")))
    let golden = try Data(contentsOf: Self.shared.appending(path: "fixtures/ticket/filled.html"))
    #expect(Data(TicketHtml.fill(template, data).utf8) == golden)
    #expect(AppModel.ticketTemplate == template)
  }

  @Test func theFillRuleHasNoOtherTricks() {
    let d: JSONValue = .object(["a": .string("x"), "xs": .array([.string("1"), .string("2")]), "none": .string(""), "o": .object(["b": .string("in")])])
    #expect(TicketHtml.fill("{{#xs}}[{{.}}{{a}}]{{/xs}}", d) == "[1x][2x]")
    #expect(TicketHtml.fill("{{^none}}empty{{/none}}{{^a}}no{{/a}}", d) == "empty")
    #expect(TicketHtml.fill("{{#o}}{{b}}{{/o}}{{missing}}{{& a}}", d) == "in{{& a}}")
    #expect(TicketHtml.fill("{{a}}", .object(["a": .string("<b>\"'&")])) == "&lt;b&gt;&quot;&#39;&amp;")
  }

  @Test func thePageDataComesFromTheSnapshotNotTheLiveTicket() throws {
    let app = rig()
    let (t, v) = try approved(app)
    var live = t
    live.number = "LIVE-9"
    live.label = "Live label"
    let d = app.ticketData(live, v, includeName: false, checked: Date(), online: true)
    #expect(d["number"] == .string(v.ticketSnapshot.number))
    #expect(d["label"] == .string(v.ticketSnapshot.label))
    #expect(d["customer"] == nil)
    #expect(app.ticketData(t, v, includeName: true, checked: Date(), online: true)["customer"] == .string("Dana Reyes"))
    #expect(d["offline"] == nil && app.ticketData(t, v, includeName: false, checked: Date(), online: false)["offline"] == .string(T("s10.offline")))
  }

  @Test func htmlInALabelOrARemarkPrintsAsText() throws {
    let app = rig()
    let (t, v0) = try approved(app)
    var v = v0
    v.ticketSnapshot.label = "<script>alert(1)</script>"
    v.remarks = ["<img src=x onerror=y>"]
    let html = try #require(app.ticketHtml(t, v, includeName: false, online: true))
    #expect(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
    #expect(html.contains("&lt;img src=x onerror=y&gt;"))
    #expect(!html.contains("<script>") && !html.contains("<img"))
    #expect(html.contains("<p class=\"number mono\">\(v.ticketSnapshot.number)</p>"))
  }

  @Test func shareMakesA6PdfPagesFromTheSamePage() async throws {
    let app = rig()
    let (t, v) = try approved(app)
    let html = try #require(app.ticketHtml(t, v, includeName: true, online: true))
    let url = folder.appending(path: "ticket.pdf")
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    let made: URL? = await withCheckedContinuation { go in TicketPrint.pdf(html, to: url) { go.resume(returning: $0) } }
    let doc = try #require(made.flatMap(PDFDocument.init(url:)))
    #expect(doc.pageCount >= 1)
    let box = try #require(doc.page(at: 0)).bounds(for: .mediaBox)
    #expect(box.width == TicketPrint.a6.width && box.height == TicketPrint.a6.height)
    let text = doc.string ?? ""
    #expect(text.contains(v.ticketSnapshot.number))
    #expect(text.contains("Dana Reyes"))
    #expect(text.contains(T("s10.noAgreement")))
  }
}
