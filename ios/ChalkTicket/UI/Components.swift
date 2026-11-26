import SwiftUI

/// What a stitch button looks like on or off, as plain values so a test can read them. The shared rule: a control that
/// is off is not faded; it has a dashed outline, the raised (card) fill and the quiet words.
struct ButtonLook: Equatable {
  /// The outline's dash lengths; empty is a solid line.
  var dash: [CGFloat]
  /// Whether the whole button is faded (an off control never is).
  var faded: Bool
  /// Whether the stitched tape fill and its inner stitch show.
  var tape: Bool

  static let offDash: [CGFloat] = [6, 4]

  static func look(filled: Bool, enabled: Bool) -> ButtonLook {
    enabled ? ButtonLook(dash: [], faded: false, tape: filled) : ButtonLook(dash: offDash, faded: false, tape: false)
  }
}

/// The board's two buttons. `filled`: the one stitched tape button a screen has (52 high, 2 pt ink edge, tape fill,
/// dark words, a dashed stitch 6 pt inside). Else outlined: 44 high, 2 pt ink edge, no fill.
struct StitchButtonStyle: ButtonStyle {
  var filled = true
  @Environment(\.isEnabled) private var enabled

  func makeBody(configuration: Configuration) -> some View {
    let look = ButtonLook.look(filled: filled, enabled: enabled)
    let shape = RoundedRectangle(cornerRadius: Tokens.corner)
    let fill: Color = !enabled ? Tokens.card
      : filled ? (configuration.isPressed ? Tokens.tapePressed : Tokens.tape)
      : (configuration.isPressed ? Tokens.lineSoft : .clear)
    let words: Color = !enabled ? Tokens.inkSoft : (filled ? Tokens.onTape : Tokens.ink)
    let edge: Color = enabled ? Tokens.ink : Tokens.inkSoft
    configuration.label
      .font(Tokens.text(.body, .semibold))
      .foregroundStyle(words)
      .multilineTextAlignment(.center)
      .padding(.horizontal, Tokens.edge)
      .padding(.vertical, Tokens.pad)
      .frame(minHeight: filled ? Tokens.Size.stitchButton : Tokens.touch)
      .frame(maxWidth: .infinity)
      .background(shape.fill(fill))
      .overlay(shape.strokeBorder(edge, style: StrokeStyle(lineWidth: Tokens.Stroke.bold, dash: look.dash)))
      .overlay {
        if look.tape {
          RoundedRectangle(cornerRadius: Tokens.corner - Tokens.Space.s)
            .stroke(Tokens.onTape, style: StrokeStyle(lineWidth: Tokens.Stroke.mid, dash: [6, 4]))
            .padding(Tokens.Space.s)
        }
      }
      .contentShape(shape)
  }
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

/// Opens the model screen (S0); set once on the tabs, read by the model chip on every screen.
extension EnvironmentValues {
  @Entry var openGate: () -> Void = {}
}

/// The top bar on a tab's first screen, in the board's order: the name, a row of quiet status chips, then the ruler.
struct TopBar: View {
  var title: String
  var showGate: () -> Void

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.none) {
      Text(title).font(Tokens.heading()).foregroundStyle(Tokens.ink)
        .padding(.horizontal, Tokens.edge).padding(.top, Tokens.Space.m)
        .accessibilityAddTraits(.isHeader)
      StatusChips().padding(.horizontal, Tokens.edge)
      RulerStrip()
    }
    .modifier(WindowControlClearance(existingTopPadding: Tokens.Space.m))
    .background(Tokens.paper)
    .background(SwipeBack())
    .environment(\.openGate, showGate)
  }
}

/// "← Back": the arrow and the word, for the top row of a work screen (the kit's Back).
struct BackButton: View {
  var action: () -> Void

