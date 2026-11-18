import ChalkLogic
import SwiftUI

/// The More tab: History, Ledger, Settings, About.
struct MoreScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var path = NavigationPath()

  enum Page: Hashable { case history, ledger, settings, about, customers }

  var body: some View {
    NavigationStack(path: $path) {
      VStack(spacing: Tokens.Space.none) {
        TopBar(title: T("more.title"), showGate: showGate)
        List {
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
      .background(Tokens.paper)
      .toolbar(.hidden, for: .navigationBar)
      .navigationDestination(for: Page.self) { page in
        switch page {
        case .history: HistoryScreen()
        case .ledger: LedgerScreen()
        case .settings: SettingsScreen(showGate: showGate)
        case .about: AboutScreen()
        case .customers: CustomersScreen()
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

  var body: some View {
    if let shop = app.shop {
      Form {
        Section {
          TextField(T("s15.shopName"), text: binding(shop, \.shopName, limit: 60), prompt: Text(T("s15.shopName")).foregroundStyle(Tokens.inkSoft))
          Picker(T("s15.unit"), selection: binding(shop, \.unit)) { Text("cm").tag("cm"); Text("in").tag("in") }
          Picker(T("s15.currency"), selection: binding(shop, \.currency)) {
            ForEach(FirstRunScreen.currencies, id: \.self) { Text($0).tag($0) }
          }
          Stepper("\(T("s15.tax")) \(shop.taxPct.formatted())", value: binding(shop, \.taxPct), in: 0...30, step: 0.5)
          Stepper("\(T("s15.rushPct")) \(shop.rushPct.formatted())", value: binding(shop, \.rushPct), in: 0...100, step: 5)
          Toggle(T("s15.printName"), isOn: binding(shop, \.printName))
        } header: { header(T("s15.shop")) }
        Section {
          HStack {
            Text(app.gateSentence).font(.subheadline)
            Spacer()
            Button(T("s15.open"), action: showGate)
          }
          Toggle(T("s15.deviceOnly"), isOn: binding(shop, \.deviceOnly))
          Toggle(T("s15.secondReader"), isOn: binding(shop, \.secondReader))
        } header: { header(T("s15.models")) }
        Section {
          NavigationLink(T("s15.customers"), value: MoreScreen.Page.customers)
          Toggle(T("s15.shareUsage"), isOn: binding(shop, \.shareUsage))
          Button(T("s15.delete"), role: .destructive) { askDelete = true }
            .accessibilityIdentifier("delete-my-data")
          if deleteFailed { Notice(text: T("s15.deleteNotDone"), error: true) }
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

  private func header(_ text: String) -> some View {
    Text(text).font(.subheadline.weight(.semibold)).foregroundStyle(Tokens.ink)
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
              .font(.footnote).foregroundStyle(Tokens.inkSoft)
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
