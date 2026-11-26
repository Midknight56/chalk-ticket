import Vision
import XCTest

@MainActor
final class WhatGoesUpTests: XCTestCase {
  func testActionWordsAndRequestAtDefaultTextSize() throws {
    try checkSheet(textSize: "UICTContentSizeCategoryL", screenshot: "what-goes-up-default")
  }

  func testActionWordsAndRequestAtLargestTextSize() throws {
    try checkSheet(textSize: "UICTContentSizeCategoryAccessibilityXXXL", screenshot: "what-goes-up-largest")
  }

  private func checkSheet(textSize: String, screenshot: String) throws {
    let app = XCUIApplication()
    app.launchArguments = [
      "-seed", "-screen", "S18", "-fakeModel", "-model", "none", "-AppleLanguages", "(en)",
      "-UIPreferredContentSizeCategoryName", textSize
    ]
    app.launch()
    let french = app.buttons["lang-fr"]
    guard french.waitForExistence(timeout: 10) else { return XCTFail("The scripted copy screen did not open.") }
    french.tap()

    let send = app.buttons["send"]
    guard send.waitForExistence(timeout: 10) else { return XCTFail("The consent sheet did not open.") }
    try attachWindowScreenshot(screenshot, of: app, to: self)

    let window = app.windows.firstMatch.frame
    for (button, words) in [
      (send, "Send"),
      (app.buttons["Not this time"], "Not this time"),
      (app.buttons["Device model only"], "Device model only"),
      (app.buttons["dont-show"], "Do not show this again")
    ] {
      guard button.exists else {
        XCTFail("Missing action: \(words)")
        continue
      }
      XCTAssertTrue(window.contains(button.frame), "\(words) extends outside the window.")
      XCTAssertTrue(button.isHittable, "\(words) is not hittable without scrolling.")
      let lines = try visibleLines(in: window.intersection(button.frame))
      XCTAssertEqual(lines.joined(separator: " "), words, "Expected complete words in the rendered lines: \(lines)")
    }

    let intro = app.staticTexts["This will be sent to the cloud:"].firstMatch
    XCTAssertTrue(intro.exists, "The request introduction is missing.")
    let visibleIntro = window.intersection(app.scrollViews.firstMatch.frame).intersection(intro.frame)
    let firstLine = try visibleLines(in: visibleIntro).first ?? ""
    XCTAssertTrue(firstLine.hasPrefix("This will be"), "The first line of the request is clipped: \(firstLine)")
  }

  // Read the rendered text. The accessibility label still has the full words when the layout splits one.
  private func visibleLines(in frame: CGRect) throws -> [String] {
    guard !frame.isEmpty else { return [] }
    let request = VNRecognizeTextRequest()
    request.recognitionLevel = .accurate
    request.usesLanguageCorrection = false
    try VNImageRequestHandler(cgImage: cropScreen(to: frame)).perform([request])
    return (request.results ?? [])
      .sorted { $0.boundingBox.midY > $1.boundingBox.midY }
      .compactMap { $0.topCandidates(1).first?.string }
  }
}
