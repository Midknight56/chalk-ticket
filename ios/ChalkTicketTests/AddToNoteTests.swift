import ChalkLogic
import Foundation
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 6.3 (16.A15 S7, web work.ts addToNote and add-to-note.test.tsx): a line with no note source can put
/// its code built sentence at the end of the note, one space before it, as a new pending clause linked to the line.
/// Earlier clauses stay. Refused past the note length limit.
@MainActor
struct AddToNoteTests {
  let app: AppModel
  let ticket: Ticket

  init() {
    app = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-addnote-\(UUID().uuidString)"),
                   availability: { .deviceNotEligible })
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    ticket = t
  }

  func handLine() -> Line {
    var l = Line(id: ULID.make(), part: "waist", op: "take_in", side: .none, nm: 20_000_000, unit: "cm", basis: "total", status: "edited", origin: "manual")
    l.amount = 2
    return l
  }

  @Test func theSentenceGoesAtTheEndAsALinkedClause() throws {
    var f = app.newFitting(ticket, note: "Customer prefers a slim fit.")
    let before = try #require(f.review?.clauses)
    let l = handLine()
    f.lines = [l]
    let out = try #require(app.addToNote(f, lineId: l.id))
    let note = try #require(out.noteText)
    #expect(note.hasPrefix("Customer prefers a slim fit. "))
    let line = try #require(out.lines.first)
    let start = try #require(line.quoteStart), end = try #require(line.quoteEnd)
    #expect(start == ("Customer prefers a slim fit. " as NSString).length)
    #expect((note as NSString).substring(with: NSRange(location: start, length: end - start)) == line.quote)
    #expect(line.quote == Sentences(app.rules).sentence(part: "waist", side: .none, op: "take_in", kind: .change, nm: 20_000_000, unit: "cm"))
    let clauses = try #require(out.review?.clauses)
    #expect(Array(clauses.prefix(before.count)) == before)
    let c = try #require(clauses.last)
    #expect(clauses.count == before.count + 1 && c.start == start && c.end == end && c.decision == "pending" && c.lineIds == [l.id])
    #expect(line.sourceClauseIds == [c.id])
    #expect(out.review?.noteDigest == Digest.sha256Hex(note))
    #expect(app.saveFitting(ticket, out))
  }

  @Test func aLineWithASourceIsLeftAlone() {
    var f = app.newFitting(ticket, note: "Take in waist 2 cm.")
    var l = handLine()
    l.quoteStart = 0
    l.quoteEnd = 5
    f.lines = [l]
    #expect(app.addToNote(f, lineId: l.id) == nil)
  }

  @Test func pastTheNoteLimitItIsRefused() {
    var f = app.newFitting(ticket, note: String(repeating: "a", count: app.rules.limits.noteMaxChars - 5))
    let l = handLine()
    f.lines = [l]
    #expect(app.addToNote(f, lineId: l.id) == nil)
  }
}
