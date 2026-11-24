import SwiftUI
import UIKit

/// S0. Says in plain words whether this iPhone can read notes by itself. There is no "Get the model" on iPhone.
struct ModelGateScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: Tokens.gap) {
          HStack(alignment: .top, spacing: Tokens.gap) {
            Image(systemName: app.gateState == .ready ? "checkmark.seal" : "exclamationmark.circle")
              .font(Tokens.text(.title))
              .foregroundStyle(app.gateState == .ready ? Tokens.leaf : Tokens.pinRed)
              .accessibilityHidden(true)
            Text(app.gateSentence).font(Tokens.Fonts.screenTitle).foregroundStyle(Tokens.ink)
          }
          Text(T("s0.whatThisMeans")).font(Tokens.text(.headline)).foregroundStyle(Tokens.ink)
          Text(meaning).foregroundStyle(Tokens.ink)

          if app.gateState == .missing(.appleIntelligenceOff) {
            Button(T("s0.ios.openSettings")) {
              if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            .buttonStyle(StitchButtonStyle())
          }

          if let shop = app.shop {
            Toggle(isOn: Binding(get: { shop.deviceOnly }, set: { on in
              var next = shop
              next.deviceOnly = on
              app.saveShop(next)
            })) {
              VStack(alignment: .leading, spacing: Tokens.Space.xs) {
                Text(T("s0.deviceOnly")).foregroundStyle(Tokens.ink)
                Text(T("s0.deviceOnlyExplain"))
                  .font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
              }
            }
            .tint(Tokens.leaf)
            .frame(minHeight: Tokens.touch)
          }

          if app.gateState != .ready {
            Button(T("s0.useCloud")) { dismiss() }.buttonStyle(StitchButtonStyle(filled: false))
          }
          Button(T("common.done")) { dismiss() }.buttonStyle(StitchButtonStyle())
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .navigationTitle(T("s0.title"))
      .navigationBarTitleDisplayMode(.inline)
      .onAppear { app.refreshGate() }
    }
  }

  /// The same line web and Android show under "What this means".
  private var meaning: String { T("s16.model") }
}
