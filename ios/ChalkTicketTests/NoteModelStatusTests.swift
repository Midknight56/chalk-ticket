import Foundation
import HybridKitTesting
import Observation
import Testing
@testable import Chalk_Ticket

@MainActor
struct NoteModelStatusTests {
  @Test func seededNoteFollowsTheReadyChip() async throws {
    let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-note-model-\(UUID().uuidString)")
    let defaults = UserDefaults(suiteName: "chalk-note-model-\(UUID().uuidString)")!
    let fake = FakeBackend([], availability: .modelNotReady)
    let app = AppModel(folder: folder, defaults: defaults, backend: fake)
    app.signal.forcedOffline = true
    app.seedForScreens()
    let jacket = try #require(app.tickets.first { $0.garment.rawValue == "jacket" })
    let fitting = try #require(app.fittings(jacket.id).last)
    #expect(fitting.noteText == "sleeves up 1.5 both, keep buttons")

    await confirmation("The note reader changes when the model chip becomes ready") { changed in
      withObservationTracking {
        let who = app.read.who
        #expect(T("s5.who.\(who)") == "No model and no signal. Add lines by hand.")
        #expect(who == "none")
        #expect(!app.read.canQueue)
      } onChange: {
        changed()
      }

      fake.setAvailability(.available)
      await app.refreshGate()
      #expect(app.modelChipWords == "On this device ready")
      #expect(app.read.who == "device")
    }

    // A router check can update the gate cache without publishing a change to the chip.
    fake.setAvailability(.modelNotReady)
    await app.gate.check()
    #expect(app.modelChipWords == "On this device ready")
    #expect(T("s5.who.\(app.read.who)") == "This device will read it.")
    #expect(app.read.who == "device")
  }
}
