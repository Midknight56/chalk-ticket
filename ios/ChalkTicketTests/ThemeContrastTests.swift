import HybridKit
import SwiftUI
import Testing
import UIKit
@testable import Chalk_Ticket

/// WCAG 1.4.3 on every text and background pair the iPhone screens draw (kit `Contrast`, as Android's
/// ThemeContrastTest): body text needs 4.5 to 1. Each pair names where it is drawn; a pair no screen draws is not here.
/// A see-through fill is mixed over the page under it with `Contrast.over`.
@MainActor
struct ThemeContrastTests {
  static func hex(_ c: Color) -> UInt32 {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    UIColor(c).getRed(&r, green: &g, blue: &b, alpha: &a)
    return (UInt32((r * 255).rounded()) << 16) | (UInt32((g * 255).rounded()) << 8) | UInt32((b * 255).rounded())
  }

  static func pair(_ name: String, _ text: Color, _ background: Color) -> Contrast.Pair {
    Contrast.Pair(name, text: hex(text), background: hex(background))
  }

  /// The point wash (red at `Opacity.point`) over a page.
  static func pointed(_ name: String, _ text: Color, over page: Color) -> Contrast.Pair {
    Contrast.Pair(name, text: hex(text), background: Contrast.over(hex(Tokens.pinRed), hex(page), alpha: Tokens.Opacity.point))
  }

  var pairs: [Contrast.Pair] {
    [
      Self.pair("ink on paper (body text)", Tokens.ink, Tokens.paper),
      Self.pair("ink on card (cards)", Tokens.ink, Tokens.card),
      Self.pair("inkSoft on paper (small text, hints)", Tokens.inkSoft, Tokens.paper),
      Self.pair("inkSoft on card (small text on cards)", Tokens.inkSoft, Tokens.card),
      Self.pair("ink on tape (StitchButton, chosen Chip, ruler)", Tokens.ink, Tokens.tape),
      Self.pair("ink on tapePressed (pressed StitchButton)", Tokens.ink, Tokens.tapePressed),
      Self.pair("pinRed on paper (Notice, errors)", Tokens.pinRed, Tokens.paper),
      Self.pair("pinRed on card (red pin card, field errors)", Tokens.pinRed, Tokens.card),
      Self.pair("white on pinRed (S10 out of date band)", .white, Tokens.pinRed),
      Self.pair("thread on threadWash (cloud chip, blue pin card)", Tokens.thread, Tokens.threadWash),
      Self.pair("leaf on leafWash (device chip)", Tokens.leaf, Tokens.leafWash),
      Self.pair("leaf on paper (Saved, locked label)", Tokens.leaf, Tokens.paper),
      Self.pointed("ink on the point wash over paper (S6 pointed clause)", Tokens.ink, over: Tokens.paper),
      Self.pointed("pinRed on the point wash over paper (S6 pointed boxed clause)", Tokens.pinRed, over: Tokens.paper),
      Self.pair("sheetInk on sheet (the paper)", Tokens.sheetInk, Tokens.sheet),
    ]
  }

  @Test func everyTextAndBackgroundPairIs45OrMore() {
    let faults = Contrast.faults(pairs)
    #expect(faults == [], "\(faults)")
  }
}
