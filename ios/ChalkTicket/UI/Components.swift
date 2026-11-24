import SwiftUI

/// The board's two buttons. `filled`: the one stitched tape button a screen has (52 high, 2 pt ink edge, tape fill,
/// dark words, a dashed stitch 6 pt inside). Else outlined: 44 high, 2 pt ink edge, no fill.
struct StitchButtonStyle: ButtonStyle {
  var filled = true

  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .font(Tokens.text(.body, .semibold))
      .foregroundStyle(filled ? Tokens.onTape : Tokens.ink)
      .multilineTextAlignment(.center)
      .padding(.horizontal, Tokens.edge)
      .padding(.vertical, Tokens.pad)
      .frame(minHeight: filled ? Tokens.Size.stitchButton : Tokens.touch)
      .frame(maxWidth: .infinity)
      .background(
        RoundedRectangle(cornerRadius: Tokens.corner)
          .fill(filled ? (configuration.isPressed ? Tokens.tapePressed : Tokens.tape) : (configuration.isPressed ? Tokens.lineSoft : .clear))
      )
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.bold))
      .overlay {
        if filled {
          RoundedRectangle(cornerRadius: Tokens.corner - Tokens.Space.s)
            .stroke(Tokens.onTape, style: StrokeStyle(lineWidth: Tokens.Stroke.mid, dash: [6, 4]))
            .padding(Tokens.Space.s)
        }
      }
      .contentShape(RoundedRectangle(cornerRadius: Tokens.corner))
      .modifier(Greyed())
  }
}

/// A disabled button reads as greyed, as on the web (`.btn:disabled`).
private struct Greyed: ViewModifier {
  @Environment(\.isEnabled) private var enabled
  func body(content: Content) -> some View { content.opacity(enabled ? 1 : Tokens.Opacity.greyed) }
}

/// A filter or choice pill, as the board's queue filters: 2 pt ink edge on the card colour; `chosen` fills it with
/// tape yellow and dark words.
struct Chip: View {
  var title: String
  var chosen = false
  var action: () -> Void

  var body: some View {
    Button(action: action) {
      Text(title)
        .font(Tokens.text(.footnote, chosen ? .bold : .semibold))
        .foregroundStyle(chosen ? Tokens.onTape : Tokens.ink)
        .padding(.horizontal, Tokens.Space.l)
        .frame(minHeight: Tokens.touch)
        .background(Capsule().fill(chosen ? Tokens.tape : Tokens.card))
        .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.bold))
    }
    .buttonStyle(.plain)
    .accessibilityAddTraits(chosen ? .isSelected : [])
  }
}

/// The source chip on every AI answer: leaf for the device, thread blue for the cloud, plain ink when the backend did
/// not report the side (R40: never cloud or device then).
struct SourceChip: View {
  enum Side { case device, cloud, hand, unknown }
  var side: Side

  /// The side of a line from its stored origin.
  static func side(origin: String?) -> Side {
    switch origin {
    case "cloud": .cloud
    case "device": .device
    case "unknown": .unknown
    default: .hand
    }
  }

  static func text(_ side: Side) -> String {
    switch side {
    case .device: T("chip.source.device")
    case .cloud: T("chip.source.cloud")
    case .hand: T("chip.source.manual")
    case .unknown: T("chip.source.unknown")
    }
  }

  var body: some View {
    // Filled chips have no edge (the board); the hand chip has an ink edge, the unknown one a dashed quiet edge.
    let (fg, bg): (Color, Color) = switch side {
    case .device: (Tokens.leaf, Tokens.leafWash)
    case .cloud: (Tokens.thread, Tokens.threadWash)
    case .hand: (Tokens.ink, .clear)
    case .unknown: (Tokens.inkSoft, .clear)
    }
    Text(Self.text(side))
      .font(Tokens.text(.footnote, .semibold))
      .foregroundStyle(fg)
      .padding(.horizontal, Tokens.Space.row)
      .padding(.vertical, Tokens.Space.xs)
      .background(Capsule().fill(bg))
      .overlay {
        switch side {
        case .hand: Capsule().strokeBorder(Tokens.ink, lineWidth: Tokens.Stroke.mid)
        case .unknown: Capsule().strokeBorder(Tokens.inkSoft, style: StrokeStyle(lineWidth: Tokens.Stroke.mid, dash: [4, 3]))
        default: EmptyView()
        }
      }
  }
}

