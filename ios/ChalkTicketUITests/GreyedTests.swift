import XCTest

/// A greyed main button never leaves the tailor guessing: the reason sits under it, and a tap on the greyed button
/// opens or points to the place to act.
@MainActor
final class GreyedTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ screen: String, _ extra: [String] = []) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen] + extra
    app.launch()
    XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 15))
    return app
  }

  private func shot(_ app: XCUIApplication, _ name: String) {
    checkNoSlots(app, name)
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
  }

  func testAnEmptyNoteSaysWhyAndTheGreyedReadOpensTheNoteBox() {
    let app = launch("S5e", ["-model", "device"])
    let read = app.buttons["read-note"]
    XCTAssertTrue(read.waitForExistence(timeout: 10))
    XCTAssertFalse(read.isEnabled)
    XCTAssertTrue(app.descendants(matching: .any)["why"].exists, "the greyed Read note gives no reason")
    shot(app, "S05-greyed")
    XCTAssertEqual(app.keyboards.count, 0)
    read.tap()
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "a tap on the greyed Read note does not open the note box")
  }

  func testRedPinsSayWhyAndTheGreyedConfirmPointsToThePin() {
    let app = launch("S6")
    let confirm = app.buttons["confirm-lines"]
    XCTAssertTrue(confirm.waitForExistence(timeout: 10))
    for _ in 0..<4 { app.swipeUp(velocity: .fast) }
    XCTAssertFalse(confirm.isEnabled)
    XCTAssertTrue(app.buttons["why"].exists, "the red pins reason is not a button to the pin")
    XCTAssertEqual(app.buttons["why"].label.contains("Answer the red pins first."), true)
    confirm.tap()
    let pointed = app.descendants(matching: .any).matching(NSPredicate(format: "value == 'pointed'")).firstMatch
    XCTAssertTrue(pointed.waitForExistence(timeout: 3), "a tap on the greyed Confirm lines does not point to a red pin")
    XCTAssertTrue(pointed.isHittable, "the pin it points to is off the screen")
    shot(app, "S06-greyed-pointed")
  }

  func testNoLinesSayWhyAndTheGreyedConfirmOpensANewLine() {
    let app = launch("S6e")
    let confirm = app.buttons["confirm-lines"]
    XCTAssertTrue(confirm.waitForExistence(timeout: 10))
    XCTAssertFalse(confirm.isEnabled)
    XCTAssertTrue(app.buttons["why"].exists, "the greyed Confirm lines gives no reason")
    shot(app, "S06-greyed-empty")
    confirm.tap()
    XCTAssertTrue(app.navigationBars["Line"].waitForExistence(timeout: 5), "a tap on the greyed Confirm lines does not open a new line")
  }

  func testAnOutOfDatePaperSaysWhyUnderThePrint() {
    let app = launch("S10o")
    let print = app.buttons["print"]
    XCTAssertTrue(print.waitForExistence(timeout: 10))
    XCTAssertFalse(print.isEnabled)
    for _ in 0..<4 { app.swipeUp(velocity: .fast) }
    let why = app.staticTexts["why"]
    XCTAssertTrue(why.exists, "the greyed Print gives no reason near it")
    XCTAssertTrue(why.isHittable)
    shot(app, "S10-greyed")
  }
}