  var body: some View {
    Button(action: action) {
      IconLabel(T("common.back"), icon: Tokens.Icon.back)
        .font(Tokens.text(.callout, .semibold))
        .foregroundStyle(Tokens.ink)
        .frame(minHeight: Tokens.touch, alignment: .leading)
        .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityLabel(T("common.back"))
    .accessibilityIdentifier("back")
  }
}

/// A pushed work screen's header: Back, the name in Zilla Slab with any screen action beside it,
/// the status chips and the ruler.
struct TaskStrip<Trailing: View>: View {
  var title: String
  var back: () -> Void
  @ViewBuilder var trailing: () -> Trailing

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.none) {
      BackButton(action: back)
        .padding(.horizontal, Tokens.edge)
      HStack(spacing: Tokens.gap) {
        Text(title).font(Tokens.heading()).foregroundStyle(Tokens.ink)
          .frame(maxWidth: .infinity, alignment: .leading)
          .accessibilityAddTraits(.isHeader)
        trailing()
      }
      .padding(.horizontal, Tokens.edge)
      StatusChips().padding(.horizontal, Tokens.edge)
      RulerStrip()
    }
    .frame(maxWidth: .infinity, alignment: .leading)
    .modifier(WindowControlClearance(existingTopPadding: Tokens.Space.none))
    .background(Tokens.paper)
  }
}

/// Reserves space above a header strip when the system extends the leading corner for window controls (an iPad
/// window). The strips are pinned above the page, so the space does not change as the page scrolls.
struct WindowControlClearance: ViewModifier {
  /// The strip's own space above its first row.
  var existingTopPadding: CGFloat
  @State private var topInset: CGFloat = 0
  // Only an iPad draws window controls. On an iPhone 17 at the largest text the corner insets also came out uneven and
  // padded the tab bar's name about 280 points down, so the device is checked first (its model is "iPad" even while
  // the app runs with the phone idiom).
  private static let mayMove = !ProcessInfo.processInfo.isiOSAppOnMac && UIDevice.current.model.hasPrefix("iPad")

  func body(content: Content) -> some View {
    if Self.mayMove { cleared(content) } else { content }
  }

  private func cleared(_ content: Content) -> some View {
    // Back fills its 44 pt touch row, so its tap area starts at the row's top: no allowance below the corner region.
    let cornerBottomAllowance: CGFloat = 0
    return content
      .padding(.top, topInset)
      .onGeometryChange(for: CGFloat.self) { geometry in
        let corners = geometry.containerCornerInsets
        // The controls extend the leading corner beyond the opposite corner's radius.
        guard corners.topLeading.width > corners.topTrailing.width else { return 0 }
        let rowTop = geometry.frame(in: .global).minY + existingTopPadding
        return max(0, corners.topLeading.height - cornerBottomAllowance - rowTop)
      } action: { topInset = $0 }
  }
}

/// Keeps edge swipe back available when the system navigation bar is hidden.
struct SwipeBack: UIViewControllerRepresentable {
  /// A screen that asks before it leaves (the note) turns the swipe off, so the question is never skipped.
  var allowed = true
  @Environment(\.dismiss) private var dismiss

  func makeUIViewController(context: Context) -> Probe { Probe() }
  func updateUIViewController(_ controller: Probe, context: Context) {
    controller.allowed = allowed
    controller.dismiss = dismiss
  }

  final class Probe: UIViewController, UIGestureRecognizerDelegate {
    var allowed = true
    var dismiss: DismissAction?

