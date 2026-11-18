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
