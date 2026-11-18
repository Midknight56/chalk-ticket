import ChalkLogic
import SwiftUI

/// S3. A ticket for one garment in a few taps. Also the edit form for garment and due date.
struct NewTicketScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var editing: Ticket?
  /// Called with the saved ticket (nil on cancel) and whether to go on to the note.
  var done: (Ticket?, Bool) -> Void

  @State private var number = ""
  @State private var garment: Garment?
  @State private var label = ""
  @State private var due = Date()
  @State private var pickDue = false
  @State private var rush = false
  @State private var customerName = ""
  @State private var customerPhone = ""
  @State private var customerEmail = ""
  @State private var showCustomer = false

  private let columns = [GridItem(.adaptive(minimum: 96), spacing: Tokens.gap)]

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: Tokens.Space.xl) {
          HStack(alignment: .firstTextBaseline) {
            Text("No. \(number)").font(Tokens.Fonts.numberEntry).monospaced().foregroundStyle(Tokens.ink)
              .accessibilityLabel("Ticket number \(number.map(String.init).joined(separator: " "))")
            Spacer()
            if editing == nil { Button("New number") { number = app.newNumber() }.frame(minHeight: Tokens.touch) }
          }
          SectionTitle(text: "Garment")
          LazyVGrid(columns: columns, spacing: Tokens.gap) {
            ForEach(Garment.allCases) { g in
              Button { garment = g } label: {
                VStack(spacing: Tokens.Space.s) {
                  GarmentIcon(garment: g, size: Tokens.Size.pickerIcon).accessibilityHidden(true)
                  Text(g.title).font(.subheadline)
                }
                .foregroundStyle(Tokens.ink)
                .frame(maxWidth: .infinity, minHeight: Tokens.Size.garmentTile)
                .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(garment == g ? Tokens.tape : Tokens.card))
                .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: garment == g ? 2 : 1))
              }
              .buttonStyle(.plain)
              .accessibilityAddTraits(garment == g ? .isSelected : [])
            }
          }
          VStack(alignment: .leading, spacing: Tokens.Space.xs) {
            Text("Label").font(.headline).foregroundStyle(Tokens.ink)
            TextField("grey suit trousers", text: $label, prompt: Text("grey suit trousers").foregroundStyle(Tokens.inkSoft))
              .padding(.horizontal, Tokens.Space.l).frame(minHeight: Tokens.touch)
              .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
              .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
              .onChange(of: label) { _, new in if new.count > 60 { label = String(new.prefix(60)) } }
            HStack {
              Text("No names here").font(.footnote).foregroundStyle(Tokens.inkSoft)
              Spacer()
              Text("\(label.count) / 60").font(.footnote.monospacedDigit()).foregroundStyle(Tokens.inkSoft)
            }
          }
          Button { pickDue.toggle() } label: {
            HStack {
              Text("Due").foregroundStyle(Tokens.ink)
              Spacer()
              Text(DueText.short(Dates.today(now: due))).foregroundStyle(Tokens.ink)
                .padding(.horizontal, Tokens.Space.l).padding(.vertical, Tokens.Space.s)
                .background(Capsule().fill(Tokens.card))
                .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
            }
            .frame(minHeight: Tokens.touch)
          }
          .accessibilityLabel("Due \(DueText.short(Dates.today(now: due)))")
          .accessibilityHint("Opens the calendar")
          if pickDue {
            DatePicker("Due", selection: $due, displayedComponents: .date)
              .datePickerStyle(.graphical).tint(Tokens.leaf)
              .onChange(of: due) { pickDue = false }
          }
          Toggle("Rush", isOn: $rush).tint(Tokens.leaf).frame(minHeight: Tokens.touch)
          Button { showCustomer = true } label: {
            HStack {
              VStack(alignment: .leading) {
                Text("Customer (stays on this device)").foregroundStyle(Tokens.ink)
                if !customerName.isEmpty { Text(customerName).font(.footnote).foregroundStyle(Tokens.inkSoft) }
              }
              Spacer()
              Image(systemName: Tokens.Icon.chevron).foregroundStyle(Tokens.ink).accessibilityHidden(true)
            }
            .frame(minHeight: Tokens.touch)
          }
          .buttonStyle(.plain)
          if editing == nil {
            Button("Save and write the note") { save(goOn: true) }.buttonStyle(StitchButtonStyle()).disabled(garment == nil)
          }
          Button("Save") { save(goOn: false) }.buttonStyle(StitchButtonStyle(filled: editing != nil)).disabled(garment == nil)
          if garment == nil { Text("Pick a garment to save.").font(.footnote).foregroundStyle(Tokens.inkSoft) }
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .navigationTitle(editing == nil ? "New ticket" : "Edit ticket")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { done(nil, false) } } }
      .sheet(isPresented: $showCustomer) { customerSheet }
      .onAppear {
        load()
        if editing == nil { app.usage.count("ticket_new_start") }
      }
    }
  }

  private var customerSheet: some View {
    NavigationStack {
      Form {
        Section(footer: Text("These stay on this device. They are never sent to any model.")) {
          TextField("Name", text: $customerName, prompt: Text("Name").foregroundStyle(Tokens.inkSoft)).textContentType(.name)
          TextField("Phone", text: $customerPhone, prompt: Text("Phone").foregroundStyle(Tokens.inkSoft)).textContentType(.telephoneNumber).keyboardType(.phonePad)
          TextField("Email", text: $customerEmail, prompt: Text("Email").foregroundStyle(Tokens.inkSoft)).textContentType(.emailAddress).keyboardType(.emailAddress)
            .textInputAutocapitalization(.never)
        }
      }
      .navigationTitle("Customer")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showCustomer = false } } }
    }
    .presentationDetents([.medium])
  }

  private func load() {
    if let t = editing {
      number = t.number
      garment = t.garment
      label = t.label
      due = Dates.date(t.dueDate) ?? Date()
      rush = t.rush
      if let c = app.customer(t.customerRef) { customerName = c.name; customerPhone = c.phone ?? ""; customerEmail = c.email ?? "" }
    } else if number.isEmpty {
      number = app.newNumber()
      due = Dates.date(Dates.defaultDue()) ?? Date()
    }
  }

  private func save(goOn: Bool) {
    guard let garment else { return }
    var customerRef = editing?.customerRef
    if !customerName.trimmingCharacters(in: .whitespaces).isEmpty || !customerPhone.isEmpty || !customerEmail.isEmpty {
      let now = Dates.stamp()
      let c = Customer(id: customerRef ?? ULID.make(), name: String(customerName.prefix(80)),
                       phone: customerPhone.isEmpty ? nil : String(customerPhone.prefix(40)),
                       email: customerEmail.isEmpty ? nil : String(customerEmail.prefix(120)),
                       createdAt: app.customer(customerRef)?.createdAt ?? now, updatedAt: now)
      if app.saveCustomer(c) { customerRef = c.id }
    }
    let day = Dates.today(now: due)
    var ticket: Ticket
    if var t = editing {
      t.garment = garment
      t.label = String(label.prefix(60))
      t.dueDate = day
      t.rush = rush
      t.customerRef = customerRef
      ticket = t
    } else {
      ticket = app.makeTicket(number: number, garment: garment, label: label, due: day, rush: rush, customerRef: customerRef)
    }
    if app.saveTicket(ticket) {
      if editing == nil { app.usage.count("ticket_new_end") }
      done(ticket, goOn)
    }
  }
}
