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

  /// The pairs each screen draws, read from one palette (light or dark).
  static func pairs(_ p: Tokens.Palette) -> [Contrast.Pair] {
    let pair = { (name: String, text: UInt32, background: UInt32) in Contrast.Pair(name, text: text, background: background) }
    let pointed = { (name: String, text: UInt32, page: UInt32) in
      Contrast.Pair(name, text: text, background: Contrast.over(p.pinRed, page, alpha: Tokens.Opacity.point))
    }
    return [
      pair("ink on paper (body text)", p.ink, p.paper),
      pair("ink on card (cards)", p.ink, p.card),
      pair("inkSoft on paper (small text, hints)", p.inkSoft, p.paper),
      pair("inkSoft on card (small text on cards)", p.inkSoft, p.card),
      pair("onTape on tape (StitchButton, chosen Chip, ruler)", p.onTape, p.tape),
      pair("onTape on tapePressed (pressed StitchButton)", p.onTape, p.tapePressed),
      pair("pinRed on paper (Notice, errors)", p.pinRed, p.paper),
      pair("pinRed on card (red pin card, field errors)", p.pinRed, p.card),
      pair("onRed on pinRed (S10 out of date band, CUT tag)", p.onRed, p.pinRed),
      pair("ink on redWash (the unread sentence)", p.ink, p.redWash),
      pair("thread on threadWash (cloud chip, blue pin card)", p.thread, p.threadWash),
      pair("thread on card (links)", p.thread, p.card),
      pair("leaf on leafWash (device chip)", p.leaf, p.leafWash),
      pair("leaf on paper (Saved, locked label)", p.leaf, p.paper),
      pointed("ink on the point wash over paper (S6 pointed clause)", p.ink, p.paper),
      pointed("pinRed on the point wash over paper (S6 pointed boxed clause)", p.pinRed, p.paper),
    ]
  }

  @Test func everyTextAndBackgroundPairIs45OrMoreInLightAndDark() {
    let faults = Contrast.faults(Self.pairs(.light)) + Contrast.faults(Self.pairs(.dark))
    #expect(faults == [], "\(faults)")
    // The ticket paper prints black on white in both modes.
    #expect(Contrast.faults([Self.pair("sheetInk on sheet (the paper)", Tokens.sheetInk, Tokens.sheet)]) == [])
  }

  /// The values of the redesign's chalk-ticket-tokens.json.
  @Test func theValuesMatchTheRedesign() {
    let light = Tokens.Palette(paper: 0xFBF7EC, card: 0xFFFFFF, ink: 0x1E1A16, inkSoft: 0x5A4E40, tape: 0xF5C83B,
                               tapePressed: 0xE0B22E, onTape: 0x1E1A16, pinRed: 0xC8281E, onRed: 0xFFFFFF, redWash: 0xFBE3DF,
                               thread: 0x1F4E9E, threadWash: 0xDCE8FB, leaf: 0x1F6B3A, leafWash: 0xE2F3DF, lineSoft: 0xD8CDB8)
    let dark = Tokens.Palette(paper: 0x17130F, card: 0x231D17, ink: 0xF6F0E2, inkSoft: 0xC9BDA8, tape: 0xF5C83B,
                              tapePressed: 0xE0B22E, onTape: 0x1E1A16, pinRed: 0xFF8A7D, onRed: 0x1E1A16, redWash: 0x47201B,
                              thread: 0x9CC2F5, threadWash: 0x1B2C47, leaf: 0x9FD9A8, leafWash: 0x1D3324, lineSoft: 0x4A3F33)
    #expect(Tokens.Palette.light == light)
    #expect(Tokens.Palette.dark == dark)
  }
}

/// SwiftUI resolves a colour on its render thread, not only the main one. A light and dark colour whose closure
/// belonged to the main actor stops the app there (Signed First's UI tests crashed in Color.init(light:dark:)).
struct DynamicColorThreadTests {
  @MainActor @Test func aLightAndDarkColourResolvesOffTheMainThread() async {
    let color = UIColor(Color(light: 0x112233, dark: 0x445566))
    let hex = await Task.detached { () -> UInt32 in
      let c = color.resolvedColor(with: UITraitCollection(userInterfaceStyle: .dark))
      var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
      c.getRed(&r, green: &g, blue: &b, alpha: &a)
      return (UInt32((r * 255).rounded()) << 16) | (UInt32((g * 255).rounded()) << 8) | UInt32((b * 255).rounded())
    }.value
    #expect(hex == 0x445566)
  }
}
