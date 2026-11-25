import AuthenticationServices
import ChalkLogic
import SwiftUI
import UniformTypeIdentifiers

/// The More tab: History, Ledger, Settings, About.
struct MoreScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var path = NavigationPath()

  enum Page: Hashable { case history, ledger, settings, about, customers, sent, olderShops }

  var body: some View {
    NavigationStack(path: $path) {
      VStack(spacing: Tokens.Space.none) {
        List {
          FlowHeaderRow()
          NavigationLink(T("s12.title"), value: Page.history)
          NavigationLink(T("s14.title"), value: Page.ledger)
          NavigationLink(T("s15.title"), value: Page.settings)
          NavigationLink(T("s16.title"), value: Page.about)
          // The policy page the web build makes from PRIVACY.md, opened in the browser (as Android).
          if let url = Privacy.url { Link(T("more.privacy"), destination: url) }
          Button(T("s0.title")) { showGate() }
        }
        .scrollContentBackground(.hidden)
      }
      .tabHeader(T("more.title"), showGate: showGate)
      .background(Tokens.paper)
      .toolbar(.hidden, for: .navigationBar)
      .navigationDestination(for: Page.self) { page in
        switch page {
        case .history: HistoryScreen()
        case .ledger: LedgerScreen()
        case .settings: SettingsScreen(showGate: showGate)
        case .about: AboutScreen()
        case .customers: CustomersScreen()
        case .sent: LastSentScreen()
        case .olderShops: OlderShopsScreen()
        }
      }
      .workRoutes($path, showGate: showGate)
    }
    .onAppear {
      guard path.isEmpty else { return }
      switch Launch.screen {
      case "S12": path.append(Page.history)
      case "S14": path.append(Page.ledger)
      case "S15": path.append(Page.settings)
      case "S16": path.append(Page.about)
      case "S19": path.append(Page.settings); path.append(Page.customers)
      case "S17": path.append(Page.settings); path.append(Page.sent)
      default: break
      }
    }
  }
}

