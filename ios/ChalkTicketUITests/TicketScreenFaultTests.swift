import XCTest

@MainActor
final class TicketScreenFaultTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func launch(_ screen: String) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen, "-AppleLanguages", "(en)", "-AppleLocale", "en_CA"]
    app.launch()
    return app
  }

  func testMoreActionsSharesTheTicketTitleRow() throws {
    let app = launch("S4")
    let title = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH 'Ticket '")).firstMatch
    let more = app.buttons.matching(NSPredicate(format: "label == 'More' AND identifier != 'tab.more'")).firstMatch
    XCTAssertTrue(title.waitForExistence(timeout: 10))
    XCTAssertTrue(more.exists)
    try attachWindowScreenshot("Ticket title and More actions", of: app, to: self)

    let titleFrame = title.frame
    let moreFrame = more.frame
    XCTAssertTrue((titleFrame.minY...titleFrame.maxY).contains(moreFrame.midY),
                  "More actions center y \(moreFrame.midY) is outside the ticket title row \(titleFrame).")
    XCTAssertGreaterThanOrEqual(moreFrame.minX, titleFrame.maxX)
    XCTAssertTrue(app.windows.firstMatch.frame.contains(moreFrame))
  }

  func testCompareOpensAtTheTopFromAScrolledTicket() throws {
    let app = launch("S8")
    let firstGroup = app.staticTexts["Changed"]
    XCTAssertTrue(firstGroup.waitForExistence(timeout: 10))
    let top = firstGroup.frame.minY
    app.buttons["back"].tap()

    let scroll = app.scrollViews.firstMatch
    let garment = scroll.staticTexts["Green silk, take in"]
    XCTAssertTrue(garment.waitForExistence(timeout: 10))
    let start = garment.frame.minY
    let compare = scroll.buttons["Compare"]
    scroll.swipeUp()
    reach(app, compare)
    XCTAssertTrue(compare.isHittable, "Compare is unreachable on the ticket.")
    XCTAssertLessThan(garment.frame.minY, start, "The source ticket did not scroll.")
    compare.tap()

    let title = app.staticTexts["Compare"]
    XCTAssertTrue(title.waitForExistence(timeout: 10))
    try attachWindowScreenshot("Compare after scrolling the ticket", of: app, to: self)
    XCTAssertTrue(app.windows.firstMatch.frame.contains(title.frame), "The Compare title is clipped.")
    XCTAssertTrue(firstGroup.isHittable, "The first comparison group is off screen.")
    XCTAssertEqual(firstGroup.frame.minY, top, accuracy: 2, "Compare kept the ticket's scroll position.")
  }

  func testCompareStartsLineNamesWithACapital() throws {
    let app = launch("S8")
    let rows = app.staticTexts.matching(NSPredicate(
      format: "label BEGINSWITH[c] 'Take in the bust' OR label BEGINSWITH[c] 'Shorten the hem'"
    ))
    XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 10))
    try attachWindowScreenshot("Compare line names", of: app, to: self)

    let labels = rows.allElementsBoundByIndex.map(\.label)
    XCTAssertEqual(labels.count, 2, "Expected the seeded bust and hem rows.")
    for label in labels {
      XCTAssertTrue(label.hasPrefix("Take in the bust") || label.hasPrefix("Shorten the hem"),
                    "Compare line starts with a lowercase operation: \(label)")
    }
  }

  func testPaperStartsPartHeadingsWithACapital() throws {
    let app = launch("S10o")
    let sheet = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'take in the bust'")).firstMatch
    XCTAssertTrue(sheet.waitForExistence(timeout: 10))
    try attachWindowScreenshot("Paper part headings", of: app, to: self)

    // The paper exposes all of its text as a combined accessibility label.
    let labels = sheet.label.split(whereSeparator: { $0 == "," || $0.isNewline })
      .map { $0.trimmingCharacters(in: .whitespaces) }
    for part in ["Bust", "Hem"] {
      XCTAssertTrue(labels.contains(part), "Expected the part heading \(part) in \(sheet.label).")
    }
  }
}
