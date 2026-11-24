import XCTest

/// Every tab at the largest accessibility text size in dark mode (run on the iPhone SE size simulator): no text cut off
/// or over other text, no button under 44 points, no control without a name, and no button below the screen that a
/// swipe cannot bring up.
@MainActor
final class AccessibilityWalkTests: XCTestCase {
  let app = XCUIApplication()
  static let launch = ["-seed", "-fakeModel"]

  func testEveryTabAtTheLargestTextInDarkMode() throws {
    XCUIDevice.shared.appearance = .dark
    defer { XCUIDevice.shared.appearance = .light }
    app.launchArguments = Self.launch + ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
    app.launch()
    let tabs = tabNames()
    XCTAssertGreaterThan(tabs.count, 1, app.debugDescription)
    var faults: [String] = []
    for tab in tabs {
      let button = tabButton(tab)
      XCTAssertTrue(button.waitForExistence(timeout: 8), tab)
      button.tap()
      sleep(1)
      faults += check(tab)
    }
    XCTAssertEqual(faults, [])
  }

  /// Screens one tap under a tab, by the words on the tab and on the button.
  static let deeper = [["Queue", "New ticket"], ["Prices", "Add price"], ["More", "History"]]

  func testScreensUnderTheTabsAtTheLargestTextInDarkMode() throws {
    XCUIDevice.shared.appearance = .dark
    defer { XCUIDevice.shared.appearance = .light }
    app.launchArguments = Self.launch + ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
    var faults: [String] = []
    for path in Self.deeper {
      app.launch()
      let tab = app.buttons.matching(NSPredicate(format: "label == %@", path[0])).allElementsBoundByIndex
        .max { $0.frame.minY < $1.frame.minY }
      XCTAssertNotNil(tab, path[0])
      tab?.tap()
      let button = app.buttons[path[1]].firstMatch
      XCTAssertTrue(button.waitForExistence(timeout: 8), path.joined(separator: " > "))
      for _ in 0..<4 where !hit(button) { app.swipeUp() }
      button.tap()
      sleep(1)
      faults += check(path.joined(separator: " > "))
      app.terminate()
    }
    XCTAssertEqual(faults, [])
  }

  private func check(_ screen: String) -> [String] {
    var faults: [String] = []
    let window = app.windows.firstMatch.frame
    let tabs = tabNames()
    let barTop = tabs.map { tabButton($0).frame.minY }.min() ?? window.maxY
    let buttons = app.buttons.allElementsBoundByIndex.filter(\.exists)
    // A top bar button keeps the system's size; Apple's hit region audit below checks it can be tapped.
    let bar = app.navigationBars.firstMatch.exists ? app.navigationBars.firstMatch.frame : .null
    for b in buttons where hit(b) {
      let f = b.frame
      let inBar = bar.contains(CGPoint(x: f.midX, y: f.midY))
      if b.label.isEmpty { faults.append("\(screen): button \(b.identifier) has no name") }
      if !inBar, f.width < 43.5 || f.height < 43.5 {
        faults.append("\(screen): '\(b.label.isEmpty ? b.identifier : b.label)' is \(Int(f.width)) by \(Int(f.height)) points")
      }
    }
    for kind in [app.textFields, app.switches, app.sliders, app.steppers, app.segmentedControls] {
      for c in kind.allElementsBoundByIndex where c.exists && hit(c) && c.label.isEmpty && (c.placeholderValue ?? "").isEmpty {
        faults.append("\(screen): \(c.elementType) \(c.identifier) has no name")
      }
    }
    // Words a person can see, above the tab bar: text that scrolls under the bar is not over it.
    let texts = app.staticTexts.allElementsBoundByIndex.filter { $0.exists && !$0.label.isEmpty && hit($0) }
      .map { ($0.label, $0.frame) }.filter { $0.1.maxY <= barTop + 1 }
    for i in texts.indices {
      for j in texts.indices where j > i {
        let (a, fa) = texts[i], (b, fb) = texts[j]
        let cross = fa.intersection(fb)
        guard !cross.isNull, cross.width > 2, cross.height > 2, !fa.contains(fb), !fb.contains(fa) else { continue }
        faults.append("\(screen): '\(a.prefix(30))' is over '\(b.prefix(30))'")
      }
    }
    do {
      try app.performAccessibilityAudit(for: [.dynamicType, .textClipped, .sufficientElementDescription, .hitRegion]) { issue in
        // An issue with no element, or on one under a sheet or the tab bar, is the system's view of scrolled text.
        guard let element = issue.element, element.exists, self.hit(element), element.frame.maxY <= barTop + 1 else { return true }
        // The top bar caps how far its words grow; a press and hold on a bar button shows them large.
        if issue.auditType == .dynamicType, bar.contains(CGPoint(x: element.frame.midX, y: element.frame.midY)) { return true }
        faults.append("\(screen): \(issue.compactDescription) on '\(element.label.prefix(40))'")
        return true
      }
    } catch {
      faults.append("\(screen): the audit did not run: \(error)")
    }
    // When the screen does not move on a swipe, buttons below it can never be reached.
    let below = buttons.filter { !hit($0) && $0.frame.minY >= window.maxY - 1 && !tabs.contains($0.label) }
      .map { $0.identifier.isEmpty ? $0.label : $0.identifier }.filter { !$0.isEmpty }
    if !below.isEmpty {
      let before = seen()
      app.swipeUp()
      sleep(1)
      if seen() == before { faults.append("\(screen): no swipe reaches \(below.prefix(4).joined(separator: "; "))") }
      app.swipeDown()
    }
    return faults
  }

  private func seen() -> [String] {
    app.descendants(matching: .any).allElementsBoundByIndex.prefix(400).filter { $0.exists && hit($0) }
      .map { "\($0.label)@\(Int($0.frame.minY))" }
  }

  /// The kit tab bar's `tab.` buttons, the system tab bar's, or a row of buttons at the bottom with one selected.
  private func tabNames() -> [String] {
    let kit = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'tab.'")).allElementsBoundByIndex.map(\.identifier)
    if !kit.isEmpty { return kit }
    let system = app.tabBars.buttons.allElementsBoundByIndex.map(\.label)
    if !system.isEmpty { return system }
    let row = bottomRow()
    return row.contains(where: \.isSelected) ? row.map(\.label) : []
  }

  private func bottomRow() -> [XCUIElement] {
    let window = app.windows.firstMatch.frame
    let low = app.buttons.allElementsBoundByIndex
      .filter { $0.exists && !$0.label.isEmpty && $0.frame.minY > window.maxY - 140 && $0.frame.maxY <= window.maxY + 1 }
    // The tab row is the lowest line of buttons; rows of a list that end near the bottom sit above it.
    guard let line = low.map(\.frame.midY).max() else { return [] }
    return low.filter { abs($0.frame.midY - line) < 15 }
  }

  /// A person can tap it: on screen and not under something. An element half off the screen has no point to tap.
  private func hit(_ e: XCUIElement) -> Bool {
    guard e.exists else { return false }
    let f = e.frame
    return !f.isEmpty && app.windows.firstMatch.frame.contains(CGPoint(x: f.midX, y: f.midY)) && e.isHittable
  }

  private func tabButton(_ name: String) -> XCUIElement {
    if name.hasPrefix("tab.") { return app.buttons[name] }
    if app.tabBars.firstMatch.exists { return app.tabBars.buttons[name] }
    return bottomRow().first { $0.label == name } ?? app.buttons[name].firstMatch
  }
}