/// S15. Shop choices, models, and the data kept on this device.
struct SettingsScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var askDelete = false
  @State private var typing = false
  @State private var typed = ""
  @State private var deleteFailed = false
  @State private var includeCustomers = false
  @State private var askCustomers = false
  @State private var exporting: BackupFile?
  @State private var importing = false
  @State private var opened: (data: Data, result: BackupOpen)?
  @State private var message: String?
  @State private var askClear = false
  @State private var askSignOut = false
  @State private var appleNonce = ""

  var body: some View {
    if let shop = app.shop {
      Form {
        Section {
          // The name wraps at the largest text sizes so no part of it is cut off. Return ends the entry, not a line.
          TextField(T("s15.shopName"), text: binding(shop, \.shopName, limit: 60), prompt: Text(T("s15.shopName")).foregroundStyle(Tokens.inkSoft), axis: .vertical)
            .lineLimit(1...4)
            .accessibilityLabel(T("s15.shopName"))
            .submitLabel(.done)
            .onChange(of: app.shop?.shopName) { _, new in
              guard let new, new.contains("\n"), var next = app.shop else { return }
              next.shopName = new.replacingOccurrences(of: "\n", with: "")
              app.saveShop(next)
              UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            }
          Picker(T("s15.unit"), selection: binding(shop, \.unit)) { Text("cm").tag("cm"); Text("in").tag("in") }
          Picker(T("s15.currency"), selection: binding(shop, \.currency)) {
            ForEach(FirstRunScreen.currencies, id: \.self) { Text($0).tag($0) }
          }
          NudgeRow(title: T("s15.tax"), value: binding(shop, \.taxPct), range: 0...30, step: 0.5)
          NudgeRow(title: T("s15.rushPct"), value: binding(shop, \.rushPct), range: 0...100, step: 5)
        } header: { header(T("s15.shop")) }
        Section {
          HStack {
            Text(app.gateSentence).font(Tokens.text(.subheadline))
            Spacer()
            Button(T("s15.open"), action: showGate)
          }
          Toggle(T("s15.deviceOnly"), isOn: binding(shop, \.deviceOnly))
          Toggle(T("s15.secondReader"), isOn: binding(shop, \.secondReader))
          LabeledContent(T("s15.cloudModels"), value: app.config.modelList("model_step_down").joined(separator: ", "))
          LabeledContent(T("s15.cloudSteps"), value: shop.deviceOnly || !app.config.isCloudOn ? T("chip.model.deviceOnly") : T("s15.cloudOn"))
        } header: { header(T("s15.models")) }
        Section {
          Text(T("s15.whatGoesUp.text")).font(Tokens.text(.subheadline))
          NavigationLink(T("s15.showLast"), value: MoreScreen.Page.sent)
        } header: { header(T("s15.whatGoesUp")) }
        accountSection
        Section {
          NavigationLink(T("s15.customers"), value: MoreScreen.Page.customers)
          NavigationLink(T("s15.olderShops"), value: MoreScreen.Page.olderShops).accessibilityIdentifier("s15:olderShops")
          Toggle(T("s15.backupCustomers"), isOn: $includeCustomers)
          // 16.A7 (spec line 3443): a file with customers says so, and is saved only after a yes.
          if includeCustomers { customersWarning }
          Button(T("s15.backup")) {
            if includeCustomers { askCustomers = true } else { exportBackup() }
          }
          .accessibilityIdentifier("backup-save")
          Button(T("s15.openBackup")) { importing = true }.accessibilityIdentifier("backup-open")
          if let opened { openedRow(opened.data, opened.result) }
          if let message { Notice(text: message).accessibilityIdentifier("data-message") }
          Button(T("s15.clear"), role: .destructive) { askClear = true }.accessibilityIdentifier("clear-device")
          Toggle(T("s15.shareUsage"), isOn: binding(shop, \.shareUsage))
          // Off with no signal, as Android (CH-IOS-GAPS 2.8).
          Button(T("s15.delete"), role: .destructive) { askDelete = true }
            .accessibilityIdentifier("delete-my-data")
            .disabled(!app.signal.isOnline)
          if deleteFailed {
            Notice(text: T("s15.deleteNotDone"), error: true)
            // The retry skips the saved steps (CH-IOS-GAPS 2.9).
            Button(T("common.tryAgain")) { Task { deleteFailed = !(await app.deleteMyData()) } }
              .disabled(!app.signal.isOnline)
              .accessibilityIdentifier("delete-retry")
          }
        } header: { header(T("s15.data")) }
        Section { NavigationLink(T("s15.about"), value: MoreScreen.Page.about) }
      }
      .tint(Tokens.leaf)
      .scrollContentBackground(.hidden)
      .background(Tokens.paper)
      .navigationTitle(T("s15.title"))
      .alert(T("s15.deleteAsk1"), isPresented: $askDelete) {
        Button(T("common.cancel"), role: .cancel) {}
        Button(T("s15.delete"), role: .destructive) {
          typed = ""
          typing = true
        }
      }
      .sheet(isPresented: $typing) { deleteSheet }
      .alert(T("s15.backupCustomersWarn"), isPresented: $askCustomers) {
        Button(T("common.cancel"), role: .cancel) {}
        Button(T("common.save")) { exportBackup() }
      }
      .alert(app.clearAsk ? T("s15.clearAsk") : T("s15.clear") + "?", isPresented: $askClear) {
        Button(T("common.cancel"), role: .cancel) {}
        Button(T("s15.clear"), role: .destructive) { app.clearDevice() }
      }
      .fileExporter(isPresented: Binding(get: { exporting != nil }, set: { if !$0 { exporting = nil } }), document: exporting,
                    contentType: .json, defaultFilename: "chalk-ticket-backup.json") { result in
        let ok = app.saveBackup(includeCustomers: includeCustomers) { _ in _ = try result.get() }
        message = T(ok ? "s15.backupSaved" : "s15.backupFailed")
        exporting = nil
      }
      .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
        guard case let .success(url) = result else { return }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let data = (try? Data(contentsOf: url)) ?? Data()
        message = nil
        opened = (data, app.openBackup(data))
      }
    }
  }

  private var customersWarning: some View {
    Notice(text: T("s15.backupCustomersWarn"), error: true).accessibilityIdentifier("backup-customers-warn")
  }

  private func exportBackup() {
    exporting = app.backupData(includeCustomers: includeCustomers).map(BackupFile.init)
    if exporting == nil { message = T("s15.backupFailed") }
  }

  /// The opened file: its summary and Merge, or why it cannot be used.
  @ViewBuilder
  private func openedRow(_ data: Data, _ result: BackupOpen) -> some View {
    switch result {
    case .tooBig, .notOurs: Notice(text: T(result.refusalKey ?? ""), error: true).accessibilityIdentifier("backup-refused")
    case let .ready(p):
      VStack(alignment: .leading, spacing: Tokens.Space.m) {
        Text(T("s15.backupSummary", ["n": "\(p.tickets)", "newer": "\(p.newerHere)"]))
        Button(T("s15.merge")) {
          if let c = app.mergeBackup(data) {
            message = T("s15.backupCounts", ["added": "\(c.added)", "same": "\(c.same)", "conflict": "\(c.conflict)", "invalid": "\(c.invalid)"])
          } else {
            message = T("s15.backupMismatch")
          }
          opened = nil
        }
        .buttonStyle(StitchButtonStyle())
        .accessibilityIdentifier("backup-merge")
      }
    }
  }

  /// The second confirm, the same as the web: the word DELETE typed.
  private var deleteSheet: some View {
    NavigationStack {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        TextField(T("s15.deleteAsk2"), text: $typed)
          .textInputAutocapitalization(.characters)
          .autocorrectionDisabled()
          .padding(Tokens.Space.m)
          .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
          .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
          .accessibilityIdentifier("delete-typed")
        HStack(spacing: Tokens.gap) {
          Button(T("common.cancel")) { typing = false }.buttonStyle(StitchButtonStyle(filled: false))
          Button(T("s15.delete")) {
            typing = false
            Task { deleteFailed = !(await app.deleteMyData()) }
          }
          .buttonStyle(StitchButtonStyle())
          .disabled(typed != "DELETE")
          .accessibilityIdentifier("delete-confirm")
        }
        Spacer()
      }
      .padding(Tokens.edge)
      .background(Tokens.paper)
      .navigationTitle(T("s15.deleteAsk2"))
      .navigationBarTitleDisplayMode(.inline)
    }
    .presentationDetents([.medium])
  }

  /// S15 Account (spec C 16.A8, 16.A13, line 273; Android ScreensMore.kt): Link this shop with Google, or Sign in with
  /// Apple on iPhone, Use an existing shop, the "This account has a shop" choice, and Sign out.
  @ViewBuilder private var accountSection: some View {
    let flow = app.link
    let online = app.signal.isOnline
    let busy = flow.view == .busy
    Section {
      if let e = app.linkedEmail, let at = e.firstIndex(of: "@") {
        Text("\(e.prefix(1))…\(e[at...])").accessibilityIdentifier("s15:linked")
      }
      if app.linkedEmail == nil && app.linker != nil {
        Button(online ? T("s15.link") : T("common.needsSignal")) { Task { await flow.link() } }
          .disabled(!online || busy).accessibilityIdentifier("s15:link")
        Button(T("s15.useExisting")) { Task { await flow.useExisting() } }.disabled(!online || busy)
        // Said once: the open question says the same under Open it.
        if !flow.view.isQuestion { Text(T("s15.useExistingNote")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft) }
        SignInWithAppleButton(.signIn) { request in
          appleNonce = AppleNonce.make()
          request.requestedScopes = []
          request.nonce = AppleNonce.sha256(appleNonce)
        } onCompletion: { result in
          let answer = AppleAnswer.from(result, nonce: appleNonce)
          Task { await flow.linkApple(answer) }
        }
        .signInWithAppleButtonStyle(.black)
        .frame(height: 44)
        .disabled(!online || busy)
        .accessibilityIdentifier("s15:apple")
      }
      switch flow.view {
      case .failed: Notice(text: T("s15.linkFailed"), error: true).accessibilityIdentifier("link:failed")
      case .cancelled: Notice(text: T("s15.linkCancelled"), error: true).accessibilityIdentifier("link:cancelled")
      case .openFailed: Notice(text: T("s21.openFailed"), error: true).accessibilityIdentifier("link:openFailed")
      case .inUse:
        Text(T("s21.hasShop"))
        Button(T("s21.openIt")) { Task { await flow.openIt() } }.disabled(!online).accessibilityIdentifier("link:openIt")
        Text(T("s21.openItNote")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
        Button(T("s21.move")) { flow.move() }.accessibilityIdentifier("link:move")
        Text(T("s21.moveNote")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
      case let .movePreview(n):
        Text(T("s21.movePreview", ["n": "\(n)"]))
        Button(T("s21.move")) { Task { await flow.confirmMove() } }.disabled(!online).accessibilityIdentifier("link:confirmMove")
        Button(T("common.cancel")) { flow.keep() }
      case .done: Text(T("common.done")).accessibilityIdentifier("link:done")
      case .idle, .busy: EmptyView()
      }
      if app.signedIn {
        Button(T("s15.signOut")) {
          if app.signOutAsks { askSignOut = true } else { Task { await app.signOut() } }
        }
        .accessibilityIdentifier("s15:signOut")
      }
    } header: { header(T("s15.account")) }
    .alert(T("s15.signOutAsk"), isPresented: $askSignOut) {
      Button(T("s15.keepAndSignOut")) { Task { await app.signOut() } }
      Button(T("s15.stay"), role: .cancel) {}
    }
  }

  private func header(_ text: String) -> some View {
    Text(text).font(Tokens.text(.subheadline, .semibold)).foregroundStyle(Tokens.ink)
  }

  private func binding<V>(_ shop: Shop, _ key: WritableKeyPath<Shop, V>) -> Binding<V> {
    Binding(get: { app.shop?[keyPath: key] ?? shop[keyPath: key] }, set: { value in
      guard var next = app.shop else { return }
      next[keyPath: key] = value
      app.saveShop(next)
    })
  }

  private func binding(_ shop: Shop, _ key: WritableKeyPath<Shop, String>, limit: Int) -> Binding<String> {
    Binding(get: { app.shop?[keyPath: key] ?? "" }, set: { value in
      guard var next = app.shop else { return }
      next[keyPath: key] = String(value.prefix(limit))
      app.saveShop(next)
    })
  }
}

/// S16. Honest notes, in plain words.
struct AboutScreen: View {
  @Environment(AppModel.self) private var app
  private var version: String {
    let info = Bundle.main.infoDictionary
    return "\(info?["CFBundleShortVersionString"] as? String ?? "") (\(info?["CFBundleVersion"] as? String ?? ""))"
  }

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        Text(T("app.name")).font(Tokens.heading()).foregroundStyle(Tokens.ink)
        Text(T("s16.version", ["v": version])).monospacedDigit()
        Text(T("app.maker"))
        ForEach(["s16.model", "s16.code", "s16.you", "s16.appCheck", "s16.data", "s16.terms"], id: \.self) { Text(T($0)) }
        SectionTitle(text: T("s16.usage"))
        VStack(alignment: .leading, spacing: Tokens.Space.xs) {
          ForEach(app.usage.names, id: \.self) { Text($0).font(Tokens.small.monospaced()) }
        }
        .accessibilityIdentifier("usage-names")
        SectionTitle(text: T("s16.licences"))
        Text(T("s16.noLicences"))
        if let code = Privacy.codeURL { Link(T("s16.codeLink"), destination: code).tint(Tokens.leaf) }
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s16.title"))
  }
}

