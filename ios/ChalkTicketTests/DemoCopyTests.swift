import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// The debug stand in for the copy model builds each sentence from the shared table words only (part, work, side and
/// the amount as written), so pictures and the film show the language and no English words.
@MainActor
struct DemoCopyTests {
  func app() -> AppModel {
    AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-demo-\(UUID().uuidString)"),
             defaults: UserDefaults(suiteName: "chalk-demo-\(UUID().uuidString)")!, availability: { .deviceNotEligible },
             backend: FakeBackend([], availability: .deviceNotEligible))
  }

  func sentences(_ app: AppModel, _ en: [String], _ lang: CopyLang) -> [String] {
    let raw = Demo.copy(app.copy.prompt(en, lang), app.copyTable)
    return (try? JSONSerialization.jsonObject(with: Data(raw.utf8)) as? [String: [String]])?["sentences"] ?? []
  }

  @Test func theSpanishStandInUsesOnlyTheTableWords() {
    let app = app()
    let es = app.copyTable.dict(.es)
    let out = sentences(app, ["Shorten both sleeve lengths by 1 cm.", "Take in the left side seam by 2 cm.", "Finished waist: 80 cm."], .es)
    #expect(out == [
      "\(es.ops["shorten"]!) \(es.parts["sleeve_hem"]!), \(es.sides["both"]!): 1 cm.",
      "\(es.ops["take_in"]!) \(es.parts["side_seam"] ?? "?"), \(es.sides["left"]!): 2 cm.",
      "\(es.fields["finished"]!) \(es.parts["waist"]!): 80 cm.",
    ])
  }

  @Test func theFrenchStandInSaysNoEnglishWord() {
    let app = app()
    let out = sentences(app, ["Shorten both sleeve lengths by 1 cm."], .fr)
    #expect(out.count == 1)
    for word in ["both", " by ", "Shorten", "sleeve"] { #expect(!out[0].contains(word), "\(word) in \(out)") }
  }
}