    // The system edge swipe can miss an inset iPad window. Track the pan in the window's coordinates.
    private static let usesWindowEdge = UIDevice.current.model.hasPrefix("iPad")
    private lazy var windowSwipe: UIPanGestureRecognizer = {
      let gesture = UIPanGestureRecognizer(target: self, action: #selector(finishWindowSwipe(_:)))
      gesture.maximumNumberOfTouches = 1
      gesture.delegate = self
      return gesture
    }()

    override func didMove(toParent parent: UIViewController?) {
      super.didMove(toParent: parent)
      if Self.usesWindowEdge {
        if parent == nil { detachWindowSwipe() }
      } else {
        attachSystemSwipe()
      }
    }

    override func viewDidAppear(_ animated: Bool) {
      super.viewDidAppear(animated)
      if Self.usesWindowEdge {
        navigationController?.view.addGestureRecognizer(windowSwipe)
      } else {
        attachSystemSwipe()
      }
    }

    override func viewDidDisappear(_ animated: Bool) {
      super.viewDidDisappear(animated)
      if Self.usesWindowEdge { detachWindowSwipe() }
    }

    private func detachWindowSwipe() {
      windowSwipe.view?.removeGestureRecognizer(windowSwipe)
    }

    private func attachSystemSwipe() {
      guard let pop = navigationController?.interactivePopGestureRecognizer else { return }
      pop.delegate = self
      pop.isEnabled = true
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
      guard Self.usesWindowEdge else { return true }
      guard allowed, let window = gestureRecognizer.view?.window else { return false }
      let x = touch.location(in: window).x
      let edgeDistance = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
        ? window.bounds.maxX - x : x - window.bounds.minX
      return (0...44).contains(edgeDistance)
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
      guard allowed, (navigationController?.viewControllers.count ?? 0) > 1 else { return false }
      guard Self.usesWindowEdge else { return true }
      guard let pan = gestureRecognizer as? UIPanGestureRecognizer else { return false }
      let velocity = pan.velocity(in: pan.view)
      return backDistance(velocity.x, in: pan.view) > abs(velocity.y)
    }

    private func backDistance(_ x: CGFloat, in view: UIView?) -> CGFloat {
      view?.effectiveUserInterfaceLayoutDirection == .rightToLeft ? -x : x
    }

    @objc private func finishWindowSwipe(_ pan: UIPanGestureRecognizer) {
      guard allowed, pan.state == .ended,
            let navigationController, navigationController.viewControllers.count > 1,
            navigationController.transitionCoordinator == nil,
            backDistance(pan.translation(in: pan.view).x, in: pan.view) >= 64 else { return }
      dismiss?()
    }
  }
}

extension View {
  /// The board's work screen header. The system bar is hidden; Back is drawn here and the edge swipe still goes back.
  /// `back` defaults to leaving the screen; a screen that asks first passes its own.
  func taskHeader(_ title: String, back: (() -> Void)? = nil, swipeBack: Bool = true) -> some View {
    taskHeader(title, back: back, swipeBack: swipeBack) { EmptyView() }
  }

  func taskHeader<Trailing: View>(_ title: String, back: (() -> Void)? = nil, swipeBack: Bool = true,
                                  @ViewBuilder trailing: @escaping () -> Trailing) -> some View {
    modifier(TaskHeader(title: title, back: back, swipeBack: swipeBack, trailing: trailing))
  }
}

private struct TaskHeader<Trailing: View>: ViewModifier {
  var title: String
  var back: (() -> Void)?
  var swipeBack: Bool
  @ViewBuilder var trailing: () -> Trailing
  @Environment(\.dismiss) private var dismiss

  func body(content: Content) -> some View {
    content
      .navigationTitle(title)
      .navigationBarBackButtonHidden(true)
      .toolbar(.hidden, for: .navigationBar)
      .background(SwipeBack(allowed: swipeBack))
      .safeAreaInset(edge: .top, spacing: Tokens.Space.none) {
        TaskStrip(title: title, back: back ?? { dismiss() }, trailing: trailing)
      }
  }
}

/// How many screens hide the tab bar right now (the ones with a pinned action bar).
@MainActor @Observable
final class Chrome {
  var pinned = 0
  var tabBarShows: Bool { pinned == 0 }
}

/// The tab bar, as the kit's: full width on paper with a 2 pt ink rule on top; icon over label; the open tab has the
/// filled icon and a tape tile. The tabs keep at least 52 points and stay readable at the largest text.
struct ChalkTabBar<Tab: Hashable & CaseIterable & Identifiable>: View where Tab.AllCases: RandomAccessCollection {
  @Binding var tab: Tab
  var name: (Tab) -> String
  var icon: (Tab) -> String
  var key: (Tab) -> String
  @ScaledMetric(relativeTo: .caption) private var height = Tokens.Size.tab

