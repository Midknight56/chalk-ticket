import ChalkLogic
import Foundation
import Testing

/// T-18: the alphabet, no repeat within the cache.
@Suite struct TicketNumberTests {
  @Test func alphabetAndLength() {
    #expect(TicketNumber.alphabet == "0123456789BCDFGHJKMNPQRSTVWXYZ")
    for _ in 0..<500 {
      let n = TicketNumber.new(taken: [])
      #expect(n.count == 4)
      #expect(n.allSatisfy { TicketNumber.alphabet.contains($0) })
    }
  }

  @Test func neverATakenNumber() {
    var draws = ["7K3Q", "7K3Q", "B000"].makeIterator()
    let n = TicketNumber.new(taken: ["7K3Q"], draw: { draws.next()! })
    #expect(n == "B000")
  }
}

/// T-19: one fixed version gives one code on every platform; one changed amount changes it.
@Suite struct VersionCodeTests {
  let lines = [VersionCode.Line(key: "trousers|leg_hem|left|shorten", nm: 20_000_000, cut: "cut", priceMinor: 1800),
               VersionCode.Line(key: "trousers|waist|none|take_in", nm: nil, cut: "", priceMinor: 2500)]

  @Test func sameTextSameCode() {
    let text = VersionCode.text(number: "7K3Q", n: 2, lines: lines, totalMinor: 4300)
    #expect(text == "7K3Q|2|trousers|leg_hem|left|shorten=20000000:cut:1800;trousers|waist|none|take_in=0::2500;|4300")
    #expect(VersionCode.code(number: "7K3Q", n: 2, lines: lines, totalMinor: 4300) == VersionCode.code(text: text))
    #expect(VersionCode.code(text: text).count == 4)
  }

  @Test func oneAmountChangesIt() {
    var changed = lines
    changed[0].nm = 20_000_001
    #expect(VersionCode.code(number: "7K3Q", n: 2, lines: lines, totalMinor: 4300)
      != VersionCode.code(number: "7K3Q", n: 2, lines: changed, totalMinor: 4300))
  }

  @Test func knownDigest() {
    // SHA-256("abc") starts BA78.
    #expect(VersionCode.code(text: "abc") == "BA78")
  }
}

/// T-25: due today is not overdue; due yesterday is; a picked up ticket is never overdue.
@Suite struct DateTests {
  let calendar: Calendar = {
    var c = Calendar(identifier: .gregorian)
    c.timeZone = TimeZone(identifier: "America/Halifax")!
    return c
  }()
  let now = ISO8601DateFormatter().date(from: "2026-11-18T02:30:00Z")! // 17 Nov, 10:30 PM in Halifax

  @Test func defaultDueIsAWeekOn() {
    #expect(Dates.defaultDue(now: now, calendar: calendar) == "2026-11-24")
    #expect(Dates.today(now: now, calendar: calendar) == "2026-11-17")
  }

  @Test func overdue() {
    #expect(!Dates.isOverdue(due: "2026-11-17", state: "fitted", now: now, calendar: calendar))
    #expect(Dates.isOverdue(due: "2026-11-16", state: "fitted", now: now, calendar: calendar))
    #expect(!Dates.isOverdue(due: "2026-11-16", state: "picked_up", now: now, calendar: calendar))
    #expect(!Dates.isOverdue(due: "2026-11-16", state: "cancelled", now: now, calendar: calendar))
  }

  @Test func timestampsAreISOUTC() {
    #expect(Dates.stamp(now) == "2026-11-18T02:30:00Z")
  }
}

@Suite struct IdTests {
  @Test func ulidShapeAndOrder() {
    let a = ULID.make(now: Date(timeIntervalSince1970: 1_795_000_000))
    let b = ULID.make(now: Date(timeIntervalSince1970: 1_795_000_001))
    #expect(a.count == 26)
    #expect(a.allSatisfy { ULID.alphabet.contains($0) })
    #expect(a < b)
    #expect(ULID.make(now: Date(timeIntervalSince1970: 0)).hasPrefix("0000000000"))
  }
}
