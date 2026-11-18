import SwiftUI

/// S17. What goes up: the exact text that will leave the device, and its size, before it leaves. Send, Not this time,
/// Device model only. Consent is bound to this exact text.
struct WhatGoesUpSheet: View {
  var ask: ReadService.Ask

  var body: some View {
    let n = ask.text.utf8.count
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: Tokens.gap) {
          Text(T("s17.intro")).foregroundStyle(Tokens.ink)
          Text(ask.text)
            .font(.footnote.monospaced())
            .foregroundStyle(Tokens.ink)
            .padding(Tokens.Space.m)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
            .accessibilityIdentifier("payload")
          Text(T("s17.size", ["n": "\(n)"])).foregroundStyle(Tokens.ink)
          Text(T("s17.notSent")).font(.footnote).foregroundStyle(Tokens.inkSoft)
          Text(T("s17.check")).font(.footnote).foregroundStyle(Tokens.ink)
          Text(T("s17.appText", ["n": "\(n)"])).font(.footnote).foregroundStyle(Tokens.ink)
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .safeAreaInset(edge: .bottom) {
        VStack(spacing: Tokens.Space.m) {
          Button(T("s17.send")) { ask.answer(.send) }.buttonStyle(StitchButtonStyle()).accessibilityIdentifier("send")
          HStack(spacing: Tokens.Space.m) {
            Button(T("s17.notThisTime")) { ask.answer(.notNow) }.buttonStyle(StitchButtonStyle(filled: false))
            Button(T("s0.deviceOnly")) { ask.answer(.keepPrivate) }.buttonStyle(StitchButtonStyle(filled: false))
          }
        }
        .padding(Tokens.edge)
        .background(Tokens.paper)
      }
      .navigationTitle(T("s17.title"))
      .navigationBarTitleDisplayMode(.inline)
    }
  }
}
