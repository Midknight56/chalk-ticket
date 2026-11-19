import XCTest

/// 24.1 (T-48, spec 9a): "Hold to approve" needs a press held 1.2 seconds. Let go at 1.0 s: no version. Held longer: the
/// paper of the new version. One version per press is HoldToApproveTests (UI runs keep earlier versions of the seed).
@MainActor
final class HoldToApproveUITests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch() -> (XCUIApplication, XCUIElement) {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", "S9"]
    app.launch()
    let hold = app.descendants(matching: .any)["hold-approve"].firstMatch
    XCTAssertTrue(hold.waitForExistence(timeout: 15), "no Hold to approve")
    // The seeded hem waits for Cut or Turn up; until then Hold to approve is off.
    app.buttons["Cut"].firstMatch.tap()
    for _ in 0..<8 where !hold.isHittable { app.swipeUp() }
    return (app, hold)
  }

  func testLetGoAtOneSecondGivesNoVersion() {
    let (app, hold) = launch()
    hold.press(forDuration: 1.0)
    sleep(2)
    XCTAssertTrue(hold.exists, "a 1.0 s press left the approve screen")
    XCTAssertFalse(app.buttons["print"].exists, "a 1.0 s press made the paper")
  }

  func testHeldLongerGivesThePaperOfTheNewVersion() {
    let (app, hold) = launch()
    hold.press(forDuration: 1.6)
    XCTAssertTrue(app.buttons["print"].waitForExistence(timeout: 10), "a held press made no paper")
    XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label MATCHES '.*v[0-9]+ · .*'")).firstMatch.exists, "no version line")
    checkNoSlots(app, "S10 after hold")
  }
}
