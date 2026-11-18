import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 14, Read the rest (spec 6c step 4, web read-rest.test.ts, Android ReadRestTest): in small shape a read
/// takes at most 12 chunks (limits.json chunksPerRead). When more remain the next chunk is kept on this device and S6
/// offers "Read the rest", which reads the next 12 onto the draft. 25 one word sentences are 13 chunks.
@MainActor
struct ReadRestTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-rest-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-rest-\(UUID().uuidString)")!
  static let long = Array(repeating: "Hem.", count: 25).joined(separator: " ")
  static let empty = "{\"lines\":[]}"

  func rig(note: String = Self.long) -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: .available)
    for _ in 0..<40 { fake.push(.answer(Self.empty, source: .onDevice)) }
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: fake)
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: note)
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  @Test func twentyFiveOneWordSentencesAreThirteenChunksAndTheCapIsTwelve() {
    let (app, _, _, _) = rig()
    #expect(Chunker(app.rules).smallChunks(Self.long).count == 13)
    #expect(app.rules.limits.chunksPerRead == 12)
  }

  @Test func aReadStopsAfterTwelveAndReadTheRestReadsTheThirteenth() async {
    let (app, fake, t, f) = rig()
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 12)
    #expect(app.read.hasRest(f.id))
    app.read.readRest(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 13)
    #expect(fake.requests.last?.prompt.contains("Hem.") == true)
    #expect(!app.read.hasRest(f.id))
    // The rest goes onto the draft, not into a Use new lines proposal.
    #expect(app.read.proposals[f.id] == nil)
  }

  @Test func theOfferSurvivesARestart() async {
    let (app, _, t, f) = rig()
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let again = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: FakeBackend([], availability: .available))
    #expect(again.read.hasRest(f.id))
  }

  @Test func twoShortSentencesAreOneCallAndOfferNoRest() async {
    let (app, fake, t, f) = rig(note: "Hem 2 cm. Waist in.")
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 1)
    #expect(!app.read.hasRest(f.id))
  }
}
