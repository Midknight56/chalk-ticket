import CoreText
import SwiftUI

/// The "tape, pressed flat" redesign: paper, ink and tape yellow, with a dark set of dark cloth and chalk ink.
/// Each colour reads the light or dark value from `Palette`, so a swap is one edit. No grey anywhere.
enum Tokens {
  /// One full set of colours, as the redesign's chalk-ticket-tokens.json.
  struct Palette: Equatable {
    var paper, card, ink, inkSoft, tape, tapePressed, onTape, pinRed, onRed, redWash, thread, threadWash, leaf, leafWash,
        lineSoft: UInt32

    static let light = Palette(paper: 0xFBF7EC, card: 0xFFFFFF, ink: 0x1E1A16, inkSoft: 0x5A4E40, tape: 0xF5C83B,
                               tapePressed: 0xE0B22E, onTape: 0x1E1A16, pinRed: 0xC8281E, onRed: 0xFFFFFF, redWash: 0xFBE3DF,
                               thread: 0x1F4E9E, threadWash: 0xDCE8FB, leaf: 0x1F6B3A, leafWash: 0xE2F3DF, lineSoft: 0xD8CDB8)
    static let dark = Palette(paper: 0x17130F, card: 0x231D17, ink: 0xF6F0E2, inkSoft: 0xC9BDA8, tape: 0xF5C83B,
                              tapePressed: 0xE0B22E, onTape: 0x1E1A16, pinRed: 0xFF8A7D, onRed: 0x1E1A16, redWash: 0x47201B,
                              thread: 0x9CC2F5, threadWash: 0x1B2C47, leaf: 0x9FD9A8, leafWash: 0x1D3324, lineSoft: 0x4A3F33)
  }

  private static func shade(_ key: KeyPath<Palette, UInt32>) -> Color {
    Color(light: Palette.light[keyPath: key], dark: Palette.dark[keyPath: key])
  }

