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
            Text(T("s3.number", ["number": number])).font(Tokens.Fonts.numberEntry).monospaced().foregroundStyle(Tokens.ink)
              .accessibilityLabel(T("s3.number", ["number": number.map(String.init).joined(separator: " ")]))
            Spacer()
            if editing == nil { Button(T("s3.newNumber")) { number = app.newNumber() }.frame(minHeight: Tokens.touch) }
          }
          SectionTitle(text: T("s3.pickGarment"))
          LazyVGrid(columns: columns, spacing: Tokens.gap) {
            ForEach(Garment.allCases) { g in
              Button { garment = g } label: {
                VStack(spacing: Tokens.Space.s) {
                  GarmentIcon(garment: g, size: Tokens.Size.pickerIcon).accessibilityHidden(true)
                  Text(g.title).font(Tokens.text(.subheadline))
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
            Text(T("s3.label")).font(Tokens.text(.headline)).foregroundStyle(Tokens.ink)
            TextField(T("s3.labelHint"), text: $label, prompt: Text(T("s3.labelHint")).foregroundStyle(Tokens.inkSoft))
              .padding(.horizontal, Tokens.Space.l).frame(minHeight: Tokens.touch)
              .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
              .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
              .onChange(of: label) { _, new in if new.count > 60 { label = String(new.prefix(60)) } }
            HStack {
              Text(T("s3.labelHelper")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
              Spacer()
              Text("\(label.count) / 60").font(Tokens.small.monospaced()).foregroundStyle(Tokens.inkSoft)
            }
          }
          Button { pickDue.toggle() } label: {
            HStack {
              Text(T("s3.due")).foregroundStyle(Tokens.ink)
              Spacer()
              Text(DueText.short(Dates.today(now: due))).foregroundStyle(Tokens.ink)
                .padding(.horizontal, Tokens.Space.l).padding(.vertical, Tokens.Space.s)
                .background(Capsule().fill(Tokens.card))
                .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
            }
            .frame(minHeight: Tokens.touch)
          }
          .accessibilityElement(children: .combine)
          if pickDue {
            DatePicker(T("s3.due"), selection: $due, displayedComponents: .date)
              .datePickerStyle(.graphical).tint(Tokens.leaf)
              .onChange(of: due) { pickDue = false }
          }
          Toggle(T("s3.rush"), isOn: $rush).tint(Tokens.leaf).frame(minHeight: Tokens.touch)
          Button { showCustomer = true } label: {
            HStack {
              VStack(alignment: .leading) {
                Text(T("s3.customer")).foregroundStyle(Tokens.ink)
                if !customerName.isEmpty { Text(customerName).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft) }
              }
              Spacer()
              Image(systemName: Tokens.Icon.chevron).foregroundStyle(Tokens.ink).accessibilityHidden(true)
            }
            .frame(minHeight: Tokens.touch)
          }
          .buttonStyle(.plain)
          if editing == nil {
            Button(T("s3.saveAndWrite")) { save(goOn: true) }.buttonStyle(StitchButtonStyle()).disabled(garment == nil)
          }
          Button(T("common.save")) { save(goOn: false) }.buttonStyle(StitchButtonStyle(filled: editing != nil)).disabled(garment == nil)
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .navigationTitle(editing == nil ? T("s3.title") : T("s4.menu.editGarment"))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar { ToolbarItem(placement: .cancellationAction) { Button(T("common.cancel")) { done(nil, false) } } }
      .sheet(isPresented: $showCustomer) { customerSheet }
      .onAppear {
        load()
        if editing == nil { app.newTicketShown() }
      }
    }
  }

  private var customerSheet: some View {
    NavigationStack {
      Form {
        Section(footer: Text(T("s3.customer"))) {
          TextField(T("s3.customer.name"), text: $customerName, prompt: Text(T("s3.customer.name")).foregroundStyle(Tokens.inkSoft)).textContentType(.name)
          TextField(T("s3.customer.phone"), text: $customerPhone, prompt: Text(T("s3.customer.phone")).foregroundStyle(Tokens.inkSoft)).textContentType(.telephoneNumber).keyboardType(.phonePad)
          TextField(T("s3.customer.email"), text: $customerEmail, prompt: Text(T("s3.customer.email")).foregroundStyle(Tokens.inkSoft)).textContentType(.emailAddress).keyboardType(.emailAddress)
            .textInputAutocapitalization(.never)
        }
      }
      .navigationTitle(T("s4.menu.customer"))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar { ToolbarItem(placement: .confirmationAction) { Button(T("common.done")) { showCustomer = false } } }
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
    if editing == nil ? app.saveNewTicket(ticket) : app.saveTicket(ticket) {
      done(ticket, goOn)
    }
  }
}
