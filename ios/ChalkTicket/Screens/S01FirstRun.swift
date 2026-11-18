import ChalkLogic
import SwiftUI

/// S1. Three cards, then the unit and the money, then the queue. Shown once per install.
struct FirstRunScreen: View {
  @Environment(AppModel.self) private var app
  var onStart: () -> Void
  @State private var page = 0
  @State private var unit: ChalkLogic.Unit?
  @State private var currency = Locale.current.currency?.identifier ?? "CAD"

  private let cards: [(String, String)] = [
    ("square.and.pencil", "Type the fitting note. The phone reads it."),
    ("mappin.and.ellipse", "A wrong unit or a missing side gets a pin."),
    ("scribble.variable", "Hold to approve the cut. Print the ticket."),
  ]

  var body: some View {
    tour.onAppear { app.usage.count("tour_start") }
  }

  private var tour: some View {
    VStack(spacing: Tokens.Space.none) {
      RulerStrip()
      if page < cards.count {
        TabView(selection: $page) {
          ForEach(cards.indices, id: \.self) { i in
            VStack(spacing: Tokens.Space.huge) {
              Spacer()
              Image(systemName: cards[i].0).font(Tokens.Fonts.tourIcon).foregroundStyle(Tokens.ink).accessibilityHidden(true)
              Text(cards[i].1).font(Tokens.Fonts.tourTitle).foregroundStyle(Tokens.ink).multilineTextAlignment(.center)
              Spacer()
            }
            .padding(Tokens.edge)
            .tag(i)
          }
        }
        .tabViewStyle(.page(indexDisplayMode: .always))
        .indexViewStyle(.page(backgroundDisplayMode: .always))
        HStack(spacing: Tokens.gap) {
          Button("Skip") { page = cards.count }.buttonStyle(StitchButtonStyle(filled: false))
          Button("Next") { withAnimation { page += 1 } }.buttonStyle(StitchButtonStyle())
        }
        .padding(Tokens.edge)
      } else {
        choices
      }
    }
    .background(Tokens.paper)
  }

  private var choices: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.Space.xxl) {
        Text("Chalk Ticket").font(Tokens.Fonts.firstRunTitle).foregroundStyle(Tokens.ink)
        SectionTitle(text: "Your unit")
        HStack(spacing: Tokens.gap) {
          ForEach(ChalkLogic.Unit.allCases, id: \.self) { u in
            Button(u.rawValue) { unit = u }.buttonStyle(StitchButtonStyle(filled: unit == u))
              .accessibilityAddTraits(unit == u ? .isSelected : [])
          }
        }
        SectionTitle(text: "Your money")
        Picker("Currency", selection: $currency) {
          ForEach(Self.currencies, id: \.self) { Text($0).tag($0) }
        }
        .pickerStyle(.menu)
        .frame(minHeight: Tokens.touch)
        Text("Customer fields stay on this device. You can choose to include them in a backup or a printed copy.")
          .foregroundStyle(Tokens.ink)
        Text("For shop owners aged 18 or over.").font(.footnote).foregroundStyle(Tokens.inkSoft)
        if let error = app.lastError { Notice(text: "Could not start your account. Your work is kept on this device.", error: true).accessibilityHint(error) }
        Button("Start") {
          guard let unit else { return }
          app.startShop(unit: unit, currency: currency)
          app.usage.count("tour_end")
          onStart()
        }
        .buttonStyle(StitchButtonStyle())
        .disabled(unit == nil)
        .opacity(unit == nil ? 0.6 : 1)
        if unit == nil { Text("Pick cm or in.").font(.footnote).foregroundStyle(Tokens.inkSoft) }
      }
      .padding(Tokens.edge)
    }
  }

  static let currencies: [String] = {
    var list = ["CAD", "USD", "AUD", "NZD", "JMD", "GBP", "EUR"]
    if let here = Locale.current.currency?.identifier, !list.contains(here) { list.insert(here, at: 0) }
    return list
  }()
}
