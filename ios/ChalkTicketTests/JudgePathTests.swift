import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

@MainActor
struct JudgePathTests {
  @Test func printedTicketShowsOnlyTheShortCode() throws {
    let fixture = TicketPageTests()
    let app = fixture.rig()
    let (ticket, version) = try fixture.approved(app)
    let html = try #require(app.ticketHtml(ticket, version, includeName: false))
    #expect(html.contains(version.code))
    #expect(!html.contains(version.id))
  }

  @Test func printShowsWaitingThenShowsTheAnswerOnTheSameVersion() async throws {
    let fixture = SecondReaderTests()
    let (app, fake, ticket, fitting) = await fixture.confirmed()
    fake.push(.slow(.milliseconds(400), .answer(SecondReaderTests.wire([SecondReaderTests.waist, SecondReaderTests.leg]), source: .inCloud)))
    app.second.start(ticket.id, fitting.id)
    await fixture.answerSheet(app, .send)
    let version = try #require(app.approve(ticket, lines: [], totals: app.totals(ticket, subtotal: 0), agreedAt: nil))
    let waiting = try #require(app.ticketHtml(ticket, version, includeName: false))
    #expect(waiting.contains("Second reader: waiting"))
    await app.second.wait(fitting.id)
    let finished = try #require(app.ticketHtml(ticket, version, includeName: false))
    #expect(finished.contains("Second reader: agrees"))
    #expect(app.versions(ticket.id).last == version)
  }

  @Test func printDistinguishesFailedAndOffReadings() throws {
    let fixture = TicketPageTests()
    let app = fixture.rig()
    let (ticket, version) = try fixture.approved(app)
    let off = try #require(app.ticketHtml(ticket, version, includeName: false))
    #expect(off.contains("Second reader: off"))
    var failedVersion = version
    failedVersion.secondReader = "failed"
    let failed = try #require(app.ticketHtml(ticket, failedVersion, includeName: false))
    #expect(failed.contains(T("s9.sr.failed")))
  }

  @Test func secondReaderAvoidsTheModelThatActuallyAnswered() async throws {
    let fixture = ReadRepairTests()
    let (app, fake, ticket, fitting) = fixture.rig(device: false)
    let models = app.read.spec("c4_read_whole").cloudModels
    let first = try #require(models.first)
    let steppedDown = try #require(models.dropFirst().first)
    let wire = ReadServiceTests.wire([ReadServiceTests.waist])
    fake.push(.http(429), .answer(wire, source: .inCloud))
    app.read.start(ticket.id, fitting.id)
    await fixture.answerSheet(app, .send)
    await app.read.wait(fitting.id)
    let read = fixture.saved(app, ticket, fitting)
    #expect(read.lines.count == 1)
    #expect(fake.requests.last?.route.cloudModel == steppedDown)
    #expect(app.confirmFitting(ticket, read))

    // A different model gets the next request. If the backend reports the same model,
    // the repeat badge still follows the answer, even if the requested model was different.
    fake.push(.answer(wire, source: .inCloud, model: steppedDown))
    app.second.start(ticket.id, fitting.id)
    await SecondReaderTests().answerSheet(app, .send)
    await app.second.wait(fitting.id)
    #expect(fake.requests.last?.route.cloudModel == first)
    #expect(fixture.saved(app, ticket, fitting).secondReader?.sameModel == true)
  }

  @Test func readFailuresHavePlainWordsForEveryKitFailure() {
    let app = TicketPageTests().rig()
    let kinds = Set(FailureKind.allCases.map(\.rawValue))
    for kind in kinds {
      let key = ModelRead.errorKey(kind)
      let words = app.rules.strings[key]
      #expect(words?.isEmpty == false, "Missing words for \(kind)")
      #expect(!kinds.contains(words ?? ""), "Raw failure words for \(kind)")
    }
  }
}