/// A pin drawn as a pin: a round head and a point.
nonisolated struct PinShape: Shape {
  func path(in rect: CGRect) -> Path {
    var p = Path()
    let r = rect.width * 0.38
    let head = CGPoint(x: rect.midX, y: rect.minY + r)
    p.addEllipse(in: CGRect(x: head.x - r, y: head.y - r, width: r * 2, height: r * 2))
    p.move(to: CGPoint(x: rect.midX - r * 0.25, y: head.y + r * 0.6))
    p.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
    p.addLine(to: CGPoint(x: rect.midX + r * 0.25, y: head.y + r * 0.6))
    p.closeSubpath()
    return p
  }
}

struct PinIcon: View {
  var red = true
  var body: some View {
    PinShape().fill(red ? Tokens.pinRed : Tokens.thread).frame(width: Tokens.Size.pinWidth, height: Tokens.Size.pinHeight)
      .accessibilityLabel(red ? "Must answer" : "Notice")
  }
}

/// The ruler strip under the top bar: a tick every 8 pt, a longer one each fifth, a number each tenth.
struct RulerStrip: View {
  var body: some View {
    Canvas { context, size in
      var i = 0
      var x: CGFloat = 0
      while x <= size.width {
        let tall: CGFloat = i % 10 == 0 ? 12 : (i % 5 == 0 ? 9 : 5)
        context.fill(Path(CGRect(x: x, y: 0, width: Tokens.Size.hairRule, height: tall)), with: .color(Tokens.onTape))
        if i % 10 == 0, i > 0 {
          context.draw(Text("\(i / 10)").font(Tokens.Fonts.rulerMark).foregroundStyle(Tokens.onTape),
                       at: CGPoint(x: x + 5, y: 13))
        }
        i += 1
        x += Tokens.Size.rulerStep
      }
    }
    .frame(height: Tokens.Size.rulerHeight)
    .background(Tokens.tape)
    // The board's 1.5 pt ink lines above and below the strip.
    .overlay(alignment: .top) { Tokens.ink.frame(height: Tokens.Stroke.mid) }
    .overlay(alignment: .bottom) { Tokens.ink.frame(height: Tokens.Stroke.mid) }
    .accessibilityHidden(true)
  }
}

/// The top bar on every screen, in the board's order: the name, a row of quiet status chips, then the ruler strip.
/// At phone widths the chips get their own row.
struct TopBar: View {
  @Environment(AppModel.self) private var app
  var title: String
  var showGate: () -> Void

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.none) {
      Text(title).font(Tokens.heading()).foregroundStyle(Tokens.ink)
        .padding(.horizontal, Tokens.edge).padding(.top, Tokens.Space.m)
        .accessibilityAddTraits(.isHeader)
      // One row when both chips fit on one line each; else each chip takes its own row.
      ViewThatFits(in: .horizontal) {
        HStack(spacing: Tokens.Space.s) {
          syncChip
          modelChip
          Spacer(minLength: 0)
        }
        VStack(alignment: .leading, spacing: Tokens.Space.none) {
          syncChip
          modelChip
        }
      }
      .padding(.horizontal, Tokens.edge)
      RulerStrip()
    }
    .background(Tokens.paper)
  }

  private var syncChip: some View {
    StatusChip(text: app.syncWords, tone: .quiet).fixedSize()
      .frame(minHeight: Tokens.touch)
  }

  private var modelChip: some View {
    let tone: StatusChip.Tone = switch app.gateState {
    case .ready: .device
    case .missing(.modelDownloading): .quiet
    case .missing: app.shop?.deviceOnly == true ? .quiet : .cloud
    }
    return Button(action: showGate) {
      StatusChip(text: app.modelChipWords, tone: tone).fixedSize()
        .frame(minHeight: Tokens.touch)
        .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityHint("Opens the model screen")
  }
}

