import HybridKitTesting
import XCTest

extension XCTestCase {
  /// No string slot left unfilled ("{language}") on the screen in front: every label, value and placeholder it shows.
  @MainActor
  func checkNoSlots(_ app: XCUIApplication, _ screen: String, file: StaticString = #filePath, line: UInt = #line) {
    let all = app.descendants(matching: .any).allElementsBoundByIndex
    let texts = all.flatMap { [$0.label, ($0.value as? String) ?? "", $0.placeholderValue ?? ""] }
    XCTAssertEqual(UnfilledSlots.faults(texts, screen: screen), [], file: file, line: line)
  }

  /// The app is on screen: its tab bar, or the pinned action bar on the screens that hide the tab bar.
  @MainActor
  func waitForBars(_ app: XCUIApplication, timeout: TimeInterval = 15) -> Bool {
    let tabs = app.otherElements["tab-bar"], pinned = app.otherElements["pinned-bar"]
    let seen = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in tabs.exists || pinned.exists }, object: nil)
    return XCTWaiter().wait(for: [seen], timeout: timeout) == .completed
  }

  /// Scrolls until the element is on screen and fully above the pinned action bar (when the screen has one), so a tap
  /// lands on it and not on the bar.
  @MainActor
  func reach(_ app: XCUIApplication, _ e: XCUIElement) {
    let pinned = app.otherElements["pinned-bar"]
    func clear() -> Bool {
      guard e.exists, e.isHittable else { return false }
      return !pinned.exists || e.frame.maxY <= pinned.frame.minY
    }
    for _ in 0..<8 where !clear() { app.swipeUp() }
  }
}
