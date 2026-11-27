import XCTest

/// 22.7 (spec 5c "Other failures", lines 1409 to 1414): each device read failure says its own sentence, with its way on.
@MainActor
final class FailWordsTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func read(_ kind: String, _ extra: [String] = []) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", "S5", "-fakeModel", "-model", "device", "-readFail", kind] + extra
    app.launch()
    let button = app.buttons["read-note"]
    XCTAssertTrue(button.waitForExistence(timeout: 15))
    button.tap()
    return app
  }

  private func shot(_ app: XCUIApplication, _ name: String) {
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
  }

  private func error(_ app: XCUIApplication) -> XCUIElement {
    let e = app.descendants(matching: .any)["read-error"].firstMatch
    XCTAssertTrue(e.waitForExistence(timeout: 20), "no read error")
    return e
  }

  func testAPhoneAtItsLimitOffersLinesByHandAndNoCloudInDeviceOnly() {
    let app = read("device_quota", ["-deviceOnly"])
    XCTAssertTrue(error(app).label.contains("This device has read all it can for now."))
    XCTAssertTrue(app.buttons["by-hand"].exists)
    XCTAssertFalse(app.buttons["use-cloud"].exists, "Use the cloud shows in Device model only")
    checkNoSlots(app, "S6 device quota")
    shot(app, "S6-device-quota")
    app.buttons["by-hand"].tap()
    XCTAssertTrue(app.buttons["add-to-note"].waitForExistence(timeout: 5), "Add lines by hand did not open the line editor")
  }

  func testAMissingModelOffersOpen() {
    let app = read("device_missing", ["-deviceOnly"])
    XCTAssertTrue(error(app).label.contains("The model is not ready on this device."))
    let open = app.buttons["open-model"]
    XCTAssertTrue(open.exists)
    checkNoSlots(app, "S6 device missing")
    shot(app, "S6-device-missing")
  }

  func testABusyPhoneSaysTryAgainInAMinute() {
    let app = read("device_busy", ["-deviceOnly"])
    XCTAssertTrue(error(app).label.contains("This device is busy. Try again in a minute."))
    checkNoSlots(app, "S6 device busy")
  }
}
