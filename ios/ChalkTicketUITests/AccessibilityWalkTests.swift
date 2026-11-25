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

  /// Every screen a person can reach, opened by the app's own `-screen` flag (the same flag the screen tests use), then
  /// scrolled to the bottom: each part of the screen is checked, not only the part that shows first. One test per
  /// screen, so one screen that changes under the walk does not stop the others.
  func testScreenMoreAtTheLargestTextInDarkMode() throws { try walk("More") }
  func testScreenS0AtTheLargestTextInDarkMode() throws { try walk("S0") }
  func testScreenS3AtTheLargestTextInDarkMode() throws { try walk("S3") }
  func testScreenS4AtTheLargestTextInDarkMode() throws { try walk("S4") }
  func testScreenS5AtTheLargestTextInDarkMode() throws { try walk("S5") }
  func testScreenS5eAtTheLargestTextInDarkMode() throws { try walk("S5e") }
  func testScreenS6AtTheLargestTextInDarkMode() throws { try walk("S6") }
  func testScreenS6eAtTheLargestTextInDarkMode() throws { try walk("S6e") }
  func testScreenS6rAtTheLargestTextInDarkMode() throws { try walk("S6r") }
  func testScreenS7AtTheLargestTextInDarkMode() throws { try walk("S7") }
  func testScreenS8AtTheLargestTextInDarkMode() throws { try walk("S8") }
  func testScreenS9AtTheLargestTextInDarkMode() throws { try walk("S9") }
  func testScreenS9dAtTheLargestTextInDarkMode() throws { try walk("S9d") }
  func testScreenS10AtTheLargestTextInDarkMode() throws { try walk("S10") }
  func testScreenS10oAtTheLargestTextInDarkMode() throws { try walk("S10o") }
  func testScreenS11AtTheLargestTextInDarkMode() throws { try walk("S11") }
  func testScreenS12AtTheLargestTextInDarkMode() throws { try walk("S12") }
  func testScreenS13AtTheLargestTextInDarkMode() throws { try walk("S13") }
  func testScreenS13eAtTheLargestTextInDarkMode() throws { try walk("S13e") }
  func testScreenS13pAtTheLargestTextInDarkMode() throws { try walk("S13p") }
  func testScreenS14AtTheLargestTextInDarkMode() throws { try walk("S14") }
  func testScreenS15AtTheLargestTextInDarkMode() throws { try walk("S15") }
  func testScreenS16AtTheLargestTextInDarkMode() throws { try walk("S16") }
  func testScreenS17AtTheLargestTextInDarkMode() throws { try walk("S17") }
  func testScreenS18AtTheLargestTextInDarkMode() throws { try walk("S18") }
  func testScreenS19AtTheLargestTextInDarkMode() throws { try walk("S19") }

  /// The "Remove all" row on S19 grows with the text size: its height at the largest size is at least 1.5 times its height
  /// at the default size (52 and 93 points on the 402 point phone; the row is its words and a fixed padding). (The audit item for this row is let through in `check` on the strength of this.)
  func testRemoveAllScalesWithTheTextSize() throws {
    func wordsHeight(_ size: String?) -> CGFloat {
      app.launchArguments = Self.launch + ["-screen", "S19"] + (size.map { ["-UIPreferredContentSizeCategoryName", $0] } ?? [])
      app.launch()
      sleep(3)
      let words = app.buttons["Remove all"].firstMatch
      for _ in 0..<5 where !(words.exists && hit(words)) { app.swipeUp() }
      XCTAssertTrue(words.exists, "Remove all is on the screen")
      shot(size == nil ? "S19-remove-all-large" : "S19-remove-all-xxxl")
      let h = words.frame.height
      app.terminate()
      return h
    }
    let normal = wordsHeight(nil)
    let large = wordsHeight("UICTContentSizeCategoryAccessibilityXXXL")
    XCTAssertGreaterThan(large, normal * 1.5, "default \(normal) points, largest \(large) points")
  }

  /// The smallest phone layout (`-width 320`) at the largest text: nothing on the Queue runs past the screen edge margin, so
  /// no word is cut at the left or the right. (The filter chips scroll sideways on purpose and are left out.)
  func testQueueKeepsItsMarginsAt320AtTheLargestText() throws {
    app.launchArguments = Self.launch + ["-width", "320", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
    app.launch()
    sleep(3)
    let window = app.windows.firstMatch.frame
    let left = window.midX - 160 + 15, right = window.midX + 160 - 15
    var faults: [String] = []
    for _ in 0..<3 {
      let chips = Set(["To read", "To approve", "In work", "Ready", "All", "Late"])
      let shown = app.staticTexts.allElementsBoundByIndex + app.textFields.allElementsBoundByIndex + app.textViews.allElementsBoundByIndex
      for e in shown where e.exists && e.isHittable && !e.label.isEmpty && !chips.contains(e.label) {
        let f = e.frame
        if f.minX < left - 1 || f.maxX > right + 1 { faults.append("'\(e.label.prefix(30))' runs from \(Int(f.minX - window.midX + 160)) to \(Int(f.maxX - window.midX + 160)) of 320") }
      }
      app.swipeUp()
    }
    shot("queue-320")
    XCTAssertEqual(Array(Set(faults)).sorted(), [])
  }

  private func walk(_ screen: String) throws {
    XCUIDevice.shared.appearance = .dark
    defer { XCUIDevice.shared.appearance = .light }
    var faults: [String] = []
    app.launchArguments = Self.launch + ["-screen", screen, "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
    app.launch()
    sleep(3)
    var seenFaults = Set<String>()
    for step in 0..<4 {
      let found = check("screen \(screen)").filter { seenFaults.insert($0).inserted }
      faults += found
      // Every step is kept, so a screen can be set beside its picture from another build at the same scroll step.
      if step == 0 { shot("\(screen)-top") }
      shot("\(screen)-\(step)")
      let before = seen()
      app.swipeUp()
      sleep(1)
      if seen() == before { break }
    }
    app.terminate()
    XCTAssertEqual(faults, [])
  }

  private func shot(_ name: String) {
    let a = XCTAttachment(screenshot: app.screenshot())
    a.name = name
    a.lifetime = .keepAlways
    add(a)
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
    // A SwiftUI Toggle shows two switches: the named row VoiceOver reads (the label and the knob together) and the system's
    // own unnamed knob inside it. Dump of S3 at XXXL: switch 'Rush' (16, 1234, 343 by 63) and switch '' (298, 1252, 63 by 28),
    // the second inside the first (its centre). The knob is skipped when a named switch holds its centre; a switch with no name outside one fails.
    let namedSwitches = app.switches.allElementsBoundByIndex.filter { $0.exists && !$0.label.isEmpty }.map(\.frame)
    for kind in [app.textFields, app.switches, app.sliders, app.steppers, app.segmentedControls] {
      for c in kind.allElementsBoundByIndex where c.exists && hit(c) && c.label.isEmpty && (c.placeholderValue ?? "").isEmpty {
        if c.elementType == .switch, namedSwitches.contains(where: { $0.contains(CGPoint(x: c.frame.midX, y: c.frame.midY)) }) { continue }
        faults.append("\(screen): \(c.elementType) \(c.identifier) has no name")
      }
    }
    // Words a person can see, above the tab bar: text that scrolls under the bar is not over it. The header that stays put
    // (the system navigation bar, or the app's own strip with the Back button) is solid too: text that starts under it is cut
    // at its lower edge and is not over the header's title (docs/receipts/ios-deepwalk/S14-under-the-header.png). Only the
    // title is kept from the header's own rows.
    let back = app.buttons.matching(NSPredicate(format: "label == 'Back'")).allElementsBoundByIndex
      .first { $0.exists && $0.frame.minY < 200 }
    let navBar = app.navigationBars.firstMatch
    var headerBottom: CGFloat = 0
    var isHeaderTitle: (String, CGRect) -> Bool = { _, _ in false }
    if navBar.exists {
      headerBottom = navBar.frame.maxY
      let title = navBar.identifier
      isHeaderTitle = { label, _ in label == title }
    } else if let back {
      headerBottom = back.frame.maxY + 12
      let row = back.frame
      isHeaderTitle = { _, f in f.midY > row.minY && f.midY < row.maxY }
    }
    let texts = app.staticTexts.allElementsBoundByIndex.filter { $0.exists && !$0.label.isEmpty && hit($0) }
      .map { ($0.label, $0.frame) }.filter { $0.1.maxY <= barTop + 1 }
      .filter { headerBottom == 0 || $0.1.minY >= headerBottom - 1 || isHeaderTitle($0.0, $0.1) }
    for i in texts.indices {
      for j in texts.indices where j > i {
        let (a, fa) = texts[i], (b, fb) = texts[j]
        let cross = fa.intersection(fb)
        guard !cross.isNull, cross.width > 2, cross.height > 2, !fa.contains(fb), !fb.contains(fa) else { continue }
        faults.append("\(screen): '\(a.prefix(30))' \(fa.integral) is over '\(b.prefix(30))' \(fb.integral)")
      }
    }
    do {
      try app.performAccessibilityAudit(for: [.dynamicType, .textClipped, .sufficientElementDescription, .hitRegion]) { issue in
        // An issue with no element, or on one under a sheet or the tab bar, is the system's view of scrolled text.
        guard let element = issue.element, element.exists, self.hit(element), element.frame.maxY <= barTop + 1 else { return true }
        // The audit says the plain destructive row "Remove all" (S19) cannot change its font size, on the 402 point phone only.
        // It does: the row is drawn at 1.8 times its default height in docs/receipts/ios-deepwalk/S19-remove-all-large.png and
        // ...-xxxl.png, and testRemoveAllScalesWithTheTextSize measures that. Only this one row is let through.
        if issue.auditType == .dynamicType, screen == "screen S19", element.label == "Remove all" { return true }
        // The top bar caps how far its words grow; a press and hold on a bar button shows them large.
        if issue.auditType == .dynamicType, bar.contains(CGPoint(x: element.frame.midX, y: element.frame.midY)) { return true }
        faults.append("\(screen): \(issue.compactDescription) on '\(element.label.prefix(40))'")
        return true
      }
    } catch {
      faults.append("\(screen): the audit did not run: \(error)")
    }
    // When the screen does not move on a swipe, buttons below it can never be reached.
    let below = app.buttons.allElementsBoundByIndex.filter(\.exists).filter { !hit($0) && $0.frame.minY >= window.maxY - 1 && !tabs.contains($0.label) }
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

  /// What is on screen, as a picture's bytes: cheap, and it changes when the screen moves.
  private func seen() -> [Int] {
    [app.screenshot().pngRepresentation.hashValue]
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
