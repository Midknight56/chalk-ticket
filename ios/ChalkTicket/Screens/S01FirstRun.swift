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
    ("square.and.pencil", T("s1.card1")),
    ("mappin.and.ellipse", T("s1.card2")),
    ("scribble.variable", T("s1.card3")),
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
          Button(T("common.skip")) { page = cards.count }.buttonStyle(StitchButtonStyle(filled: false))
          Button(T("common.next")) { withAnimation { page += 1 } }.buttonStyle(StitchButtonStyle())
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
        Text(T("app.name")).font(Tokens.Fonts.firstRunTitle).foregroundStyle(Tokens.ink)
        SectionTitle(text: T("s1.unit"))
        HStack(spacing: Tokens.gap) {
          ForEach(ChalkLogic.Unit.allCases, id: \.self) { u in
            Button(u.rawValue) { unit = u }.buttonStyle(StitchButtonStyle(filled: unit == u))
              .accessibilityAddTraits(unit == u ? .isSelected : [])
          }
        }
        SectionTitle(text: T("s1.money"))
        Picker(T("s15.currency"), selection: $currency) {
          ForEach(Self.currencies, id: \.self) { Text($0).tag($0) }
        }
        .pickerStyle(.menu)
        .frame(minHeight: Tokens.touch)
        Text(T("s1.customerNote"))
          .foregroundStyle(Tokens.ink)
        Text(T("s1.age")).font(.footnote).foregroundStyle(Tokens.inkSoft)
        if let error = app.lastError { Notice(text: T("s1.error"), error: true).accessibilityHint(error) }
        Button(T("s1.start")) {
          guard let unit else { return }
          app.startShop(unit: unit, currency: currency)
          app.usage.count("tour_end")
          onStart()
        }
        .buttonStyle(StitchButtonStyle())
        .disabled(unit == nil)
        .opacity(unit == nil ? 0.6 : 1)
        if unit == nil { Text(T("s7.err.unit")).font(.footnote).foregroundStyle(Tokens.inkSoft) }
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
