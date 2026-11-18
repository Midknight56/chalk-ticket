import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// 10.1: the device model has no language setting, so the copy prompt names the answer language and keeps no slot.
@MainActor
struct CopyPromptLanguageTests {
  @Test func theSpanishPromptSaysTheAnswerLanguage() {
    let app = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-lang-\(UUID().uuidString)"),
                       defaults: UserDefaults(suiteName: "chalk-lang-\(UUID().uuidString)")!, availability: { .deviceNotEligible },
                       backend: FakeBackend([], availability: .deviceNotEligible))
    let p = app.copy.prompt(["Shorten the hem 2 cm."], .es)
    #expect(p.contains("You MUST respond in Spanish."))
    #expect(!p.contains("{LANGUAGE}") && !p.contains("{NUMBERED}"))
  }
}
