import SwiftUI

/// Palette A, "Tape", the default until the owner picks. One file, so a swap is one edit.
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

  /// The job ticket paper: black on white, the same on screen and when printed.
  static let sheet = Color(hex: 0xFFFFFF)
  static let sheetInk = Color(hex: 0x000000)
  static let sheetRule = Color(hex: 0x000000).opacity(0.3)

  static let edge: CGFloat = 16
  static let gap: CGFloat = 12
  static let pad: CGFloat = 8
  static let touch: CGFloat = 44
  static let corner: CGFloat = 10

  /// The spacing scale. Views use these names, never a number.
  enum Space {
    static let none: CGFloat = 0
    static let hair: CGFloat = 2
    static let tight: CGFloat = 3
    static let xs: CGFloat = 4
    static let editorInset: CGFloat = 5
    static let s: CGFloat = 6
    static let m: CGFloat = 8
    static let row: CGFloat = 10
    static let l: CGFloat = 12
    static let sheet: CGFloat = 14
    static let xl: CGFloat = 16
    static let pdfMargin: CGFloat = 18
    static let xxl: CGFloat = 20
    static let huge: CGFloat = 24
    static let section: CGFloat = 32
  }

  /// Stroke widths.
  enum Opacity {
    /// The wash on the place a greyed button points to. At 12% the red pin line on it was 4.30 to 1; at 8% it passes,
    /// as Android's red wash (ThemeContrastTests).
    static let point: Double = 0.08
    /// A disabled button, as the web's `.btn:disabled`.
    static let greyed: Double = 0.55
  }

  enum Stroke {
    static let thin: CGFloat = 1
    static let mid: CGFloat = 1.5
    static let bold: CGFloat = 2
    static let chalk: CGFloat = 6
  }

  /// Corner radii.
  enum Radius {
    static let small: CGFloat = 4
    static let chip: CGFloat = 6
    static let box: CGFloat = 8
    static let card: CGFloat = 10
  }

  /// Fixed sizes of particular parts.
  enum Size {
    static let chipHeight: CGFloat = 36
    static let noteEditor: CGFloat = 220
    static let pasteBox: CGFloat = 160
    static let priceField: CGFloat = 120
    static let holdBar: CGFloat = 56
    static let garmentMap: CGFloat = 200
    static let mapMarker: CGFloat = 14
    static let garmentMapIcon: CGFloat = 150
    static let rowIcon: CGFloat = 26
    static let headerIcon: CGFloat = 22
    static let pdfWidth: CGFloat = 360
    static let paperColumn: CGFloat = 84
    static let paperRule: CGFloat = 2
    static let hairRule: CGFloat = 1
    static let ticketNumber: CGFloat = 40
    static let pinWidth: CGFloat = 14
    static let pinHeight: CGFloat = 22
    static let rulerHeight: CGFloat = 18
    static let rulerStep: CGFloat = 8
    static let edgeFade: CGFloat = 40
    static let pickerIcon: CGFloat = 30
    static let garmentTile: CGFloat = 72
    static let paperNumber: CGFloat = 64
  }

  /// Every icon the app shows, by role.
  enum Icon {
    static let chevron = "chevron.right"
    static let back = "chevron.left"
    static let more = "ellipsis.circle"
    static let arrow = "arrow.right"
    static let ticket = "ticket"
    static let queueTab = "list.bullet.rectangle"
    static let pricesTab = "tag"
    static let moreTab = "ellipsis.circle"
    static let sync = "tray.and.arrow.up"
    static let model = "cpu"
    static let locked = "lock"
    static let reading = "text.magnifyingglass"
  }

  /// Zilla Slab, Inter and IBM Plex Mono are bundled when shared/fonts lands; until then the system's serif,
  /// default and mono designs stand in.
  static func heading(_ size: CGFloat = 22) -> Font { .system(size: size, weight: .semibold, design: .serif) }
  static func number(_ size: CGFloat = 28) -> Font { .system(size: size, weight: .semibold, design: .serif) }
  static func amount(_ size: CGFloat = 20) -> Font { .system(size: size, weight: .medium, design: .monospaced) }
  static let body = Font.body
  static let small = Font.footnote

  /// Every fixed size font, by role. Views use these, never a size.
  enum Fonts {
    static let screenTitle = Tokens.heading(22)
    static let section = Tokens.heading(18)
    static let tourTitle = Tokens.heading(26)
    static let firstRunTitle = Tokens.heading(30)
    static let numberSmall = Tokens.number(17)
    static let numberField = Tokens.number(20)
    static let numberLine = Tokens.number(24)
    static let numberCard = Tokens.number(28)
    static let numberEntry = Tokens.number(34)
    static let ticketNumber = Tokens.number(40)
    static let amountRow = Tokens.amount(18)
    static let paperNumber = Font.system(size: 64, weight: .heavy, design: .monospaced)
    static let paperId = Font.system(size: 10, design: .monospaced)
    static let rulerMark = Font.system(size: 8, design: .monospaced)
    static let emptyIcon = Font.system(size: 64)
    static let tourIcon = Font.system(size: 72)
  }
}

extension Color {
  init(hex: UInt32) {
    self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
  }
}