  var body: some View {
    HStack(spacing: Tokens.gap) {
      ForEach(Tab.allCases) { t in
        let selected = tab == t
        Button { tab = t } label: {
          VStack(spacing: Tokens.Space.xs) {
            SymbolIcon(icon(t), filled: selected)
            Text(name(t)).font(Tokens.text(.caption, selected ? .bold : .semibold)).lineLimit(1)
          }
          .foregroundStyle(selected ? Tokens.onTape : Tokens.inkSoft)
          .frame(maxWidth: .infinity, minHeight: min(max(height, Tokens.Size.tab), Tokens.Size.tab * 2))
          .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(selected ? Tokens.tape : .clear))
          .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name(t))
        .accessibilityIdentifier("tab.\(key(t))")
        .accessibilityAddTraits(selected ? .isSelected : [])
      }
    }
    .padding(.horizontal, Tokens.edge)
    .padding(.top, Tokens.Space.m)
    .padding(.bottom, Tokens.Space.s)
    // Like the system bar, the labels stop growing at the first accessibility size, so they are never cut.
    .dynamicTypeSize(...DynamicTypeSize.accessibility1)
    .background { Tokens.paper.ignoresSafeArea(.container, edges: .bottom) }
    .overlay(alignment: .top) { Tokens.ink.frame(height: Tokens.Stroke.bold) }
    .accessibilityElement(children: .contain)
    .accessibilityIdentifier("tab-bar")
  }
}

/// Tells the tab bar to hide while a screen with a pinned action bar is up.
private struct HidesTabBar: ViewModifier {
  @Environment(Chrome.self) private var chrome

  func body(content: Content) -> some View {
    content
      .onAppear { chrome.pinned += 1 }
      .onDisappear { chrome.pinned -= 1 }
  }
}

extension View {
  /// The board's pinned action bar: the screen's buttons on paper under a 2 pt ink rule, with no tab bar under it.
  func pinnedBar<Bar: View>(@ViewBuilder _ bar: () -> Bar) -> some View {
    modifier(HidesTabBar()).safeAreaInset(edge: .bottom, spacing: Tokens.Space.none) {
      VStack(alignment: .leading, spacing: Tokens.Space.m) { bar() }
        .padding(.horizontal, Tokens.edge)
        .padding(.vertical, Tokens.Space.l)
        .frame(maxWidth: .infinity)
        .background(Tokens.paper)
        .overlay(alignment: .top) { Tokens.ink.frame(height: Tokens.Stroke.bold) }
        // Contain keeps each button's own identifier; the bar's id names only the bar.
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("pinned-bar")
    }
  }
}

/// Two buttons side by side when both fit, else one above the other.
struct ButtonPair<A: View, B: View>: View {
  @ViewBuilder var first: A
  @ViewBuilder var second: B
  var body: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: Tokens.Space.l) { first; second }
      VStack(spacing: Tokens.Space.m) { first; second }
    }
  }
}

/// The sync chip and the model chip. One row when both fit; else each takes its own row.
struct StatusChips: View {
  @Environment(AppModel.self) private var app
  @Environment(\.openGate) private var openGate

  var body: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: Tokens.Space.s) {
        syncChip()
        modelChip()
        Spacer(minLength: 0)
      }
      // Narrow: each chip takes a row and its words wrap, so nothing runs past the screen edge.
      VStack(alignment: .leading, spacing: Tokens.Space.none) {
        syncChip(wraps: true)
        modelChip(wraps: true)
      }
    }
  }

  private func syncChip(wraps: Bool = false) -> some View {
    StatusChip(text: app.syncWords, tone: .quiet).fixedSize(horizontal: !wraps, vertical: true)
      .frame(minHeight: Tokens.touch)
  }

  private func modelChip(wraps: Bool = false) -> some View {
    let tone: StatusChip.Tone = switch app.gateState {
    case .ready: .device
    case .missing(.modelDownloading): .quiet
    case .missing, .checking, .checkFailed: app.shop?.deviceOnly == true ? .quiet : .cloud
    }
    return Button(action: openGate) {
      StatusChip(text: app.modelChipWords, tone: tone).fixedSize(horizontal: !wraps, vertical: true)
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
    IconLabel(text, icon: error ? Tokens.Icon.error : Tokens.Icon.info)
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
          SymbolIcon(Tokens.Icon.chevron)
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
