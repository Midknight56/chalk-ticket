import CoreText
import Testing
import UIKit
@testable import Chalk_Ticket

/// The redesign's faces are bundled and each weight resolves to its own face (the Hanken file is one variable font).
@MainActor
struct FontTests {
  init() { Fonts.register() }

  @Test func everyFontFileRegisters() {
    #expect(Fonts.files.count == 4)
    #expect(Fonts.register() == [])
  }

  @Test(arguments: [400, 500, 600])
  func hankenResolvesToItsWeight(_ weight: Int) {
    let font = Fonts.hanken(17, weight: weight)
    #expect(font.familyName == "Hanken Grotesk")
    let axes = CTFontCopyVariation(font as CTFont) as? [NSNumber: NSNumber] ?? [:]
    // Core Text leaves out an axis at its default, and the file's default weight is 400.
    #expect((axes[NSNumber(value: 0x7767_6874)]?.intValue ?? 400) == weight, "wght axis \(axes)")
  }

  @Test(arguments: ["ZillaSlab-SemiBold", "ZillaSlab-Bold", "IBMPlexMono-SemiBold"])
  func theSlabAndMonoFacesLoad(_ name: String) {
    #expect(UIFont(name: name, size: 17) != nil)
  }
}
