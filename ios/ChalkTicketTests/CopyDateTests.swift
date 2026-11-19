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

/// The copy date comes from the copy file's own lists (lane C copy-date 20b6162), so iPhone, web and Android cannot drift.
@MainActor
struct CopyDateListTests {
  nonisolated static let shared = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appending(path: "../../shared/rules")

  /// Every day of 2026 as "2026-MM-DD", with its Monday first weekday index and its month index.
  static var days2026: [(day: String, weekday: Int, month: Int, d: Int)] {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    var out: [(String, Int, Int, Int)] = []
    var date = cal.date(from: DateComponents(year: 2026, month: 1, day: 1))!
    while cal.component(.year, from: date) == 2026 {
      let c = cal.dateComponents([.month, .day, .weekday], from: date)
      out.append((String(format: "2026-%02d-%02d", c.month!, c.day!), (c.weekday! + 5) % 7, c.month! - 1, c.day!))
      date = cal.date(byAdding: .day, value: 1, to: date)!
    }
    return out
  }

  func dict(_ lang: String) -> CopyDict? {
    try? JSONDecoder().decode(CopyDict.self, from: Data(contentsOf: Self.shared.appending(path: "strings.\(lang).json")))
  }

  @Test func theDateIsBuiltFromTheFileListsForEveryDayOf2026() throws {
    var d = try #require(dict("es"))
    d.date = "{weekday}|{d}|{month}"
    d.weekdays = (1...7).map { "W\($0)" }
    d.months = (1...12).map { "M\($0)" }
    let days = Self.days2026
    #expect(days.count == 365)
    for x in days {
      #expect(DueText.short(x.day, lang: .es, dict: d) == "W\(x.weekday + 1)|\(x.d)|M\(x.month + 1)", "\(x.day)")
    }
  }

  @Test(.enabled(if: ["es", "fr"].allSatisfy { lang in
    ((try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "strings.\(lang).json")))) as? [String: Any])?["months"] != nil
  }))
  func theSharedSpanishAndFrenchListsGiveEveryDayOf2026() throws {
    for lang in ["es", "fr"] {
      let d = try #require(dict(lang))
      let (shape, wd, mo) = (try #require(d.date), try #require(d.weekdays), try #require(d.months))
      for x in Self.days2026 {
        let want = shape.replacingOccurrences(of: "{weekday}", with: wd[x.weekday]).replacingOccurrences(of: "{d}", with: "\(x.d)")
          .replacingOccurrences(of: "{month}", with: mo[x.month])
        #expect(DueText.short(x.day, lang: CopyLang(rawValue: lang)!, dict: d) == want, "\(lang) \(x.day)")
      }
    }
  }
}
