import SwiftUI

/// S15 Older shops: the workspaces kept on this device, newest first. A row opens the shop read only; nothing changes
/// until "Use this shop here".
struct OlderShopsScreen: View {
  @Environment(AppModel.self) private var app
  @State private var picked: OlderShop?
  @State private var message: String?
  @State private var tick = 0

  var body: some View {
    let rows = app.olderShops()
    List {
      if let message { Notice(text: message, error: message != T("common.done")).accessibilityIdentifier("older:message") }
      if let picked {
        OlderShopDetail(shop: picked, use: {
          message = app.useOlderShop(picked.name) ? T("common.done") : T("s15.olderUseFailed")
          self.picked = nil
          tick += 1
        }, cancel: { self.picked = nil })
      } else if rows.isEmpty {
        Text(T("s15.olderNone")).accessibilityIdentifier("older:none")
      } else {
        ForEach(rows, id: \.name) { row in
          Button { message = nil; picked = row } label: {
            Text(AppModel.olderRow(row)).foregroundStyle(Tokens.ink).frame(minHeight: Tokens.touch, alignment: .leading)
          }
          .accessibilityIdentifier("older:row")
        }
      }
    }
    .id(tick)
    .navigationTitle(T("s15.olderShops"))
  }
}

/// One kept shop, read only: the row, the shop name, one line per ticket, the note, then Use this shop here and Cancel.
struct OlderShopDetail: View {
  let shop: OlderShop
  let use: () -> Void
  let cancel: () -> Void

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.s) {
      ForEach(Array(AppModel.olderLines(shop).enumerated()), id: \.offset) { i, line in
        Text(line).font(i == 0 ? .body.bold() : .body).foregroundStyle(Tokens.ink).fixedSize(horizontal: false, vertical: true)
      }
      Text(T("s15.olderUseNote")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft).fixedSize(horizontal: false, vertical: true)
      Button(T("s15.olderUse"), action: use).frame(maxWidth: .infinity, minHeight: Tokens.touch).accessibilityIdentifier("older:use")
      Button(T("common.cancel"), action: cancel).frame(maxWidth: .infinity, minHeight: Tokens.touch).accessibilityIdentifier("older:cancel")
    }
    .accessibilityIdentifier("older:detail")
  }
}
