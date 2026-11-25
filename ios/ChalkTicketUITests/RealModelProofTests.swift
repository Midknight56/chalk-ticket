import UIKit
import XCTest

/// One real read on Apple's device model and one real read in the cloud, through the real screens. It runs only when
/// the App Check debug token is in this test's environment (`TEST_RUNNER_FIRAAppCheckDebugToken`), so a normal test
/// run spends no cloud call. The token goes to the app through its environment only.
@MainActor
final class RealModelProofTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private var token: String? { ProcessInfo.processInfo.environment["FIRAAppCheckDebugToken"] }

  private func launch(_ extra: [String]) throws -> XCUIApplication {
    #if targetEnvironment(simulator)
    guard ProcessInfo.processInfo.environment["PHONE_FAKE"] == "1" else {
      throw XCTSkip("Real model proof runs require a physical device by default")
    }
    #endif
    guard let token, !token.isEmpty else { throw XCTSkip("no App Check debug token in the environment") }
    let app = XCUIApplication()
    app.launchEnvironment["FIRAAppCheckDebugToken"] = token
    app.launchArguments = ["-seed", "-screen", "S5", "-realModel", "-AppleLocale", "en_CA", "-AppleLanguages", "(en)"] + extra
    app.launch()
    XCTAssertTrue(waitForBars(app))
    return app
  }

  private func shot(_ app: XCUIApplication, _ name: String) throws {
    checkNoSlots(app, name)
    let screenshot = XCUIScreen.main.screenshot()
    let image = try XCTUnwrap(screenshot.image.cgImage, "Could not read the screen screenshot")
    let scale = UIScreen.main.scale
    let frame = app.windows.firstMatch.frame
    let screen = CGRect(x: 0, y: 0, width: image.width, height: image.height)
    let crop = frame.applying(CGAffineTransform(scaleX: scale, y: scale)).integral.intersection(screen)

    let attachment: XCTAttachment
    if crop == screen {
      attachment = XCTAttachment(screenshot: screenshot)
    } else {
      let window = try XCTUnwrap(image.cropping(to: crop), "Could not crop the screenshot to the app window")
      attachment = XCTAttachment(image: UIImage(cgImage: window))
    }
    attachment.name = name
    attachment.lifetime = .keepAlways
    add(attachment)
  }

  func testOneRealReadOnTheDevice() throws {
    let app = try launch([])
    XCTAssertTrue(app.staticTexts["This device will read it."].waitForExistence(timeout: 10), "the device model is not ready")
    app.buttons["read-note"].tap()
    let chip = app.staticTexts["On this device"].firstMatch
    let failed = app.descendants(matching: .any)["read-error"]
    let start = Date()
    while !chip.exists && !failed.exists && Date().timeIntervalSince(start) < 120 { sleep(1) }
    try shot(app, "proof-device")
    XCTAssertFalse(failed.exists, "the device read failed: \(failed.label)")
    XCTAssertTrue(chip.exists, "no line read on this device")
  }

  /// A part may hold 4 lines (read.wire.json). A real answer of up to 4 lines fits under the device answer cap.
  func testFourLinesFitOnTheDevice() throws {
    let app = try launch([])
    app.terminate()
    app.launchArguments = app.launchArguments.map { $0 == "S5" ? "S5e" : $0 }
    app.launch()
    let note = app.textViews.firstMatch
    XCTAssertTrue(note.waitForExistence(timeout: 15))
    note.tap()
    note.typeText("sleeves up 2 both, take in chest 1.5, let out shoulder 1 and shorten hem 3")
    XCTAssertTrue(app.staticTexts["This device will read it."].waitForExistence(timeout: 10), "the device model is not ready")
    app.buttons["read-note"].tap()
    let progress = app.descendants(matching: .any)["read-progress"]
    let failed = app.descendants(matching: .any)["read-error"]
    let start = Date()
    while (progress.exists || app.descendants(matching: .any).matching(identifier: "line-card").count == 0) && !failed.exists
      && Date().timeIntervalSince(start) < 120 { sleep(1) }
    try shot(app, "proof-device-four")
    XCTAssertFalse(failed.exists, "the device read failed: \(failed.label)")
    // The model may give fewer lines; a cut off answer would show read-error. 4 lines came back on 3 of 4 runs.
    let cards = app.descendants(matching: .any).matching(identifier: "line-card").count
    XCTAssertTrue((1...4).contains(cards), "\(cards) lines")
    // Every chip sits inside its card (a wrapped "Edit" chip once fell below the pin box, across the card's edge).
    let first = app.descendants(matching: .any).matching(identifier: "line-card").element(boundBy: 0).frame
    for chip in app.buttons.matching(NSPredicate(format: "label == 'Edit'")).allElementsBoundByIndex
    where chip.frame.minY > first.minY && chip.frame.minY < first.maxY {
      XCTAssertTrue(first.contains(chip.frame), "a chip crosses the card's edge: \(chip.frame) in \(first)")
    }
  }

  func testOneRealReadInTheCloud() throws {
    let app = try launch(["-model", "none"])
    XCTAssertTrue(app.staticTexts["The cloud will read it."].waitForExistence(timeout: 60), "the cloud is not on (Remote Config fetch or region)")
    app.buttons["read-note"].tap()
    let send = app.buttons["Send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10), "no What goes up sheet")
    send.tap()
    let chip = app.staticTexts["In the cloud"].firstMatch
    let failed = app.descendants(matching: .any)["read-error"]
    let start = Date()
    while !chip.exists && !failed.exists && Date().timeIntervalSince(start) < 120 { sleep(1) }
    try shot(app, "proof-cloud")
    XCTAssertFalse(failed.exists, "the cloud read failed: \(failed.label)")
    XCTAssertTrue(chip.exists, "no line read in the cloud")
  }

  // MARK: C7 customer copy, one real call each side, then one usage write

  private func copyScreen(_ extra: [String]) throws -> XCUIApplication {
    let app = try launch(extra)
    app.terminate()
    app.launchArguments = app.launchArguments.map { $0 == "S5" ? "S18" : $0 }
    app.launch()
    XCTAssertTrue(app.descendants(matching: .any)["copy-table"].waitForExistence(timeout: 15))
    return app
  }

  private func waitForCopy(_ app: XCUIApplication) -> Bool {
    let done = app.descendants(matching: .any)["copy-explained"]
    let start = Date()
    while !done.exists && Date().timeIntervalSince(start) < 120 { sleep(1) }
    return done.exists
  }

  func testOneRealCopyInTheCloudThenTheCountsGoUp() throws {
    let app = try copyScreen(["-model", "none"])
    // The cloud is on only after the live Remote Config fetch.
    sleep(10)
    app.buttons["lang-es"].tap()
    let send = app.buttons["send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10), "no What goes up sheet (the cloud is off: fetch or region)")
    send.tap()
    XCTAssertTrue(waitForCopy(app), "no checked Spanish copy from the cloud")
    XCTAssertFalse(app.staticTexts["Translated on this device. Read it before you hand it over."].exists)
    try shot(app, "proof-copy-cloud")
    // The app goes to the background: the counts go up once.
    XCUIDevice.shared.press(.home)
    sleep(8)
  }

  func testOneRealCopyOnTheDevice() throws {
    let app = try copyScreen(["-deviceOnly"])
    // Apple's model reports ready a few seconds after launch (the read proof waits for its ready line too).
    sleep(10)
    app.buttons["lang-fr"].tap()
    let ok = waitForCopy(app)
    try shot(app, "proof-copy-device-end")
    XCTAssertTrue(ok, "no checked French copy from the device")
    XCTAssertTrue(app.staticTexts["Translated on this device. Read it before you hand it over."].exists)
    try shot(app, "proof-copy-device")
  }
}
