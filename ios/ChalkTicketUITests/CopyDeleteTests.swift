import XCTest

/// S18 customer copy on the scripted model, and Delete my data with its two confirms.
@MainActor
final class CopyDeleteTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ screen: String, _ extra: [String] = []) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen] + extra
    app.launch()
    XCTAssertTrue(waitForBars(app))
    return app
  }

  private func shot(_ app: XCUIApplication, _ name: String) {
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
  }

  private func scrollTo(_ app: XCUIApplication, _ e: XCUIElement) { reach(app, e) }

  func testTheCopyOpensFromThePaperAndShowsTheSpanishCopy() {
    let app = launch("S10", ["-fakeModel", "-model", "none"])
    let open = app.buttons["open-copy"]
    XCTAssertTrue(open.waitForExistence(timeout: 10))
    scrollTo(app, open)
    open.tap()
    XCTAssertTrue(app.descendants(matching: .any)["copy-table"].waitForExistence(timeout: 10))
    checkNoSlots(app, "S18 English")
    shot(app, "S18-english")
    // 22.1: the English copy is the original, so it carries no check line.
    XCTAssertFalse(app.descendants(matching: .any)["copy-check"].exists)
    app.buttons["lang-es"].tap()
    let send = app.buttons["send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10), "no What goes up sheet before the cloud call")
    send.tap()
    XCTAssertTrue(app.descendants(matching: .any)["copy-explained"].waitForExistence(timeout: 15))
    // 22.1: no person has reviewed the Spanish table yet, so the card and the screen both say so.
    XCTAssertEqual(app.staticTexts["copy-check"].label, "Revise esta traducción.")
    XCTAssertTrue(app.descendants(matching: .any)["copy-check-screen"].exists)
    checkNoSlots(app, "S18 Spanish")
    shot(app, "S18-spanish")
  }

  func testCustomerCopyShowsTheTranslationInPlainText() {
    let app = launch("S18", ["-fakeModel", "-model", "none", "-markedAnswer"])
    let spanish = app.buttons["lang-es"]
    XCTAssertTrue(spanish.waitForExistence(timeout: 10))
    spanish.tap()
    let send = app.buttons["send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10))
    send.tap()

    let translation = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "Acortar largo de la manga")).firstMatch
    XCTAssertTrue(translation.waitForExistence(timeout: 15))
    if let d = ProcessInfo.processInfo.environment["PICS"], !d.isEmpty { try? app.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: d).appending(path: "answer.png")) }
    XCTAssertEqual(translation.label, "Acortar largo de la manga, ambos: 1 cm.")
  }

  /// The shared English words, read from the repo's own table, so this follows any change to the shared value.
  private func shared(_ key: String) -> String {
    let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appending(path: "../../shared/rules/strings.en.json")
    let table = (try? JSONSerialization.jsonObject(with: Data(contentsOf: url))) as? [String: Any]
    return table?[key] as? String ?? "missing \(key)"
  }

  /// 22.2 (spec 16.A6, line 3418): only the explanation can fail. The fixed translated table stays and the line says so.
  func testAFailedExplanationKeepsTheTranslatedTable() {
    let app = launch("S10", ["-fakeModel", "-model", "none", "-copyFail"])
    let open = app.buttons["open-copy"]
    XCTAssertTrue(open.waitForExistence(timeout: 10))
    scrollTo(app, open)
    open.tap()
    XCTAssertTrue(app.descendants(matching: .any)["copy-table"].waitForExistence(timeout: 10))
    app.buttons["lang-es"].tap()
    let send = app.buttons["send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10))
    send.tap()
    let failed = app.staticTexts["copy-failed"]
    XCTAssertTrue(failed.waitForExistence(timeout: 15), "no failed line")
    XCTAssertEqual(failed.label, shared("s18.failed").replacingOccurrences(of: "{language}", with: "Spanish"))
    XCTAssertFalse(failed.label.contains("{"), "a slot was left unfilled")
    XCTAssertTrue(app.descendants(matching: .any)["copy-table"].exists, "the fixed translated table went away")
    XCTAssertEqual(app.staticTexts["copy-check"].label, "Revise esta traducción.")
    checkNoSlots(app, "S18 explanation failed")
    shot(app, "S18-explain-failed")
  }

  /// 22.5 (spec 16.A7, line 3443): with customers on, the backup warns, and the file is saved only after a yes.
  func testABackupWithCustomersWarnsAndAsksFirst() {
    let app = launch("S15")
    XCTAssertTrue(app.navigationBars.firstMatch.waitForExistence(timeout: 10))
    let words = shared("s15.backupCustomersWarn")
    let toggle = app.switches[shared("s15.backupCustomers")]
    scrollTo(app, toggle)
    XCTAssertFalse(app.staticTexts["backup-customers-warn"].exists, "a warning with customers off")
    toggle.switches.firstMatch.tap()
    let warn = app.staticTexts["backup-customers-warn"]
    XCTAssertTrue(warn.waitForExistence(timeout: 5))
    XCTAssertEqual(warn.label, words)
    app.buttons["backup-save"].tap()
    let alert = app.alerts.firstMatch
    XCTAssertTrue(alert.waitForExistence(timeout: 5), "the file saver opened with no yes")
    XCTAssertTrue(alert.staticTexts[words].exists)
    checkNoSlots(app, "S15 backup ask")
    shot(app, "S15-backup-customers-ask")
    alert.buttons[shared("common.cancel")].tap()
    XCTAssertFalse(app.navigationBars["Save"].waitForExistence(timeout: 2), "Cancel still saved")
  }

  func testDeleteMyDataAsksTwiceThenShowsTheFirstRun() {
    let app = launch("S15")
    let delete = app.buttons["delete-my-data"]
    // The Settings list is drawn as it scrolls: the delete row lies below the backup rows.
    XCTAssertTrue(app.navigationBars.firstMatch.waitForExistence(timeout: 10))
    scrollTo(app, delete)
    XCTAssertTrue(delete.exists)
    checkNoSlots(app, "S15")
    shot(app, "S15-delete")
    delete.tap()
    let alert = app.alerts.firstMatch
    XCTAssertTrue(alert.waitForExistence(timeout: 5))
    shot(app, "S15-delete-ask1")
    alert.buttons["Delete my data"].tap()
    let field = app.textFields["delete-typed"]
    XCTAssertTrue(field.waitForExistence(timeout: 5))
    let confirm = app.buttons["delete-confirm"]
    XCTAssertFalse(confirm.isEnabled)
    field.tap()
    field.typeText("DELETE")
    XCTAssertTrue(confirm.isEnabled)
    checkNoSlots(app, "S15 delete type")
    shot(app, "S15-delete-ask2")
    confirm.tap()
    XCTAssertTrue(app.buttons["Skip"].waitForExistence(timeout: 10), "the first run tour did not come back")
    XCTAssertFalse(app.otherElements["tab-bar"].exists)
    checkNoSlots(app, "S1 after delete")
    shot(app, "S01-after-delete")
  }

  func testAboutListsTheUsageLabels() {
    let app = launch("S16")
    let names = app.descendants(matching: .any)["usage-names"]
    XCTAssertTrue(names.waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["Started the tour"].exists)
    scrollTo(app, app.staticTexts["Declined to send a cloud request"])
    XCTAssertTrue(app.staticTexts["Declined to send a cloud request"].exists)
    shot(app, "S16-usage")
  }
}
