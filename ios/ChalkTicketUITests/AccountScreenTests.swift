import XCTest

/// S15 Account with the demo linker (`-fakeLinker`, debug only): signed out it offers Link this shop, Use an existing
/// shop and Sign in with Apple; signed in (`-signedIn <email>`) it shows the masked email and Sign out, and no link
/// buttons.
@MainActor
final class AccountScreenTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ extra: [String]) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", "S15", "-fakeLinker"] + extra
    app.launch()
    XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 15))
    return app
  }

  private func find(_ app: XCUIApplication, _ element: XCUIElement) -> Bool {
    for _ in 0..<8 {
      if element.exists { return true }
      app.swipeUp()
    }
    return element.exists
  }

  private func shot(_ app: XCUIApplication, _ name: String) {
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
  }

  func testSignedOutOffersLinkUseExistingAndApple() {
    let app = launch([])
    XCTAssertTrue(find(app, app.buttons["s15:link"]), "no Link this shop")
    XCTAssertEqual(app.buttons["s15:link"].label, "Link this shop")
    XCTAssertTrue(app.buttons["Use an existing shop"].exists, "no Use an existing shop")
    XCTAssertTrue(app.buttons["s15:apple"].exists, "no Sign in with Apple")
    XCTAssertFalse(app.buttons["s15:signOut"].exists)
    XCTAssertFalse(app.staticTexts["s15:linked"].exists)
    shot(app, "S15-signed-out")
  }

  func testSignedInShowsTheMaskedEmailAndSignOut() {
    let app = launch(["-signedIn", "tailor@example.com"])
    XCTAssertTrue(find(app, app.buttons["s15:signOut"]), "no Sign out")
    let linked = app.staticTexts["s15:linked"]
    XCTAssertTrue(linked.exists, "no linked email")
    XCTAssertEqual(linked.label, "t…@example.com")
    XCTAssertFalse(app.buttons["s15:link"].exists)
    XCTAssertFalse(app.buttons["Use an existing shop"].exists)
    XCTAssertFalse(app.buttons["s15:apple"].exists)
    shot(app, "S15-signed-in")
  }
}
