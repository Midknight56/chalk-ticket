import SwiftUI

/// The main button: 10 pt corners, 2 pt ink outline, tape fill, ink text, and a dashed stitch line 4 pt inside.
struct StitchButtonStyle: ButtonStyle {
  var filled = true

  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .font(.body.weight(.semibold))
      .foregroundStyle(Tokens.ink)
      .padding(.horizontal, Tokens.edge)
      .frame(minHeight: Tokens.touch + 4)
      .frame(maxWidth: .infinity)
      .background(
        RoundedRectangle(cornerRadius: Tokens.corner)
          .fill(filled ? (configuration.isPressed ? Tokens.tapePressed : Tokens.tape) : Tokens.card)
      )
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: 2))
      .overlay(
        RoundedRectangle(cornerRadius: Tokens.corner - 4)
          .stroke(Tokens.ink.opacity(filled ? 0.55 : 0.35), style: StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
          .padding(4)
      )
  }
}

/// A small rounded chip. `chosen` fills it with tape yellow.
struct Chip: View {
  var title: String
  var chosen = false
  var action: () -> Void

  var body: some View {
    Button(action: action) {
      Text(title)
        .font(.subheadline.weight(chosen ? .semibold : .regular))
        .foregroundStyle(Tokens.ink)
        .padding(.horizontal, 12)
        .frame(minHeight: Tokens.touch)
        .background(Capsule().fill(chosen ? Tokens.tape : Tokens.card))
        .overlay(Capsule().stroke(Tokens.ink, lineWidth: chosen ? 2 : 1))
    }
    .buttonStyle(.plain)
    .accessibilityAddTraits(chosen ? .isSelected : [])
  }
}

/// The source chip on every AI answer: leaf for the device, thread blue for the cloud (spec 11c).
struct SourceChip: View {
  enum Side { case device, cloud, hand }
  var side: Side

  var body: some View {
    let (text, fg, bg): (String, Color, Color) = switch side {
    case .device: ("On this device", Tokens.leaf, Tokens.leafWash)
    case .cloud: ("In the cloud", Tokens.thread, Tokens.threadWash)
    case .hand: ("By hand", Tokens.ink, Tokens.paper)
    }
    Text(text)
      .font(.caption.weight(.semibold))
      .foregroundStyle(fg)
      .padding(.horizontal, 8)
      .padding(.vertical, 4)
      .background(Capsule().fill(bg))
      .overlay(Capsule().stroke(fg, lineWidth: 1))
  }
}

/// A pin drawn as a pin: a round head and a point (spec 11c).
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
    PinShape().fill(red ? Tokens.pinRed : Tokens.thread).frame(width: 14, height: 22)
      .accessibilityLabel(red ? "Must answer" : "Notice")
  }
}

/// The ruler strip under the top bar: a tick every 8 pt, a longer one each fifth, a number each tenth (spec 11b).
struct RulerStrip: View {
  var body: some View {
    Canvas { context, size in
      var i = 0
      var x: CGFloat = 0
      while x <= size.width {
        let tall: CGFloat = i % 10 == 0 ? 12 : (i % 5 == 0 ? 9 : 5)
        context.fill(Path(CGRect(x: x, y: 0, width: 1, height: tall)), with: .color(Tokens.ink))
        if i % 10 == 0, i > 0 {
          context.draw(Text("\(i / 10)").font(.system(size: 8, design: .monospaced)).foregroundStyle(Tokens.ink),
                       at: CGPoint(x: x + 5, y: 13))
        }
        i += 1
        x += 8
      }
    }
    .frame(height: 18)
    .background(Tokens.tape)
    .accessibilityHidden(true)
  }
}

/// The top bar on every screen: the name, the ruler strip, then a status row with the sync chip and the model chip.
/// At phone widths the chips get their own row (16.A15).
struct TopBar: View {
  @Environment(AppModel.self) private var app
  var title: String
  var showGate: () -> Void

  var body: some View {
    VStack(alignment: .leading, spacing: 0) {
      Text(title).font(Tokens.heading()).foregroundStyle(Tokens.ink)
        .padding(.horizontal, Tokens.edge).padding(.vertical, 8)
        .accessibilityAddTraits(.isHeader)
      RulerStrip()
      // One row when both chips fit on one line each; else each chip takes the full row.
      ViewThatFits(in: .horizontal) {
        HStack(spacing: Tokens.gap) {
          syncChip
          Spacer(minLength: 0)
          modelChip
        }
        VStack(alignment: .leading, spacing: 6) {
          syncChip
          modelChip
        }
      }
      .padding(.horizontal, Tokens.edge).padding(.vertical, 6)
    }
    .background(Tokens.paper)
  }

  private var syncChip: some View {
    StatusChip(text: app.syncWords, systemImage: "tray.and.arrow.up").fixedSize()
  }

  private var modelChip: some View {
    Button(action: showGate) { StatusChip(text: app.modelChipWords, systemImage: "cpu").fixedSize() }
      .buttonStyle(.plain)
      .accessibilityHint("Opens the model screen")
  }
}

struct StatusChip: View {
  var text: String
  var systemImage: String

  var body: some View {
    Label(text, systemImage: systemImage)
      .font(.caption)
      .foregroundStyle(Tokens.ink)
      .lineLimit(2)
      .padding(.horizontal, 8)
      .frame(minHeight: Tokens.touch)
      .background(Capsule().fill(Tokens.card))
      .overlay(Capsule().stroke(Tokens.ink, lineWidth: 1))
  }
}

/// A white card with an ink edge.
struct CardBox<Content: View>: View {
  @ViewBuilder var content: Content
  var body: some View {
    VStack(alignment: .leading, spacing: 8) { content }
      .padding(Tokens.gap)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: 1))
  }
}

/// Section heading inside a screen.
struct SectionTitle: View {
  var text: String
  var body: some View {
    Text(text).font(Tokens.heading(18)).foregroundStyle(Tokens.ink).accessibilityAddTraits(.isHeader)
  }
}

/// A one line notice with an icon, for errors and states (text and icon as well as colour, 16.A15).
struct Notice: View {
  var text: String
  var error = false
  var body: some View {
    Label(text, systemImage: error ? "exclamationmark.circle" : "info.circle")
      .font(.callout)
      .foregroundStyle(error ? Tokens.pinRed : Tokens.ink)
      .frame(maxWidth: .infinity, alignment: .leading)
  }
}
