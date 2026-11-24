import XCTest

/// Every screen scrolled to its end: the last control sits fully above the floating tab bar, or above the pinned action
/// bar on the screens that have one (no tab bar there).
@MainActor
final class BottomBarTests: XCTestCase {
  override func setUp() { continueAfterFailure = false }

  private func check(_ screen: String, file: StaticString = #filePath, line: UInt = #line) {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-screen", screen]
    app.launch()
    let tabs = app.otherElements["tab-bar"]
    let pinned = app.otherElements["pinned-bar"]
    XCTAssertTrue(waitForBars(app), "\(screen): no tab bar or pinned bar", file: file, line: line)
    sleep(2)
    let bar = tabs.exists ? tabs : pinned
    checkNoSlots(app, screen, file: file, line: line)
    for _ in 0..<6 { app.swipeUp(velocity: .fast) }
    sleep(2)
    let barButtons = bar.buttons.allElementsBoundByIndex.map { $0.frame }
    let barFrame = bar.frame
    let height = app.windows.firstMatch.frame.height
    let controls = (app.buttons.allElementsBoundByIndex + app.switches.allElementsBoundByIndex + app.textFields.allElementsBoundByIndex)
      .filter { $0.exists }
      .map { ($0.label, $0.frame) }
      .filter { _, f in !f.isEmpty && f.minY < height && !barButtons.contains(f) && !barFrame.contains(CGPoint(x: f.midX, y: f.midY)) }
    guard let last = controls.max(by: { $0.1.maxY < $1.1.maxY }) else { return XCTFail("\(screen): no controls", file: file, line: line) }
    let shot = XCTAttachment(screenshot: app.screenshot())
    shot.name = "\(screen)-bottom"
    shot.lifetime = .keepAlways
    add(shot)
    XCTAssertLessThanOrEqual(last.1.maxY, barFrame.minY,
                             "\(screen): \"\(last.0)\" ends at \(last.1.maxY), under the bar from \(barFrame.minY)", file: file, line: line)
  }

  func testQueue() { check("S2") }
  func testTicket() { check("S4") }
  func testNote() { check("S5") }
  func testReview() { check("S6") }
  func testCompare() { check("S8") }
  func testApprove() { check("S9") }
  func testPaper() { check("S10") }
  func testPaperOutOfDate() { check("S10o") }
  func testPickup() { check("S11") }
  func testHistory() { check("S12") }
  func testPrices() { check("S13") }
  func testSettings() { check("S15") }
  func testAbout() { check("S16") }
  func testCustomers() { check("S19") }
}
