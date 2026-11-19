import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 26.1, T-38 (Android PreferDeviceAnsweredInCloudTest): the small read is device first (C1,
/// `.preferOnDevice`) and the device model is ready, but the answer comes from the cloud. Every line says cloud, the
/// fitting is read by the cloud, and the S6 chip (from each line's origin) says In the cloud only.
@MainActor
struct PreferDeviceAnsweredInCloudTests {
  @Test func aDeviceFirstReadAnsweredInTheCloudSaysCloud() async {
    let base = ReadServiceTests()
    let (app, fake, t, f) = base.rig(device: true)
    #expect(app.read.spec("c1_read").mode == .preferOnDevice)
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist, ReadServiceTests.leg]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let s = base.saved(app, t, f)
    #expect(s.lines.count == 2)
    #expect(s.lines.allSatisfy { $0.origin == "cloud" }, "\(s.lines.map(\.origin))")
    #expect(s.readBy == "cloud")
  }
}
