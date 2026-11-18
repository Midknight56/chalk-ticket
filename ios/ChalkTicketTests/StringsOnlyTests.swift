import Foundation
import Testing

/// Settings words come from `shared/rules/strings.en.json`, the one source web, Android and iPhone read (spec C, the
/// CH-IOS-GAPS row 3 list). Fails on a sentence written straight into a string literal in the Settings screen. The
/// scanner is the one Highwater uses; a string right after `T(` is a key.
struct StringsOnlyTests {
  static let screens = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "ChalkTicket/Screens")

  /// Code words that look like text but are not shown: ids, keys, paths, enum values.
  nonisolated(unsafe) static let code = /^[\w.\/:#@%+*=-]*$|^(?:[a-z][\w-]*)(?: [a-z][\w-]*)*$/
  nonisolated(unsafe) static let sentence = /^[A-Z][a-z]+(?: [A-Za-z][\w']*)+|^[A-Z][a-z]+: |\b[a-z]{3,} [a-z]{3,}|[a-z]{3,}[.!?]$|^[A-Z][a-z]{2,}$/
  /// A string right after one of these calls is a key, an id or an icon name.
  nonisolated(unsafe) static let idCall = /(?:\bT|accessibilityIdentifier|systemName|named|forKey|key)\(\s*$/
  /// One word in a view's label place ("Open", "About") is shown text too, not a code word.
  nonisolated(unsafe) static let labelCall = /\b(?:(?:Text|Button|Toggle|Picker|Stepper|NavigationLink|TextField|Label|header|navigationTitle|confirmationDialog|alert)\(|TopBar\(title:|SectionTitle\(text:)\s*$/
  nonisolated(unsafe) static let word = /^[A-Z][a-z]+$/

  static func shown(_ text: String, _ before: String) -> Bool {
    if before.firstMatch(of: idCall) != nil { return false }
    if before.firstMatch(of: labelCall) != nil, text.firstMatch(of: word) != nil { return true }
    return text.firstMatch(of: code) == nil && text.firstMatch(of: sentence) != nil
  }

  /// Every string literal of one line with its text, interpolations written as X. A nested literal inside an
  /// interpolation comes out as its own entry. Anything after `//` outside a literal is left off.
  static func literals(in line: String) -> [(text: String, before: String)] {
    let chars = Array(line)
    var out: [(String, String)] = []

    func string(from start: Int) -> (text: String, end: Int) {
      var i = start + 1
      var text = ""
      while i < chars.count {
        let c = chars[i]
        if c == "\\", i + 1 < chars.count {
          if chars[i + 1] == "(" {
            var depth = 1
            var j = i + 2
            while j < chars.count, depth > 0 {
              if chars[j] == "\"" {
                let inner = string(from: j)
                out.append((inner.text, String(chars[0..<j])))
                j = inner.end + 1
                continue
              }
              if chars[j] == "(" { depth += 1 } else if chars[j] == ")" { depth -= 1 }
              j += 1
            }
            text += "X"
            i = j
            continue
          }
          text.append(chars[i + 1])
          i += 2
          continue
        }
        if c == "\"" { return (text, i) }
        text.append(c)
        i += 1
      }
      return (text, chars.count)
    }

    var i = 0
    while i < chars.count {
      if chars[i] == "/", i + 1 < chars.count, chars[i + 1] == "/" { break }
      if chars[i] == "\"" {
        let at = i
        let s = string(from: i)
        out.append((s.text, String(chars[0..<at])))
        i = s.end + 1
        continue
      }
      i += 1
    }
    return out
  }

  static func faults(_ file: String) throws -> [String] {
    let lines = try String(contentsOf: screens.appending(path: file).standardized, encoding: .utf8).components(separatedBy: "\n")
    var out: [String] = []
    for (n, raw) in lines.enumerated() {
      let trimmed = raw.trimmingCharacters(in: .whitespaces)
      if trimmed.hasPrefix("///") || trimmed.hasPrefix("import ") || raw.contains("words-ok") { continue }
      for (text, before) in literals(in: raw) where shown(text, before) { out.append("\(file):\(n + 1) \(text.prefix(70))") }
    }
    return out
  }

  @Test func theSettingsScreenReadsEveryWordFromAKey() throws {
    let found = try Self.faults("MoreScreens.swift")
    #expect(found.isEmpty, "\(found.count) lines written straight into Swift:\n\(found.joined(separator: "\n"))")
  }

  /// The start screens and the top bar chips read keys too (CH-IOS-GAPS rows 5.1 to 5.5).
  @Test func theStartScreensAndTheChipsReadEveryWordFromAKey() throws {
    let files = ["S00ModelGate.swift", "S01FirstRun.swift", "S02Queue.swift", "S03NewTicket.swift", "../Data/AppModel.swift"]
    let found = try files.flatMap { try Self.faults($0) }
    #expect(found.isEmpty, "\(found.count) lines written straight into Swift:\n\(found.joined(separator: "\n"))")
  }

  /// The line editor's pickers had a hard coded "Pick" (lead, 18 Nov): its words come from keys too.
  @Test func theLineEditorReadsEveryWordFromAKey() throws {
    let found = try Self.faults("S07LineEditor.swift")
    #expect(found.isEmpty, "\(found)")
  }

  @Test func theScannerSeesASentenceAndLeavesTheRest() {
    func hit(_ line: String) -> Bool {
      Self.literals(in: line).contains { Self.shown($0.text, $0.before) }
    }
    #expect(hit(#"Toggle("Device model only", isOn: x)"#))
    #expect(hit(#"Stepper("Tax \(a) %", value: v)"#))
    #expect(hit(#"Section { NavigationLink("About", value: p) }"#))
    #expect(!hit(#"Toggle(T("s15.shareUsage"), isOn: x)"#))
    #expect(hit(#"Button("Open", action: go)"#))
    #expect(hit(#".navigationTitle("Settings")"#))
    #expect(hit(#"TopBar(title: "More", showGate: g)"#))
    #expect(!hit(#"Text("cm").tag("cm")"#))
    #expect(!hit(#"Picker(T("s15.unit"), selection: u) { Text("cm").tag("cm") }"#))
    #expect(!hit(#".accessibilityIdentifier("delete-my-data")"#))
  }
}
