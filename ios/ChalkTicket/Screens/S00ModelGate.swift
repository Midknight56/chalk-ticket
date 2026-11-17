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
              .font(.title)
              .foregroundStyle(app.gateState == .ready ? Tokens.leaf : Tokens.pinRed)
              .accessibilityHidden(true)
            Text(app.gateSentence).font(Tokens.Fonts.screenTitle).foregroundStyle(Tokens.ink)
          }
          Text("What this means").font(.headline).foregroundStyle(Tokens.ink)
          Text(meaning).foregroundStyle(Tokens.ink)

          if app.gateState == .missing(.appleIntelligenceOff) {
            Button("Open Settings") {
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
                Text("Device model only").foregroundStyle(Tokens.ink)
                Text("Models run only on this device. Your tickets still sync to your account.")
                  .font(.footnote).foregroundStyle(Tokens.inkSoft)
              }
            }
            .tint(Tokens.leaf)
            .frame(minHeight: Tokens.touch)
          }

          if app.gateState != .ready {
            Button("Use the cloud for now") { dismiss() }.buttonStyle(StitchButtonStyle(filled: false))
          }
          Button("Done") { dismiss() }.buttonStyle(StitchButtonStyle())
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .navigationTitle("Model")
      .navigationBarTitleDisplayMode(.inline)
      .onAppear { app.refreshGate() }
    }
  }

  private var meaning: String {
    app.gateState == .ready
      ? "Notes are read on this iPhone, with no signal needed. You confirm every line."
      : "Notes can be read in the cloud when there is signal, or you type the lines by hand. The note is kept."
  }
}
