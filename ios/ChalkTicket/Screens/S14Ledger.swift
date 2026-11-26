import HybridKit
import SwiftUI

/// S14 Ledger (Android ScreensMore.kt LedgerScreen): per feature counts on this device, in the cloud and waiting; the
/// waiting reads with Run now and Remove; the bytes sent; the last 20 calls.
struct LedgerScreen: View {
  @Environment(AppModel.self) private var app
  @State private var page: LedgerPage?
  @State private var showWaiting = false
  @State private var tick = 0

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        CardBox { Text(T("s14.card")) }
        if let page {
          if page.empty { Text(T("s14.empty")).font(Tokens.small).foregroundStyle(Tokens.inkSoft) }
          ForEach(page.rows, id: \.feature) { row in
            CardBox {
              Text(T("s14.f.\(row.feature)")).font(Tokens.Fonts.section)
              HStack(alignment: .top, spacing: Tokens.gap) {
                count(T("s14.device"), row.device, Tokens.leaf)
                count(T("s14.cloud"), row.cloud, Tokens.thread)
                count(T("s14.waiting"), row.waiting, Tokens.ink)
              }
              if row.waiting > 0 { Button(T("s14.waiting")) { showWaiting.toggle() }.frame(minHeight: Tokens.touch) }
            }
            .accessibilityIdentifier("count:\(row.feature)")
          }
          if showWaiting {
            ForEach(page.waiting, id: \.fittingId) { w in
              CardBox {
                Text(T("s14.f.read")).font(Tokens.Fonts.section)
                HStack(spacing: Tokens.gap) {
                  Button(T("s14.runNow")) { app.read.runNow(w.ticketId, w.fittingId); tick += 1 }
                    .buttonStyle(StitchButtonStyle()).disabled(!app.signal.isOnline)
                  Button(T("common.remove")) { app.read.removeQueued(w.fittingId); tick += 1 }
                    .buttonStyle(StitchButtonStyle(filled: false))
                }
              }
            }
          }
          // Spec B V48: a job refused by App Check or sign in after one refresh waits here for Try now.
          ForEach(page.blocked, id: \.id) { b in
            CardBox {
              Text(T("s14.f.\(b.feature)")).font(Tokens.Fonts.section)
              let credentialWait = b.feature == "second"
                ? app.second.credentialWaits[b.id]?.text
                : app.prices.queuedCredentialWait(for: b.id)
              Text(credentialWait ?? T("s14.blocked")).font(Tokens.small)
              HStack(spacing: Tokens.gap) {
                Button(T("s14.tryNow")) { Task { await tryNow(b); tick += 1 } }
                  .buttonStyle(StitchButtonStyle()).disabled(!app.signal.isOnline)
                Button(T("common.remove")) { remove(b); tick += 1 }
                  .buttonStyle(StitchButtonStyle(filled: false))
              }
            }
            .accessibilityIdentifier("blocked:\(b.feature)")
          }
          HStack {
            Text(T("s14.bytes"))
            Spacer()
            Text("\(page.bytes)").font(Tokens.Fonts.amountRow)
          }
          SectionTitle(text: T("s14.last"))
          ForEach(Array(page.last.enumerated()), id: \.offset) { _, call in
            VStack(alignment: .leading, spacing: Tokens.Space.hair) {
              HStack(alignment: .top) {
                Text(call.at.formatted(date: .omitted, time: .shortened)).frame(maxWidth: .infinity, alignment: .leading)
                Text(T("s14.f.\(call.feature)")).frame(maxWidth: .infinity, alignment: .leading)
                Text("\(side(call.source)) · \(call.ms) ms").frame(maxWidth: .infinity, alignment: .leading)
              }
              .font(Tokens.small)
              if let m = call.model { Text(m).font(Tokens.small.monospaced()).foregroundStyle(Tokens.inkSoft) }
            }
            .accessibilityIdentifier("call")
          }
        }
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s14.title"))
    .task(id: tick) { page = await app.ledgerPage() }
  }

  private func tryNow(_ b: LedgerPage.Blocked) async {
    if b.feature == "second" { await app.second.tryNow(b.id) } else { await app.prices.tryNow(b.id) }
  }

  private func remove(_ b: LedgerPage.Blocked) {
    if b.feature == "second" { app.second.remove(b.id) } else { app.prices.remove(b.id) }
  }

  private func count(_ label: String, _ n: Int, _ color: Color) -> some View {
    VStack(alignment: .leading, spacing: Tokens.Space.hair) {
      Text("\(n)").font(Tokens.amount()).foregroundStyle(color)
      Text(label).font(Tokens.small)
    }
    .frame(maxWidth: .infinity, alignment: .leading)
  }

  private func side(_ s: AnswerSource?) -> String {
    switch s {
    case .onDevice: T("s14.device")
    case .inCloud: T("s14.cloud")
    case .byApp: T("s14.app")
    case nil: T("s14.failed")
    }
  }
}
