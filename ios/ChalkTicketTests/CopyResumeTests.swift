import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.4, R-32 (spec C: "60 line customer copy; lose signal midway ... batches resume without missing or
/// duplicated lines"; Android CopyResumeTest): the cloud copies 6 sentences a call; batch 4 fails with no signal and no
/// device model to step down to. The next try sends only the 7 batches left, and the copy holds every line once, in order.
@MainActor
struct CopyResumeTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-resume-\(UUID().uuidString)")
  static let en = (1...60).map { "Shorten the left leg hem by \($0) cm." }
  static func es(_ xs: ArraySlice<String>) -> String { CopyUsageTests.say(CopyUsageTests.es(Array(xs))) }

  func make(_ app: AppModel) async -> CopyResult {
    let answering = Task { @MainActor in
      while !Task.isCancelled {
        app.copy.ask?.answer(.send)
        try? await Task.sleep(for: .milliseconds(2))
      }
    }
    defer { answering.cancel() }
    return await app.copy.makeCopy(Self.en, .es)
  }

  @Test func aCopyThatLosesSignalResumesFromTheFirstBatchNotDone() async {
    let fake = FakeBackend([], availability: .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: UserDefaults(suiteName: "chalk-resume-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    for b in 0..<3 { fake.push(.answer(Self.es(Self.en[(b * 6)..<(b * 6 + 6)]), source: .inCloud)) }
    fake.push(.fail(.offline))
    #expect(await make(app) == .needsSignal)
    let first = fake.requests.count
    #expect(first == 4)

    for b in 3..<10 { fake.push(.answer(Self.es(Self.en[(b * 6)..<(b * 6 + 6)]), source: .inCloud)) }
    let r = await make(app)
    #expect(fake.requests.count - first == 7, "sent \(fake.requests.count - first) batches")
    #expect(fake.requests[first].prompt.contains("1. Shorten the left leg hem by 19 cm."))
    #expect(r == .ok(CopyUsageTests.es(Self.en), device: false))
  }
}
