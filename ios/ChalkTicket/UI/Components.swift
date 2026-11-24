import SwiftUI

/// The main button: 10 pt corners, 2 pt ink outline, tape fill, ink text, and a dashed stitch line 4 pt inside.
struct StitchButtonStyle: ButtonStyle {
  var filled = true

  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .font(Tokens.text(.body, .semibold))
      .foregroundStyle(Tokens.ink)
      .padding(.horizontal, Tokens.edge)
      .frame(minHeight: Tokens.touch + 4)
      .frame(maxWidth: .infinity)
      .background(
        RoundedRectangle(cornerRadius: Tokens.corner)
          .fill(filled ? (configuration.isPressed ? Tokens.tapePressed : Tokens.tape) : Tokens.card)
      )
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.bold))
      .overlay(
        RoundedRectangle(cornerRadius: Tokens.corner - 4)
          .stroke(Tokens.ink.opacity(filled ? 0.55 : 0.35), style: StrokeStyle(lineWidth: Tokens.Stroke.mid, dash: [6, 4]))
          .padding(Tokens.Space.xs)
      )
      .modifier(Greyed())
  }
}

/// A disabled button reads as greyed, as on the web (`.btn:disabled`).
private struct Greyed: ViewModifier {
  @Environment(\.isEnabled) private var enabled
  func body(content: Content) -> some View { content.opacity(enabled ? 1 : Tokens.Opacity.greyed) }
}

/// A small rounded chip. `chosen` fills it with tape yellow.
struct Chip: View {
  var title: String
  var chosen = false
  var action: () -> Void

  var body: some View {
    Button(action: action) {
      Text(title)
        .font(Tokens.text(.subheadline, chosen ? .semibold : .regular))
        .foregroundStyle(Tokens.ink)
        .padding(.horizontal, Tokens.Space.l)
        .frame(minHeight: Tokens.touch)
        .background(Capsule().fill(chosen ? Tokens.tape : Tokens.card))
        .overlay(Capsule().stroke(Tokens.ink, lineWidth: chosen ? 2 : 1))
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
    let (fg, bg): (Color, Color) = switch side {
    case .device: (Tokens.leaf, Tokens.leafWash)
    case .cloud: (Tokens.thread, Tokens.threadWash)
    case .hand, .unknown: (Tokens.ink, Tokens.paper)
    }
    let text = Self.text(side)
    Text(text)
      .font(Tokens.text(.caption, .semibold))
      .foregroundStyle(fg)
      .padding(.horizontal, Tokens.Space.m)
      .padding(.vertical, Tokens.Space.xs)
      .background(Capsule().fill(bg))
      .overlay(Capsule().stroke(fg, lineWidth: Tokens.Stroke.thin))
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
        context.fill(Path(CGRect(x: x, y: 0, width: Tokens.Size.hairRule, height: tall)), with: .color(Tokens.ink))
        if i % 10 == 0, i > 0 {
          context.draw(Text("\(i / 10)").font(Tokens.Fonts.rulerMark).foregroundStyle(Tokens.ink),
                       at: CGPoint(x: x + 5, y: 13))
        }
        i += 1
        x += Tokens.Size.rulerStep
      }
    }
    .frame(height: Tokens.Size.rulerHeight)
    .background(Tokens.tape)
    .accessibilityHidden(true)
  }
}

/// The top bar on every screen: the name, the ruler strip, then a status row with the sync chip and the model chip.
/// At phone widths the chips get their own row.
struct TopBar: View {
  @Environment(AppModel.self) private var app
  var title: String
  var showGate: () -> Void

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.none) {
      Text(title).font(Tokens.heading()).foregroundStyle(Tokens.ink)
        .padding(.horizontal, Tokens.edge).padding(.vertical, Tokens.Space.m)
        .accessibilityAddTraits(.isHeader)
      RulerStrip()
      // One row when both chips fit on one line each; else each chip takes the full row.
      ViewThatFits(in: .horizontal) {
        HStack(spacing: Tokens.gap) {
          syncChip
          Spacer(minLength: 0)
          modelChip
        }
        VStack(alignment: .leading, spacing: Tokens.Space.s) {
          syncChip
          modelChip
        }
      }
      .padding(.horizontal, Tokens.edge).padding(.vertical, Tokens.Space.s)
    }
    .background(Tokens.paper)
  }

  private var syncChip: some View {
    StatusChip(text: app.syncWords, systemImage: Tokens.Icon.sync).fixedSize()
  }

  private var modelChip: some View {
    Button(action: showGate) { StatusChip(text: app.modelChipWords, systemImage: Tokens.Icon.model).fixedSize() }
      .buttonStyle(.plain)
      .accessibilityHint("Opens the model screen")
  }
}

struct StatusChip: View {
  var text: String
  var systemImage: String

  var body: some View {
    Label(text, systemImage: systemImage)
      .font(Tokens.text(.caption))
      .foregroundStyle(Tokens.ink)
      .lineLimit(2)
      .padding(.horizontal, Tokens.Space.m)
      .frame(minHeight: Tokens.touch)
      .background(Capsule().fill(Tokens.card))
      .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
  }
}

/// A white card with an ink edge.
struct CardBox<Content: View>: View {
  @ViewBuilder var content: Content
  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.m) { content }
      .padding(Tokens.gap)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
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
