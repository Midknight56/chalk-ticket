import XCTest

/// 22.6 (spec 16.A4 line 3336, line 814): "Include customer name" is a switch in the print or share step, off each time
/// the step opens. Settings holds no name switch.
@MainActor
final class IncludeNameTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ screen: String) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen]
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

  private func scrollTo(_ app: XCUIApplication, _ e: XCUIElement) {
    for _ in 0..<8 where !(e.exists && e.isHittable) { app.swipeUp() }
  }

  func testThePaperPrintsTheNameOnlyAfterTheSwitch() {
    let app = launch("S10")
    // The paper reads as one element, so the name is looked for in any text on screen.
    let name = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Sam Okafor'")).firstMatch
    let toggle = app.switches["include-name"]
    XCTAssertTrue(toggle.waitForExistence(timeout: 10), "no Include customer name switch on S10")
    XCTAssertEqual(toggle.value as? String, "0", "the switch starts on")
    XCTAssertFalse(name.exists, "the name shows with the switch off")
    scrollTo(app, toggle)
    toggle.switches.firstMatch.tap()
    XCTAssertTrue(name.waitForExistence(timeout: 5), "the name is not on the paper with the switch on")
    checkNoSlots(app, "S10 with name")
    shot(app, "S10-include-name")
  }

  func testTheCopyShowsTheNameOnlyAfterTheSwitch() {
    let app = launch("S10")
    let open = app.buttons["open-copy"]
    XCTAssertTrue(open.waitForExistence(timeout: 10))
    scrollTo(app, open)
    open.tap()
    let toggle = app.switches["include-name"]
    XCTAssertTrue(toggle.waitForExistence(timeout: 10), "no Include customer name switch on S18")
    XCTAssertEqual(toggle.value as? String, "0")
    XCTAssertFalse(app.staticTexts["copy-customer-name"].exists)
    toggle.switches.firstMatch.tap()
    XCTAssertEqual(app.staticTexts["copy-customer-name"].label, "Sam Okafor")
    checkNoSlots(app, "S18 with name")
    shot(app, "S18-include-name")
  }

  func testSettingsHasNoNameSwitch() {
    let app = launch("S15")
    XCTAssertTrue(app.navigationBars.firstMatch.waitForExistence(timeout: 10))
    for _ in 0..<6 { app.swipeUp() }
    XCTAssertTrue(app.buttons["delete-my-data"].exists, "the list did not reach its end")
    XCTAssertFalse(app.switches["Print the name on tickets"].exists, "Settings still holds the name switch")
    checkNoSlots(app, "S15 end")
  }

  /// S18 Share (spec C S18 controls "Print", "Share"; Platform: Same): Share opens the share sheet.
  func testTheCopyHasShare() {
    let app = launch("S10")
    let open = app.buttons["open-copy"]
    XCTAssertTrue(open.waitForExistence(timeout: 10))
    scrollTo(app, open)
    open.tap()
    let share = app.buttons["share-copy"]
    XCTAssertTrue(share.waitForExistence(timeout: 10), "no Share control on S18")
    share.tap()
    XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 10), "Share did not open the share sheet")
    shot(app, "S18-share")
  }
}

