import ChalkLogic
import SwiftUI

/// The More tab: History, Ledger, Settings, About.
struct MoreScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var path: [Page] = []

  enum Page: Hashable { case settings, about, customers }

  var body: some View {
    NavigationStack(path: $path) {
      VStack(spacing: 0) {
        TopBar(title: "More", showGate: showGate)
        List {
          NavigationLink("Settings", value: Page.settings)
          NavigationLink("About", value: Page.about)
          Button("Model") { showGate() }
        }
        .scrollContentBackground(.hidden)
      }
      .background(Tokens.paper)
      .toolbar(.hidden, for: .navigationBar)
      .navigationDestination(for: Page.self) { page in
        switch page {
        case .settings: SettingsScreen(showGate: showGate)
        case .about: AboutScreen()
        case .customers: CustomersScreen()
        }
      }
    }
    .onAppear {
      guard path.isEmpty else { return }
      switch Launch.screen {
      case "S15": path = [.settings]
      case "S16": path = [.about]
      case "S19": path = [.settings, .customers]
      default: break
      }
    }
  }
}

/// S13 until the price rows land: the empty state only.
struct PricesScreen: View {
  var showGate: () -> Void
  var body: some View {
    VStack(spacing: 0) {
      TopBar(title: "Prices", showGate: showGate)
      VStack(spacing: Tokens.gap) {
        Notice(text: "No prices yet. Add one, or paste your list.")
      }
      .padding(Tokens.edge)
      Spacer()
    }
    .background(Tokens.paper)
  }
}

/// S15. Shop choices, models, and the data kept on this device.
struct SettingsScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void

  var body: some View {
    if let shop = app.shop {
      Form {
        Section {
          TextField("Shop name", text: binding(shop, \.shopName, limit: 60), prompt: Text("Shop name").foregroundStyle(Tokens.inkSoft))
          Picker("Unit", selection: binding(shop, \.unit)) { Text("cm").tag("cm"); Text("in").tag("in") }
          Picker("Currency", selection: binding(shop, \.currency)) {
            ForEach(FirstRunScreen.currencies, id: \.self) { Text($0).tag($0) }
          }
          Stepper("Tax \(shop.taxPct.formatted()) %", value: binding(shop, \.taxPct), in: 0...30, step: 0.5)
          Stepper("Rush \(shop.rushPct.formatted()) %", value: binding(shop, \.rushPct), in: 0...100, step: 5)
          Toggle("Print the name on tickets", isOn: binding(shop, \.printName))
        } header: { header("Shop") }
        Section {
          HStack {
            Text(app.gateSentence).font(.subheadline)
            Spacer()
            Button("Open", action: showGate)
          }
          Toggle("Device model only", isOn: binding(shop, \.deviceOnly))
          Toggle("Second reader", isOn: binding(shop, \.secondReader))
        } header: { header("Models") }
        Section {
          NavigationLink("Customers on this device", value: MoreScreen.Page.customers)
          Toggle("Share usage counts", isOn: binding(shop, \.shareUsage))
        } header: { header("Data") }
        Section { NavigationLink("About", value: MoreScreen.Page.about) }
      }
      .tint(Tokens.leaf)
      .scrollContentBackground(.hidden)
      .background(Tokens.paper)
      .navigationTitle("Settings")
    }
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
  private var version: String {
    let info = Bundle.main.infoDictionary
    return "\(info?["CFBundleShortVersionString"] as? String ?? "") (\(info?["CFBundleVersion"] as? String ?? ""))"
  }

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        Text("Chalk Ticket \(version)").font(Tokens.heading()).foregroundStyle(Tokens.ink)
        Text("Made by Midknight Entertainment Ltd.")
        Text("What the model does: it finds your own words and sorts them. It never sets a measurement.")
        Text("What code does: units, sides, the order of fittings, prices.")
        Text("What you do: confirm each line and approve the cut.")
        Text("Protected by Firebase App Check.")
        Text("Ticket data syncs to your account. Customer fields stay in this browser or phone unless you export them. Cloud requests are shown before they are sent. Automatic masking can miss personal details.")
        Text("Cloud model terms: text sent to the free cloud tier may be used by Google to improve its products. Check every request before you send it.")
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle("About")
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
        Text("These stay on this device. They are not in your account and are never sent to any model.")
      }
      if app.customers.isEmpty {
        Text("No customers saved on this device.")
      }
      ForEach(app.customers) { c in
        Button { editing = c } label: {
          VStack(alignment: .leading) {
            Text(c.name.isEmpty ? "No name" : c.name).foregroundStyle(Tokens.ink)
            Text([c.phone, counted(app.ticketCount(for: c), "ticket")].compactMap { $0 }.joined(separator: " · "))
              .font(.footnote).foregroundStyle(Tokens.inkSoft)
          }
          .frame(minHeight: Tokens.touch, alignment: .leading)
        }
        .swipeActions { Button("Remove", role: .destructive) { removing = c } }
        .contextMenu { Button("Remove", role: .destructive) { removing = c } }
      }
      if !app.customers.isEmpty {
        Button("Remove all", role: .destructive) { removeAll = true }
      }
    }
    .scrollContentBackground(.hidden)
    .background(Tokens.paper)
    .navigationTitle("Customers on this device")
    .sheet(item: $editing) { c in CustomerEditSheet(customer: c) }
    .confirmationDialog("Remove \(removing?.name ?? "")?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                        titleVisibility: .visible) {
      Button("Yes", role: .destructive) { if let c = removing { app.removeCustomer(c) }; removing = nil }
      Button("No", role: .cancel) { removing = nil }
    } message: { Text("Tickets keep their number and label.") }
    .confirmationDialog("Remove every customer from this device?", isPresented: $removeAll, titleVisibility: .visible) {
      Button("Yes", role: .destructive) { app.removeAllCustomers() }
      Button("No", role: .cancel) {}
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
        TextField("Name", text: $customer.name, prompt: Text("Name").foregroundStyle(Tokens.inkSoft))
        TextField("Phone", text: Binding(get: { customer.phone ?? "" }, set: { customer.phone = $0.isEmpty ? nil : $0 }), prompt: Text("Phone").foregroundStyle(Tokens.inkSoft))
          .keyboardType(.phonePad)
        TextField("Email", text: Binding(get: { customer.email ?? "" }, set: { customer.email = $0.isEmpty ? nil : $0 }), prompt: Text("Email").foregroundStyle(Tokens.inkSoft))
          .keyboardType(.emailAddress).textInputAutocapitalization(.never)
      }
      .navigationTitle("Customer")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
        ToolbarItem(placement: .confirmationAction) { Button("Save") { if app.saveCustomer(customer) { dismiss() } } }
      }
    }
  }
}
