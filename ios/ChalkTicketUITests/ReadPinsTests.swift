import XCTest

@MainActor
final class ReadPinsTests: XCTestCase {
  private let unread = "Not all of this was read."
  private let reading = "Reading part 1 of 1"

  private func read(_ flags: [String]) throws -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-fakeModel", "-model", "device", "-AppleLanguages", "(en)"] + flags
    app.launch()

    let new = app.buttons["New ticket"].firstMatch
    try require(new)
    new.tap()
    let garment = app.buttons["Trousers"]
    try require(garment)
    garment.tap()
    let write = app.buttons["Save and write the note"]
    try require(write)
    write.tap()

    let note = app.textViews.firstMatch
    try require(note)
    note.tap()
    note.typeText("Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.")
    try require(app.staticTexts["This device will read it."])
    let start = app.buttons["read-note"]
    try require(start)
    start.tap()
    return app
  }

  private func require(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) throws {
    _ = try XCTUnwrap(element.waitForExistence(timeout: 10) ? element : nil, "Missing \(element)", file: file, line: line)
  }

  private func pins(_ app: XCUIApplication) -> XCUIElementQuery {
    app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", unread))
  }

  private func footer(_ app: XCUIApplication) -> XCUIElementQuery {
    app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", ".*pins? left.*"))
  }

  private func assertAllUnread(_ app: XCUIApplication, screenshot: String) throws {
    try attachWindowScreenshot(screenshot, of: app, to: self)
    XCTAssertFalse(app.staticTexts[reading].exists)
    XCTAssertEqual(pins(app).count, 3, "All three parts should be marked unread")
    XCTAssertEqual(footer(app).firstMatch.label, "0 lines. 3 pins left. 0 dropped.")
  }

  func testDuringReadHasOnlyReadingLineAndStopShowsAllUnreadParts() throws {
    let app = try read(["-slowRead"])
    let progress = app.descendants(matching: .any)["read-progress"].firstMatch
    try require(progress)
    try attachWindowScreenshot("Reading", of: app, to: self)
    XCTAssertTrue(app.staticTexts[reading].firstMatch.exists)
    XCTAssertEqual(pins(app).count, 0, "Unread pins appear while the read runs")
    XCTAssertEqual(footer(app).count, 0, "The pins left count appears while the read runs")
    XCTAssertFalse(app.buttons["confirm-lines"].isEnabled)

    app.buttons["Stop reading"].tap()
    XCTAssertTrue(progress.waitForNonExistence(timeout: 10))
    try assertAllUnread(app, screenshot: "Stopped")
  }

  func testFailureShowsAllUnreadParts() throws {
    let app = try read(["-readFail", "other"])
    try require(app.descendants(matching: .any)["read-error"].firstMatch)
    try assertAllUnread(app, screenshot: "Failed")
  }

  func testTimeoutShowsAllUnreadParts() throws {
    let app = try read(["-readFail", "timeout"])
    let error = app.descendants(matching: .any)["read-error"].firstMatch
    try require(error)
    try assertAllUnread(app, screenshot: "Timed out")
    XCTAssertTrue(error.label.contains("This sentence was not read."))
  }

  func testCompletedReadOnlyMarksPartsTheModelMissed() throws {
    let app = try read([])
    let lines = app.descendants(matching: .any).matching(identifier: "line-card")
    try require(lines.firstMatch)
    try attachWindowScreenshot("Completed", of: app, to: self)
    XCTAssertFalse(app.staticTexts[reading].exists)
    XCTAssertFalse(app.descendants(matching: .any)["read-error"].firstMatch.exists)
    XCTAssertEqual(lines.count, 2)
    XCTAssertEqual(pins(app).count, 1)
    XCTAssertTrue(lines.element(boundBy: 0).staticTexts.matching(
      NSPredicate(format: "label BEGINSWITH %@", "“Take in waist 2 cm")).firstMatch.exists)
    XCTAssertTrue(lines.element(boundBy: 1).staticTexts.matching(
      NSPredicate(format: "label BEGINSWITH %@", "“Shorten left leg 1.5 cm")).firstMatch.exists)
  }
}