  static let paper = shade(\.paper)
  static let card = shade(\.card)
  static let ink = shade(\.ink)
  static let tape = shade(\.tape)
  static let tapePressed = shade(\.tapePressed)
  /// Words and ticks on tape yellow: dark ink in both modes.
  static let onTape = shade(\.onTape)
  static let pinRed = shade(\.pinRed)
  /// Words on a red fill (the out of date band, CUT).
  static let onRed = shade(\.onRed)
  /// The unread sentence tint.
  static let redWash = shade(\.redWash)
  static let thread = shade(\.thread)
  static let threadWash = shade(\.threadWash)
  static let leaf = shade(\.leaf)
  static let leafWash = shade(\.leafWash)
  /// Ink for secondary text. A solid colour (not opacity) so contrast is known.
  static let inkSoft = shade(\.inkSoft)
  /// Card edges and the lines between rows.
  static let lineSoft = shade(\.lineSoft)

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
    /// The header status chips.
    static let pill: CGFloat = 14
  }

  /// Fixed sizes of particular parts.
  enum Size {
    static let chipHeight: CGFloat = 36
    /// The stitched tape button.
    static let stitchButton: CGFloat = 52
    static let noteEditor: CGFloat = 220
    static let pasteBox: CGFloat = 160
    static let priceField: CGFloat = 120
    static let garmentMap: CGFloat = 200
    static let mapMarker: CGFloat = 14
    static let garmentMapIcon: CGFloat = 150
    static let rowIcon: CGFloat = 26
    static let headerIcon: CGFloat = 22
    /// The garment tile on a queue row.
    static let rowTile: CGFloat = 48
    static let pdfWidth: CGFloat = 360
    static let paperColumn: CGFloat = 84
    static let paperRule: CGFloat = 2
    static let hairRule: CGFloat = 1
    static let ticketNumber: CGFloat = 40
    static let pinWidth: CGFloat = 14
    static let pinHeight: CGFloat = 22
    static let rulerHeight: CGFloat = 16
    static let rulerStep: CGFloat = 8
    static let edgeFade: CGFloat = 40
    static let pickerIcon: CGFloat = 30
    static let garmentTile: CGFloat = 72
    static let paperNumber: CGFloat = 64
  }

  /// Every icon the app shows, by role.
  /// Material Symbols names (UI/symbols.txt); ".fill" picks the filled cut.
  enum Icon {
    static let chevron = "chevron_right"
    static let back = "arrow_back"
    static let more = "more_horiz"
    static let arrow = "arrow_forward"
    static let ticket = "confirmation_number"
    static let queueTab = "confirmation_number"
    static let pricesTab = "sell"
    static let moreTab = "more_horiz"
    static let sync = "cloud_upload"
    static let model = "memory"
    static let locked = "lock"
    static let reading = "document_search"
    static let error = "error"
    static let info = "info"
    static let ready = "verified"
    static let search = "search"
    static let add = "add"
    static let late = "schedule"
    static let check = "check"
    static let approved = "done_all"
    static let edit = "edit"
    static let remove = "delete"
    static let hold = "touch_app"
    static let garment = "checkroom"
    static let tour = ["edit_note", "location_on", "gesture"]
  }

  /// Icon size: grows from `base` with the text size; a chip shows it smaller, the tour larger.
  enum IconSize {
    static let base: CGFloat = 11
    static let chip: CGFloat = 0.8
    static let tour: CGFloat = 3
  }

  /// Zilla Slab for headings (600) and numbers (700), IBM Plex Mono 600 for amounts, Hanken Grotesk for words.
  static func heading(_ size: CGFloat = 30) -> TypeSize { TypeSize(size: size, weight: .semibold, design: .serif) }
  static func number(_ size: CGFloat = 24) -> TypeSize { TypeSize(size: size, weight: .bold, design: .serif) }
  static func amount(_ size: CGFloat = 26) -> TypeSize { TypeSize(size: size, weight: .semibold, design: .monospaced) }
  static let body = text(.body)
  static let small = text(.footnote)

  /// A system text style at the board's size, in Hanken Grotesk: body 17, small 14, tab 13.
  static func text(_ style: Font.TextStyle, _ weight: Font.Weight? = nil) -> TypeSize {
    let sizes: [Font.TextStyle: (CGFloat, Font.Weight)] = [
      .largeTitle: (34, .regular), .title: (28, .regular), .title2: (22, .regular), .title3: (20, .regular),
      .headline: (17, .semibold), .body: (17, .regular), .callout: (16, .regular), .subheadline: (15, .regular),
      .footnote: (14, .regular), .caption: (13, .regular), .caption2: (12, .regular),
    ]
    let (size, standard) = sizes[style] ?? (17, .regular)
    return TypeSize(size: size, weight: weight ?? standard)
  }

  /// Every design size font, by role. Views use these, never a size. Words grow with the reader's text size.
  enum Fonts {
    static let screenTitle = Tokens.heading(22)
    static let section = Tokens.heading(18)
    static let tourTitle = Tokens.heading(26)
    static let firstRunTitle = Tokens.heading(30)
    static let numberSmall = Tokens.number(17)
    static let numberField = Tokens.number(20)
    static let numberLine = Tokens.number(24)
    static let numberCard = Tokens.number(22)
    static let numberEntry = Tokens.number(34)
    static let ticketNumber = Tokens.number(40)
    static let amountRow = Tokens.amount(18)
    static let paperNumber = TypeSize(size: 64, weight: .heavy, design: .monospaced)
    static let paperId = TypeSize(size: 10, weight: .regular, design: .monospaced)
    /// The ruler's marks and the icons are drawings, not words, so they keep their size.
    static let rulerMark = Font.system(size: 8, design: .monospaced)
  }

  /// A design size that grows with the reader's text size (Dynamic Type) the way the text style nearest it does, so
  /// 22 points at the default size is 22 points and larger at the accessibility sizes.
  struct TypeSize: Equatable {
    var size: CGFloat
    var weight: Font.Weight
    var design: Font.Design = .default

    func weight(_ w: Font.Weight) -> TypeSize { var t = self; t.weight = w; return t }
    func monospaced() -> TypeSize { var t = self; t.design = .monospaced; return t }

    /// The weight as a number on the 100 to 900 scale.
    var number: Int {
      switch weight {
      case .ultraLight: 200
      case .thin: 100
      case .light: 300
      case .medium: 500
      case .semibold: 600
      case .bold: 700
      case .heavy: 800
      case .black: 900
      default: 400
      }
    }

    var style: Font.TextStyle {
      let styles: [(CGFloat, Font.TextStyle)] = [(11, .caption2), (12, .caption), (13, .footnote), (15, .subheadline),
                                                 (16, .callout), (17, .body), (20, .title3), (22, .title2), (28, .title),
                                                 (34, .largeTitle)]
      return styles.min { abs($0.0 - size) < abs($1.0 - size) }!.1
    }
  }
}

