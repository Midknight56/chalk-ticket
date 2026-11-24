import SwiftUI

@main
struct ChalkTicketApp: App {
  @State private var app = AppModel()
  @Environment(\.scenePhase) private var phase

  init() {
    Fonts.register()
    Self.styleBars()
  }

  /// The system bar in the board's type: Hanken words, the Material back arrow, paper fill. Work screens draw their own
  /// title under it (taskHeader).
  private static func styleBars() {
    let ink = Self.dynamic(Tokens.Palette.light.ink, Tokens.Palette.dark.ink)
    let paper = Self.dynamic(Tokens.Palette.light.paper, Tokens.Palette.dark.paper)
    let bar = UINavigationBarAppearance()
    bar.configureWithOpaqueBackground()
    bar.backgroundColor = paper
    bar.shadowColor = .clear
    let metrics = UIFontMetrics(forTextStyle: .largeTitle)
    let large = UIFont(name: "ZillaSlab-SemiBold", size: 30).map { metrics.scaledFont(for: $0) } ?? .preferredFont(forTextStyle: .largeTitle)
    bar.largeTitleTextAttributes = [.font: large, .foregroundColor: ink]
    bar.titleTextAttributes = [.font: UIFontMetrics(forTextStyle: .headline).scaledFont(for: Fonts.hanken(17, weight: 600)),
                               .foregroundColor: ink]
    let back = Sym.image(Tokens.Icon.back, size: 24)
    bar.setBackIndicatorImage(back, transitionMaskImage: back)
    UINavigationBar.appearance().standardAppearance = bar
    UINavigationBar.appearance().scrollEdgeAppearance = bar
    UINavigationBar.appearance().compactAppearance = bar
    UINavigationBar.appearance().tintColor = ink
  }

  nonisolated private static func dynamic(_ light: UInt32, _ dark: UInt32) -> UIColor {
    let l = UIColor(rgb: light), d = UIColor(rgb: dark)
    return UIColor { @Sendable trait in trait.userInterfaceStyle == .dark ? d : l }
  }

  var body: some Scene {
    WindowGroup {
      RootView()
        .environment(app)
        .tint(Tokens.ink)
        .onOpenURL { GoogleSignInReturn.handle($0) }
    }
    // The usage counts go up when the app goes to the background, as the web does when the page is hidden.
    .onChange(of: phase) { _, now in if now == .background { Task { await app.usage.flush() } } }
  }
}

/// S1 once per install, then the three tabs: Queue, Prices, More.
struct RootView: View {
  @Environment(AppModel.self) private var app
  @State private var showGate = false
  @State private var tab = Tab.queue

  enum Tab: Hashable { case queue, prices, more }

  var body: some View {
    Group {
      if app.storeUnreadable {
        // A damaged or locked file: say so and save nothing until it reads (never start empty over it).
        VStack(alignment: .leading, spacing: Tokens.gap) {
          Notice(text: T("err.load"), error: true)
          Button(T("common.tryAgain")) { app.retryLoad() }.buttonStyle(StitchButtonStyle()).accessibilityIdentifier("store-retry")
        }
        .padding(Tokens.edge)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
      } else if app.firstRunDone {
        VStack(spacing: Tokens.Space.none) {
          saveBands
          tabs
        }
      } else {
        FirstRunScreen(onStart: { showGate = true })
      }
    }
    .background(Tokens.paper)
    .sheet(isPresented: $showGate) { ModelGateScreen() }
    .sheet(item: Binding(get: { app.asks.current }, set: { if $0 == nil { app.asks.current?.answer(.notNow) } })) { ask in
      WhatGoesUpSheet(ask: ask).interactiveDismissDisabled()
    }
    .onAppear(perform: applyLaunchArguments)
  }

  /// Above every screen: a full device (16.A15) with Save a backup file, a busy account (spec C line 4053) with the
  /// same button, and a failed save until a save works.
  @ViewBuilder private var saveBands: some View {
    if app.storageFull {
      VStack(alignment: .leading, spacing: Tokens.Space.tight) {
        Notice(text: T("err.storage"), error: true)
        Button(T("s15.backup")) { tab = .more }.buttonStyle(StitchButtonStyle(filled: false))
      }
      .padding(.horizontal, Tokens.edge)
      .accessibilityIdentifier("storage-full")
    }
    if app.syncBusy {
      // Spec C line 4053: the account is busy; the work waits on this device and can still be saved as a file.
      VStack(alignment: .leading, spacing: Tokens.Space.tight) {
        Notice(text: T("err.serviceQuota"), error: true)
        Button(T("s15.backup")) { tab = .more }.buttonStyle(StitchButtonStyle(filled: false))
      }
      .padding(.horizontal, Tokens.edge)
      .accessibilityIdentifier("sync-busy")
    }
    if app.saveError != nil {
      Notice(text: T("err.notSaved"), error: true).padding(.horizontal, Tokens.edge).accessibilityIdentifier("save-failed")
    }
  }

  private var tabs: some View {
    TabView(selection: $tab) {
      Narrow { QueueScreen(showGate: { showGate = true }) }
        .tabItem { tabLabel("Queue", Tokens.Icon.queueTab, .queue) }.tag(Tab.queue)
      Narrow { PricesScreen(showGate: { showGate = true }) }
        .tabItem { tabLabel("Prices", Tokens.Icon.pricesTab, .prices) }.tag(Tab.prices)
      Narrow { MoreScreen(showGate: { showGate = true }) }
        .tabItem { tabLabel("More", Tokens.Icon.moreTab, .more) }.tag(Tab.more)
    }
    .environment(\.openGate) { showGate = true }
  }

  /// A tab's words and icon; the open tab shows the filled cut.
  private func tabLabel(_ title: String, _ icon: String, _ which: Tab) -> some View {
    Label { Text(title) } icon: { Image(uiImage: Sym.image(icon, filled: tab == which)) }
  }

  /// Screen tests open a screen directly: `-screen S0` and so on.
  private func applyLaunchArguments() {
    switch Launch.screen {
    case "S0": showGate = true
    case "S13", "S13e", "S13p": tab = .prices
    case "More", "S12", "S14", "S15", "S16", "S17", "S19": tab = .more
    default: break
    }
  }
}

/// A debug run can make the app 320 points wide (`-width 320`), the smallest phone layout, to check the fit.
struct Narrow<Content: View>: View {
  @ViewBuilder var content: Content

  var body: some View {
    #if DEBUG
    if let w = Launch.value("-width").flatMap({ Double($0) }) {
      content.frame(width: w).frame(maxWidth: .infinity).background(Color.gray)
    } else { content }
    #else
    content
    #endif
  }
}
