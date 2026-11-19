import XCTest

/// 22.3 (spec 16.A6, lines 3380 to 3382): the price import review shows every nonempty line of the list, and a row whose
/// price needs a pick starts with Keep off.
@MainActor
final class ImportLinesTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  func testTheReviewShowsEveryLineAndAPriceToPickStartsOff() {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", "S13p"]
    app.launch()
    let first = app.descendants(matching: .any)["found:0"]
    XCTAssertTrue(first.waitForExistence(timeout: 15))
    XCTAssertEqual(app.staticTexts["import-heading:0"].label, "Alterations")
    let skipped = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'import-skipped:'")).firstMatch
    XCTAssertTrue(skipped.exists, "no Not imported line")
    XCTAssertTrue(skipped.label.contains("Open 9 to 5") && skipped.label.contains("Not imported."), skipped.label)
    // "Hem trousers ........ $15" is a plain price; the waist rows hold two numbers, so their price needs a pick.
    XCTAssertEqual(first.switches.firstMatch.value as? String, "1")
    XCTAssertEqual(app.descendants(matching: .any)["found:1"].switches.firstMatch.value as? String, "0")
    checkNoSlots(app, "S13 import review")
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = "S13-import-lines"
    a.lifetime = .keepAlways
    add(a)
  }
}
