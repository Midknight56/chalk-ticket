import XCTest

@MainActor
final class JudgePathUITests: XCTestCase {
  private func launch(_ screen: String) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen, "-fakeModel", "-model", "none", "-AppleLanguages", "(en)"]
    app.launch()
    return app
  }

  func testReadConsentDescribesThePossibleRetryInWords() {
    let app = launch("S5")
    let read = app.buttons["read-note"]
    guard read.waitForExistence(timeout: 10) else { return XCTFail("Read note did not appear.") }
    read.tap()
    let repair = app.staticTexts["payload-repair"]
    guard repair.waitForExistence(timeout: 10) else { return XCTFail("The possible retry did not appear.") }
    XCTAssertFalse(repair.label.contains("{N}"))
    XCTAssertFalse(repair.label.contains("{LIST}"))
    XCTAssertTrue(repair.label.contains("each quote the model wrote that is not in the note"))
  }

  func testAboutShowsPlainUsageLabels() {
    let app = launch("S16")
    let names = app.descendants(matching: .any)["usage-names"]
    XCTAssertTrue(names.waitForExistence(timeout: 10))
    XCTAssertFalse(app.staticTexts["note_read_start"].exists)
    XCTAssertTrue(app.staticTexts["Started reading a note"].exists)
  }

  func testNotePreviewsTheCurrentCloudRequestBeforeSending() {
    let app = launch("S5")
    let link = app.buttons["See what goes up."]
    guard link.waitForExistence(timeout: 10) else { return XCTFail("The cloud note has no preview link.") }
    link.tap()
    let payload = app.staticTexts["payload"]
    guard payload.waitForExistence(timeout: 10) else { return XCTFail("The pending request did not appear.") }
    let preview = payload.label
    XCTAssertTrue(preview.contains("sleeves up 1.5 both, keep buttons"))
    XCTAssertFalse(app.buttons["send"].exists)
    app.buttons["Done"].tap()

    let read = app.buttons["read-note"]
    XCTAssertTrue(read.waitForExistence(timeout: 10))
    read.tap()
    XCTAssertTrue(app.buttons["send"].waitForExistence(timeout: 10))
    XCTAssertEqual(payload.label, preview)
  }

  func testPaperShowsTheShortCodeWithoutTheInternalID() {
    let app = launch("S10")
    let paper = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "Approved")).firstMatch
    guard paper.waitForExistence(timeout: 10) else { return XCTFail("The approved ticket did not appear.") }
    XCTAssertNil(paper.label.range(of: #"\b[0-9A-HJKMNP-TV-Z]{26}\b"#, options: .regularExpression))
    XCTAssertTrue(paper.label.contains("Second reader: off"))
  }

  func testCompareShowsEachUnitOnce() {
    let app = launch("S8")
    XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "4 cm, now 5 cm"))
      .firstMatch.waitForExistence(timeout: 10))
  }
}
