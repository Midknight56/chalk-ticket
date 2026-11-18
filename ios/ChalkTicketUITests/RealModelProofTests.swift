import XCTest

/// One real read on Apple's device model and one real read in the cloud, through the real screens. It runs only when
/// the App Check debug token is in this test's environment (`TEST_RUNNER_FIRAAppCheckDebugToken`), so a normal test
/// run spends no cloud call. The token goes to the app through its environment only.
@MainActor
final class RealModelProofTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private var token: String? { ProcessInfo.processInfo.environment["FIRAAppCheckDebugToken"] }

  private func launch(_ extra: [String]) throws -> XCUIApplication {
    guard let token, !token.isEmpty else { throw XCTSkip("no App Check debug token in the environment") }
    let app = XCUIApplication()
    app.launchEnvironment["FIRAAppCheckDebugToken"] = token
    app.launchArguments = ["-seed", "-screen", "S5", "-realModel", "-AppleLocale", "en_CA", "-AppleLanguages", "(en)"] + extra
    app.launch()
    XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 15))
    return app
  }

  private func shot(_ app: XCUIApplication, _ name: String) {
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
  }

  func testOneRealReadOnTheDevice() throws {
    let app = try launch([])
    XCTAssertTrue(app.staticTexts["This device will read it."].waitForExistence(timeout: 10), "the device model is not ready")
    app.buttons["read-note"].tap()
    let chip = app.staticTexts["On this device"].firstMatch
    let failed = app.descendants(matching: .any)["read-error"]
    let start = Date()
    while !chip.exists && !failed.exists && Date().timeIntervalSince(start) < 120 { sleep(1) }
    shot(app, "proof-device")
    XCTAssertFalse(failed.exists, "the device read failed: \(failed.label)")
    XCTAssertTrue(chip.exists, "no line read on this device")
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
    shot(app, "proof-cloud")
    XCTAssertFalse(failed.exists, "the cloud read failed: \(failed.label)")
    XCTAssertTrue(chip.exists, "no line read in the cloud")
  }
}
