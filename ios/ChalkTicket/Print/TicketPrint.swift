import UIKit
import WebKit

/// C12: Print and Share use the one shared job ticket page. Print hands the loaded page's own print formatter to the
/// print system; Share draws the same page into A6 PDF pages (Android TicketPaper.renderPdf). The page has no script.
@MainActor
enum TicketPrint {
  /// A6 in points (105 x 148 mm), the PDF page. The printer scales it to its paper.
  static let a6 = CGRect(x: 0, y: 0, width: 298, height: 420)
  /// US Letter in points (8.5 x 11 in).
  static let letter = CGRect(x: 0, y: 0, width: 612, height: 792)
  /// The page's own margin (@page 5 mm), in points.
  static let margin: CGFloat = 14

  /// The step that hands the page to the print system. Tests swap it, as Android's sendToPrinter.
  static var sendToPrinter: @MainActor (_ name: String, _ html: String, _ done: @escaping (PrintOutcome) -> Void) -> Void = { printHtml($0, $1, $2) }

  // A web view must live until its page has loaded and the print system or the PDF has used it.
  private static var alive: [Loader] = []

  private final class Loader: NSObject, WKNavigationDelegate {
    let view = WKWebView(frame: CGRect(x: 0, y: 0, width: TicketPrint.a6.width, height: TicketPrint.a6.height))
    var ready: ((WKWebView?) -> Void)?

    func load(_ html: String, ready: @escaping (WKWebView?) -> Void) {
      self.ready = ready
      view.navigationDelegate = self
      view.loadHTMLString(html, baseURL: nil)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { finish(webView) }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: any Error) { finish(nil) }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: any Error) { finish(nil) }

    private func finish(_ view: WKWebView?) {
      let r = ready
      ready = nil
      r?(view)
    }
  }

  private static func load(_ html: String, ready: @escaping (WKWebView?) -> Void) {
    let l = Loader()
    alive.append(l)
    l.load(html) { view in
      ready(view)
      alive.removeAll { $0 === l }
    }
  }

  private static func printHtml(_ name: String, _ html: String, _ done: @escaping (PrintOutcome) -> Void) {
    load(html) { view in
      guard let view else { return done(.failed) }
      let info = UIPrintInfo.printInfo()
      info.outputType = .grayscale
      info.jobName = name
      let controller = UIPrintInteractionController.shared
      controller.printInfo = info
      controller.printFormatter = view.viewPrintFormatter()
      controller.present(animated: true) { _, completed, error in done(PrintOutcome(completed: completed, error: error)) }
    }
  }

  /// The page as PDF pages (A6 unless a test asks for another paper), written to `url`. Nil when the page did not load
  /// or no page was drawn.
  static func pdf(_ html: String, to url: URL, paper: CGRect = a6, shouldWrite: @escaping () -> Bool = { true },
                  done: @escaping (URL?) -> Void) {
    load(html) { view in
      guard let view, shouldWrite() else { return done(nil) }
      let renderer = UIPrintPageRenderer()
      renderer.addPrintFormatter(view.viewPrintFormatter(), startingAtPageAt: 0)
      renderer.setValue(paper, forKey: "paperRect")
      renderer.setValue(paper.insetBy(dx: margin, dy: margin), forKey: "printableRect")
      let pages = renderer.numberOfPages
      guard pages > 0 else { return done(nil) }
      let data = UIGraphicsPDFRenderer(bounds: paper).pdfData { ctx in
        for i in 0..<pages {
          ctx.beginPage()
          renderer.drawPage(at: i, in: paper)
        }
      }
      do {
        try data.write(to: url)
        done(url)
      } catch {
        done(nil)
      }
    }
  }
}

/// How the print sheet ended (R-50): sent or queued, closed by the person, or an error.
enum PrintOutcome: Equatable {
  case printed, cancelled, failed

  init(completed: Bool, error: Error?) {
    self = error != nil ? .failed : completed ? .printed : .cancelled
  }
}

extension AppModel {
  /// S10 Print, counted (4h): the filled shared page goes to the print system. print_start, then print_end when the
  /// page was sent or queued, print_fail on an error; a cancel counts nothing more (R-50).
  /// S10: a ticket out of date, or a version that is not the current one, shows its band and does not print (T-46).
  func paperOutOfDate(_ ticket: Ticket, _ version: Version) -> Bool {
    ticket.stale || version.id != ticket.currentVersionId
  }

  func printTicket(_ ticket: Ticket, _ version: Version, includeName: Bool, checked: Date) {
    // T-46, as web print: an out of date page never reaches the printer, even with Print greyed out on screen.
    guard !paperOutOfDate(ticket, version) else { return }
    printStarted()
    guard let html = ticketHtml(ticket, version, includeName: includeName, checked: checked) else {
      printDone(.failed)
      return
    }
    TicketPrint.sendToPrinter("\(T("app.name")) \(version.ticketSnapshot.number)", html) { [weak self] in self?.printDone($0) }
  }
}