/// A header chip, as the board: quiet ones have the card fill and a soft edge; filled ones have no edge.
struct StatusChip: View {
  enum Tone { case quiet, device, cloud }
  var text: String
  var tone = Tone.quiet

  var body: some View {
    let (fg, bg): (Color, Color) = switch tone {
    case .quiet: (Tokens.ink, Tokens.card)
    case .device: (Tokens.leaf, Tokens.leafWash)
    case .cloud: (Tokens.thread, Tokens.threadWash)
    }
    Text(text)
      .font(Tokens.text(.caption, .semibold))
      .foregroundStyle(fg)
      .lineLimit(2)
      .padding(.horizontal, Tokens.Space.row)
      .padding(.vertical, Tokens.Space.xs)
      .background(RoundedRectangle(cornerRadius: Tokens.Radius.pill).fill(bg))
      .overlay {
        if tone == .quiet {
          RoundedRectangle(cornerRadius: Tokens.Radius.pill).strokeBorder(Tokens.inkSoft, lineWidth: Tokens.Stroke.mid)
        }
      }
  }
}

/// A card: card fill with a 1 pt soft edge, as the board.
struct CardBox<Content: View>: View {
  @ViewBuilder var content: Content
  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.m) { content }
      .padding(Tokens.gap)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.lineSoft, lineWidth: Tokens.Stroke.thin))
  }
}

/// Section heading inside a screen.
struct SectionTitle: View {
  var text: String
  var body: some View {
    Text(text).font(Tokens.Fonts.section).foregroundStyle(Tokens.ink).accessibilityAddTraits(.isHeader)
  }
}

/// A one line notice with an icon, for errors and states (text and icon as well as colour).
struct Notice: View {
  var text: String
  var error = false
  var body: some View {
    Label(text, systemImage: error ? "exclamationmark.circle" : "info.circle")
      .font(Tokens.text(.callout))
      .foregroundStyle(error ? Tokens.pinRed : Tokens.ink)
      .frame(maxWidth: .infinity, alignment: .leading)
  }
}

/// Why a main button is greyed. With `go`, the line is a button that opens or points to the place to act.
struct WhyLine: View {
  var text: String
  var go: (() -> Void)?
  var body: some View {
    if let go {
      Button(action: go) {
        HStack(spacing: Tokens.Space.s) {
          Text(text).fixedSize(horizontal: false, vertical: true)
          Image(systemName: Tokens.Icon.chevron)
        }
        .font(Tokens.small).foregroundStyle(Tokens.pinRed)
        .frame(maxWidth: .infinity, minHeight: Tokens.touch, alignment: .leading)
        .contentShape(Rectangle())
      }
      .accessibilityIdentifier("why")
    } else {
      Text(text).font(Tokens.small).foregroundStyle(Tokens.pinRed).fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityIdentifier("why")
    }
  }
}

extension View {
  /// A tap on the greyed button runs `go`: a disabled button takes no taps, so a clear layer on top takes them.
  func tapWhenGreyed(_ go: (() -> Void)?) -> some View {
    overlay {
      if let go { Color.clear.contentShape(Rectangle()).onTapGesture(perform: go).accessibilityHidden(true) }
    }
  }

  /// A red outline that shows for a moment on the place a greyed button points to.
  func outlined(_ on: Bool) -> some View {
    overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(on ? Tokens.pinRed : .clear, lineWidth: Tokens.Stroke.bold))
      .animation(.easeOut, value: on)
  }
}
