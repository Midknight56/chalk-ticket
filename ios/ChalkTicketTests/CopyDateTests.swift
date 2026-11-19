import ChalkLogic
import Foundation
import Testing
@testable import Chalk_Ticket

/// The ready date on the customer copy is written in the copy's own language (es, fr); English keeps "Thu 19 Nov".
@MainActor
struct CopyDateTests {
  @Test func theSpanishCardHasNoEnglishDayOrMonth() {
    let es = DueText.short("2026-11-19", lang: .es)
    #expect(!es.contains("Thu") && !es.contains("Nov") && es.contains("19"), "\(es)")
    #expect(es.lowercased().contains("jue") && es.lowercased().contains("nov"), "\(es)")
  }

  @Test func theFrenchCardHasNoEnglishDayOrMonth() {
    let fr = DueText.short("2026-11-19", lang: .fr)
    #expect(!fr.contains("Thu") && !fr.contains("Nov") && fr.contains("19"), "\(fr)")
    #expect(fr.lowercased().contains("jeu"), "\(fr)")
  }

  @Test func theEnglishCardIsUnchanged() {
    #expect(DueText.short("2026-11-19", lang: .en) == "Thu 19 Nov")
  }
}
