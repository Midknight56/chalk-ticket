import CryptoKit
import Foundation
import Security

/// One secure random index below `n`.
func secureIndex(_ n: Int) -> Int {
  var r = SystemRandomNumberGenerator()
  return Int.random(in: 0..<n, using: &r)
}

/// Ticket numbers (spec 6i): four signs from 30 (no vowels, no L), drawn again while taken on this device.
public enum TicketNumber {
  public static let alphabet = "0123456789BCDFGHJKMNPQRSTVWXYZ"

  public static func draw() -> String {
    let signs = Array(alphabet)
    return String((0..<4).map { _ in signs[secureIndex(signs.count)] })
  }

  public static func new(taken: Set<String>, draw: () -> String = draw) -> String {
    while true {
      let n = draw()
      if !taken.contains(n) { return n }
    }
  }
}

/// The version's short code (spec 6j): first 4 hex characters, upper case, of SHA-256 over whole numbers only.
public enum VersionCode {
  public struct Line: Sendable {
    public var key: String
    public var nm: Int?
    public var cut: String
    public var priceMinor: Int

    public init(key: String, nm: Int?, cut: String, priceMinor: Int) {
      self.key = key
      self.nm = nm
      self.cut = cut
      self.priceMinor = priceMinor
    }
  }

  public static func text(number: String, n: Int, lines: [Line], totalMinor: Int) -> String {
    "\(number)|\(n)|" + lines.map { "\($0.key)=\($0.nm ?? 0):\($0.cut):\($0.priceMinor);" }.joined() + "|\(totalMinor)"
  }

  public static func code(number: String, n: Int, lines: [Line], totalMinor: Int) -> String {
    code(text: text(number: number, n: n, lines: lines, totalMinor: totalMinor))
  }

  public static func code(text: String) -> String {
    let digest = SHA256.hash(data: Data(text.utf8))
    return String(digest.map { String(format: "%02X", $0) }.joined().prefix(4))
  }
}

/// Dates (spec 6n). Due dates are `YYYY-MM-DD` in the device's calendar; stored times are ISO 8601 UTC.
public enum Dates {
  public static let openStates: Set<String> = ["draft", "fitted", "approved", "in_work", "ready"]

  static func day(_ date: Date, _ calendar: Calendar) -> String {
    let c = calendar.dateComponents([.year, .month, .day], from: date)
    return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
  }

  public static func today(now: Date = Date(), calendar: Calendar = .current) -> String { day(now, calendar) }

  public static func defaultDue(now: Date = Date(), calendar: Calendar = .current) -> String {
    day(calendar.date(byAdding: .day, value: 7, to: now)!, calendar)
  }

  /// Before today and still open. String order works because the form is fixed width.
  public static func isOverdue(due: String, state: String, now: Date = Date(), calendar: Calendar = .current) -> Bool {
    openStates.contains(state) && due < today(now: now, calendar: calendar)
  }

  public static func stamp(_ date: Date = Date()) -> String {
    let f = ISO8601DateFormatter()
    f.formatOptions = [.withInternetDateTime]
    return f.string(from: date)
  }

  public static func date(_ day: String, calendar: Calendar = .current) -> Date? {
    let parts = day.split(separator: "-").compactMap { Int($0) }
    guard parts.count == 3 else { return nil }
    return calendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2]))
  }
}

/// ULID ids: 26 characters of Crockford base32, 48 bits of milliseconds then 80 secure random bits.
public enum ULID {
  public static let alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

  public static func make(now: Date = Date()) -> String {
    let signs = Array(alphabet)
    var ms = UInt64(max(0, now.timeIntervalSince1970 * 1000))
    var time = [Character](repeating: "0", count: 10)
    for i in stride(from: 9, through: 0, by: -1) {
      time[i] = signs[Int(ms % 32)]
      ms /= 32
    }
    let random = (0..<16).map { _ in signs[secureIndex(32)] }
    return String(time + random)
  }
}