/// S19. The names and numbers kept on this device.
struct CustomersScreen: View {
  @Environment(AppModel.self) private var app
  @State private var editing: Customer?
  @State private var removing: Customer?
  @State private var removeAll = false

  var body: some View {
    List {
      Section {
        Text(T("s19.intro"))
      }
      if app.customers.isEmpty {
        Text(T("s19.empty"))
      }
      ForEach(app.customers) { c in
        Button { editing = c } label: {
          VStack(alignment: .leading) {
            Text(c.name).foregroundStyle(Tokens.ink)
            Text([c.phone, T("s19.tickets", ["n": "\(app.ticketCount(for: c))"])].compactMap { $0 }.joined(separator: " · "))
              .font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
          }
          .frame(minHeight: Tokens.touch, alignment: .leading)
        }
        .swipeActions { Button(T("common.remove"), role: .destructive) { removing = c } }
        .contextMenu { Button(T("common.remove"), role: .destructive) { removing = c } }
      }
      if !app.customers.isEmpty {
        Button(T("s19.removeAll"), role: .destructive) { removeAll = true }
      }
    }
    .scrollContentBackground(.hidden)
    .background(Tokens.paper)
    .navigationTitle(T("s19.title"))
    .sheet(item: $editing) { c in CustomerEditSheet(customer: c) }
    .confirmationDialog("\(T("common.remove")) \(removing?.name ?? "")?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                        titleVisibility: .visible) {
      Button(T("common.yes"), role: .destructive) { if let c = removing { app.removeCustomer(c) }; removing = nil }
      Button(T("common.no"), role: .cancel) { removing = nil }
    }
    .confirmationDialog("\(T("s19.removeAll"))?", isPresented: $removeAll, titleVisibility: .visible) {
      Button(T("common.yes"), role: .destructive) { app.removeAllCustomers() }
      Button(T("common.no"), role: .cancel) {}
    }
  }
}

struct CustomerEditSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  @State var customer: Customer

  var body: some View {
    NavigationStack {
      Form {
        TextField(T("s3.customer.name"), text: $customer.name, prompt: Text(T("s3.customer.name")).foregroundStyle(Tokens.inkSoft))
        TextField(T("s3.customer.phone"), text: Binding(get: { customer.phone ?? "" }, set: { customer.phone = $0.isEmpty ? nil : $0 }), prompt: Text(T("s3.customer.phone")).foregroundStyle(Tokens.inkSoft))
          .keyboardType(.phonePad)
        TextField(T("s3.customer.email"), text: Binding(get: { customer.email ?? "" }, set: { customer.email = $0.isEmpty ? nil : $0 }), prompt: Text(T("s3.customer.email")).foregroundStyle(Tokens.inkSoft))
          .keyboardType(.emailAddress).textInputAutocapitalization(.never)
      }
      .navigationTitle(T("s4.menu.customer"))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) { Button(T("common.cancel")) { dismiss() } }
        ToolbarItem(placement: .confirmationAction) { Button(T("common.save")) { if app.saveCustomer(customer) { dismiss() } } }
      }
    }
  }
}
