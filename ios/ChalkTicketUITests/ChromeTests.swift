import XCTest

/// The kit's frame: Back is an arrow and the word, the tab bar is the kit's (not the system's), and swipe back still works.
@MainActor
final class ChromeTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ screen: String?) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed"] + (screen.map { ["-screen", $0] } ?? [])
    app.launch()
    XCTAssertTrue(waitForBars(app), "no bar on \(screen ?? "Queue")")
    return app
  }

  func testBackShowsTheWord() {
    let app = launch("S9")
    let back = app.buttons["back"]
    XCTAssertTrue(back.waitForExistence(timeout: 10), "no Back button")
    XCTAssertEqual(back.label, "Back")
  }

  func testTheTabBarIsTheKitOne() {
    let app = launch(nil)
    XCTAssertEqual(app.tabBars.count, 0, "the system tab bar is still there")
    XCTAssertTrue(app.otherElements["tab-bar"].exists, "no kit tab bar")
    for name in ["queue", "prices", "more"] {
      XCTAssertTrue(app.buttons["tab.\(name)"].exists, "no tab.\(name)")
    }
    XCTAssertTrue(app.buttons["tab.queue"].isSelected)
    app.buttons["tab.prices"].tap()
    XCTAssertTrue(app.buttons["tab.prices"].isSelected)
    XCTAssertFalse(app.buttons["tab.queue"].isSelected)
  }

  func testSwipeBackStillWorks() {
    let app = launch("S9")
    let hold = app.descendants(matching: .any)["hold-approve"]
    XCTAssertTrue(hold.waitForExistence(timeout: 10), "not on Approve")
    let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.0, dy: 0.5))
    from.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.5)))
    let gone = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in !hold.exists }, object: nil)
    XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 10), .completed, "a swipe from the edge did not go back")
  }

  func testTheBackButtonGoesBack() {
    let app = launch("S9")
    let hold = app.descendants(matching: .any)["hold-approve"]
    XCTAssertTrue(hold.waitForExistence(timeout: 10))
    app.buttons["back"].tap()
    let gone = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in !hold.exists }, object: nil)
    XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 10), .completed, "Back did not go back")
  }
}
