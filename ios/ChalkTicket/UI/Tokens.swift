import SwiftUI

/// Palette A, "Tape" (spec 11b), the default until the owner picks. One file, so a swap is one edit.
/// No grey anywhere: quiet states use ink at lower strength on paper.
enum Tokens {
  static let paper = Color(hex: 0xFBF7EC)
  static let card = Color(hex: 0xFFFFFF)
  static let ink = Color(hex: 0x1E1A16)
  static let tape = Color(hex: 0xF5C83B)
  static let tapePressed = Color(hex: 0xE0B22E)
  static let pinRed = Color(hex: 0xC8281E)
  static let thread = Color(hex: 0x1F4E9E)
  static let threadWash = Color(hex: 0xDCE8FB)
  static let leaf = Color(hex: 0x1F6B3A)
  static let leafWash = Color(hex: 0xE2F3DF)
  /// Ink for secondary text. A solid colour (not opacity) so contrast on paper is known: 6.9 to 1 on #FBF7EC.
  static let inkSoft = Color(hex: 0x5A5048)

  static let edge: CGFloat = 16
  static let gap: CGFloat = 12
  static let pad: CGFloat = 8
  static let touch: CGFloat = 44
  static let corner: CGFloat = 10

  /// Zilla Slab, Inter and IBM Plex Mono are bundled when shared/fonts lands; until then the system's serif,
  /// default and mono designs stand in.
  static func heading(_ size: CGFloat = 22) -> Font { .system(size: size, weight: .semibold, design: .serif) }
  static func number(_ size: CGFloat = 28) -> Font { .system(size: size, weight: .semibold, design: .serif) }
  static func amount(_ size: CGFloat = 20) -> Font { .system(size: size, weight: .medium, design: .monospaced) }
  static let body = Font.body
  static let small = Font.footnote
}

extension Color {
  init(hex: UInt32) {
    self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
  }
}

/// "1 ticket", "2 tickets".
func counted(_ n: Int, _ word: String) -> String { "\(n) \(word)\(n == 1 ? "" : "s")" }
