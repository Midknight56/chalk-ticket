import SwiftUI

@main
struct ChalkTicketApp: App {
  @State private var app = AppModel()
  @Environment(\.scenePhase) private var phase

  var body: some Scene {
    WindowGroup {
      RootView()
        .environment(app)
        .tint(Tokens.ink)
        .preferredColorScheme(.light)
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
        TabView(selection: $tab) {
          QueueScreen(showGate: { showGate = true })
            .tabItem { Label("Queue", systemImage: Tokens.Icon.queueTab) }.tag(Tab.queue)
          PricesScreen(showGate: { showGate = true })
            .tabItem { Label("Prices", systemImage: Tokens.Icon.pricesTab) }.tag(Tab.prices)
          MoreScreen(showGate: { showGate = true })
            .tabItem { Label("More", systemImage: Tokens.Icon.moreTab) }.tag(Tab.more)
        }
      } else {
        FirstRunScreen(onStart: { showGate = true })
      }
    }
    .background(Tokens.paper)
    .sheet(isPresented: $showGate) { ModelGateScreen() }
    .sheet(item: Binding(get: { app.read.ask ?? app.copy.ask }, set: { if $0 == nil { (app.read.ask ?? app.copy.ask)?.answer(.notNow) } })) { ask in
      WhatGoesUpSheet(ask: ask).interactiveDismissDisabled()
    }
    .onAppear(perform: applyLaunchArguments)
  }

  /// Screen tests open a screen directly: `-screen S0` and so on.
  private func applyLaunchArguments() {
    switch Launch.screen {
    case "S0": showGate = true
    case "S13", "S13e": tab = .prices
    case "More", "S12", "S15", "S16", "S19": tab = .more
    default: break
    }
  }
}
