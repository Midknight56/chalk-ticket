import ChalkLogic
import SwiftUI
import UniformTypeIdentifiers

/// S17. What goes up: the exact text that will leave the device, and its size, before it leaves. Send, Not this time,
/// Device model only. Consent is bound to this exact text.
struct WhatGoesUpSheet: View {
  @Environment(\.dynamicTypeSize) private var textSize
  @Environment(\.dismiss) private var dismiss
  private let ask: Ask?
  private let text: String
  private let repair: String?

  init(ask: Ask) {
    self.ask = ask
    text = ask.text
    repair = ask.repair
  }

  init(text: String, repair: String) {
    ask = nil
    self.text = text
    self.repair = repair
  }

  /// The text and, for a read, the repair template that may follow it (spec line 3439).
  var appBytes: Int { text.utf8.count + (repair?.utf8.count ?? 0) }

  var body: some View {
    let n = text.utf8.count
    let secondaryActions = textSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(spacing: Tokens.Space.m))
      : AnyLayout(HStackLayout(spacing: Tokens.Space.m))
    NavigationStack {
      ScrollView {
        VStack(alignment: .leading, spacing: Tokens.gap) {
          Text(T("s17.intro")).foregroundStyle(Tokens.ink)
          Text(text)
            .font(Tokens.small.monospaced())
            .foregroundStyle(Tokens.ink)
            .padding(Tokens.Space.m)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
            .accessibilityIdentifier("payload")
          Text(T("s17.size", ["n": "\(n)"])).foregroundStyle(Tokens.ink)
          if let repair {
            Text(T("s17.repair")).foregroundStyle(Tokens.ink)
            Text(Sentences.fill(repair, ["N": T("s17.repairCount"), "LIST": T("s17.repairList")]))
              .font(Tokens.small.monospaced())
              .foregroundStyle(Tokens.ink)
              .padding(Tokens.Space.m)
              .frame(maxWidth: .infinity, alignment: .leading)
              .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
              .accessibilityIdentifier("payload-repair")
            Text(T("s17.repairFill")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
          }
          Text(T("s17.notSent")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
          Text(T("s17.check")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.ink)
          Text(T("s17.appText", ["n": "\(appBytes)"])).font(Tokens.text(.footnote)).foregroundStyle(Tokens.ink)
        }
        .padding(Tokens.edge)
      }
      .background(Tokens.paper)
      .safeAreaInset(edge: .bottom) {
        VStack(spacing: Tokens.Space.m) {
          if let ask {
            Button(T("s17.send")) { ask.answer(.send) }.buttonStyle(StitchButtonStyle()).accessibilityIdentifier("send")
            secondaryActions {
              Button(T("s17.notThisTime")) { ask.answer(.notNow) }.buttonStyle(StitchButtonStyle(filled: false))
              Button(T("s0.deviceOnly")) { ask.answer(.keepPrivate) }.buttonStyle(StitchButtonStyle(filled: false))
            }
            // Only the customer copy may stop asking (spec C 16.A7).
            if ask.canRemember {
              Button(T("s17.dontShow")) { ask.remember() }.buttonStyle(StitchButtonStyle(filled: false)).accessibilityIdentifier("dont-show")
            }
          } else {
            Button(T("common.done")) { dismiss() }.buttonStyle(StitchButtonStyle())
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

/// S17 read only (spec S17, Android ScreensMore.kt SentScreen): the last text that left this device and when.
struct LastSentScreen: View {
  @Environment(AppModel.self) private var app

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        if let last = app.read.lastSent {
          Text(T("s17.lastAt", ["time": PaperSheet.time(last.at)])).foregroundStyle(Tokens.ink)
          Text(last.text)
            .font(Tokens.small.monospaced())
            .foregroundStyle(Tokens.ink)
            .padding(Tokens.Space.m)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
            .textSelection(.enabled)
            .accessibilityIdentifier("last-payload")
          Text(T("s17.size", ["n": "\(last.text.utf8.count)"])).foregroundStyle(Tokens.ink)
          Text(T("s17.notSent")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
        } else {
          Text(T("s17.nothing")).foregroundStyle(Tokens.ink).accessibilityIdentifier("nothing-sent")
        }
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s17.title"))
  }
}

/// The backup bytes for the save panel.
struct BackupFile: FileDocument {
  static let readableContentTypes: [UTType] = [.json]
  var data: Data

  init(data: Data) { self.data = data }
  init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
  func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}