extension View {
  func font(_ type: Tokens.TypeSize) -> some View { modifier(ScaledType(type)) }
}

/// Reads the reader's text size, so the type is sized again when they change it.
private struct ScaledType: ViewModifier {
  let type: Tokens.TypeSize
  @ScaledMetric private var size: CGFloat

  init(_ type: Tokens.TypeSize) {
    self.type = type
    _size = ScaledMetric(wrappedValue: type.size, relativeTo: type.style)
  }

  func body(content: Content) -> some View {
    content.font(Self.font(type, size))
  }

  /// The bundled face for a design and weight at a size.
  static func font(_ type: Tokens.TypeSize, _ size: CGFloat) -> Font {
    switch type.design {
    case .serif: .custom(type.number >= 700 ? "ZillaSlab-Bold" : "ZillaSlab-SemiBold", fixedSize: size)
    case .monospaced: .custom("IBMPlexMono-SemiBold", fixedSize: size)
    default: Font(Fonts.hanken(size, weight: type.number))
    }
  }
}

extension Color {
  /// A colour that follows the system's light or dark mode. SwiftUI resolves it on its render thread too, so the
  /// closure belongs to no actor and only picks between two colours made here.
  nonisolated init(light: UInt32, dark: UInt32) {
    let l = UIColor(rgb: light), d = UIColor(rgb: dark)
    self.init(uiColor: UIColor { @Sendable trait in trait.userInterfaceStyle == .dark ? d : l })
  }

  init(hex: UInt32) {
    self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
  }
}

extension UIColor {
  nonisolated convenience init(rgb: UInt32) {
    self.init(red: CGFloat((rgb >> 16) & 0xFF) / 255, green: CGFloat((rgb >> 8) & 0xFF) / 255, blue: CGFloat(rgb & 0xFF) / 255, alpha: 1)
  }
}

/// The redesign's type, bundled in shared/fonts (registered once at launch): Hanken Grotesk for words (one variable
/// file, the weight set on its wght axis), Zilla Slab for headings and ticket numbers, IBM Plex Mono for amounts.
enum Fonts {
  static let files = ["HankenGrotesk-Variable", "ZillaSlab-SemiBold", "ZillaSlab-Bold", "IBMPlexMono-SemiBold"]
  /// The icon subsets (Material Symbols Outlined 400, made by tools/symbols.py), in the app's own folder.
  static let iconFiles = ["AppSymbols", "AppSymbolsFill"]

  /// The files that did not register (none in a whole build).
  @discardableResult static func register() -> [String] {
    (files.map { ($0, "shared/fonts") } + iconFiles.map { ($0, nil) }).compactMap { name, folder in
      guard let url = Bundle.main.url(forResource: name, withExtension: "ttf", subdirectory: folder) else { return name }
      var error: Unmanaged<CFError>?
      if CTFontManagerRegisterFontsForURL(url as CFURL, .process, &error) { return nil }
      let code = error.map { CFErrorGetCode($0.takeRetainedValue()) }
      return code == CTFontManagerError.alreadyRegistered.rawValue ? nil : name
    }
  }

  /// Hanken Grotesk at a weight from 100 to 900.
  static func hanken(_ size: CGFloat, weight: Int) -> UIFont {
    let wght = NSNumber(value: 0x7767_6874)  // the 'wght' axis tag
    let variation = UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String)
    let d = UIFontDescriptor(fontAttributes: [.name: "HankenGrotesk-Regular", variation: [wght: weight]])
    return UIFont(descriptor: d, size: size)
  }
}
