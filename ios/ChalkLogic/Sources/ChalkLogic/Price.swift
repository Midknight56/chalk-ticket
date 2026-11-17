import Foundation

// Port of shared/logic/price.ts. Whole minor units; percentages as integer thousandths.

public struct PriceRow: Codable, Equatable, Sendable {
  public var schemaVersion: Int?
  public var id: String
  public var label: String?
  /// A garment name or "any".
  public var garment: String
  /// A part name or "any".
  public var part: String
  public var op: String
  public var priceMinor: Int
  public var currency: String?
  /// each_side, both, whole_garment.
  public var chargeScope: String
  public var quote: String?
  public var importId: String?
  /// manual or cloud.
  public var origin: String?
  public var createdAt: String?
  public var updatedAt: String?

  public init(id: String, label: String?, garment: String, part: String, op: String, priceMinor: Int, currency: String?,
              chargeScope: String, origin: String? = "manual", now: String? = nil) {
    schemaVersion = 1
    self.id = id
    self.label = label
    self.garment = garment
    self.part = part
    self.op = op
    self.priceMinor = priceMinor
    self.currency = currency
    self.chargeScope = chargeScope
    self.origin = origin
    createdAt = now
    updatedAt = now
  }
}

public enum PriceMatch: Equatable, Sendable {
  case row(PriceRow)
  case choose([PriceRow])
  case none
}

public struct Totals: Equatable, Sendable {
  public var subtotalMinor: Int
  public var rushMinor: Int
  public var taxMinor: Int
  public var totalMinor: Int
  public var capOk: Bool
}

public enum Price {
  /// Best row for a line: exact garment scores 2, exact part 1; equal best rows ask the tailor.
  public static func matchRow(_ rows: [PriceRow], garment: String, part: String, op: String) -> PriceMatch {
    let scored = rows
      .filter { $0.op == op && ($0.garment == garment || $0.garment == "any") && ($0.part == part || $0.part == "any") }
      .map { (row: $0, score: ($0.garment == garment ? 2 : 0) + ($0.part == part ? 1 : 0)) }
    guard let best = scored.map(\.score).max() else { return .none }
    let top = scored.filter { $0.score == best }.map(\.row)
    return top.count == 1 ? .row(top[0]) : .choose(top)
  }

  /// A both sides line is priced twice unless the row says `both` or `whole_garment`.
  public static func linePrice(side: Side, priceMinor: Int, chargeScope: String) -> Int {
    side == .both && chargeScope == "each_side" ? priceMinor * 2 : priceMinor
  }

  public static func halfUp(_ x: Int, _ pct: Double) -> Int {
    let milli = Int((pct * 1000).rounded())
    return (x * milli + 50_000) / 100_000
  }

  public static func totals(_ subtotal: Int, rush: Bool, rushPct: Double, taxPct: Double, limits: Rules.Limits) -> Totals {
    let rushMinor = rush ? halfUp(subtotal, rushPct) : 0
    let taxMinor = halfUp(subtotal + rushMinor, taxPct)
    let total = subtotal + rushMinor + taxMinor
    let c = limits.maxMinor
    let capOk = subtotal <= c["subtotal"]! && rushMinor <= c["rush"]! && taxMinor <= c["tax"]! && total <= c["total"]!
    return Totals(subtotalMinor: subtotal, rushMinor: rushMinor, taxMinor: taxMinor, totalMinor: total, capOk: capOk)
  }

  /// Decimal digits of a currency from the platform's own data, 2 when unknown.
  public static func currencyDigits(_ code: String) -> Int {
    guard Locale.commonISOCurrencyCodes.contains(code) else { return 2 }
    let f = NumberFormatter()
    f.numberStyle = .currency
    f.locale = Locale(identifier: "en_US_POSIX")
    f.currencyCode = code
    return f.maximumFractionDigits
  }

  public static func formatMoney(_ minor: Int, currency: String, locale: Locale = .current) -> String {
    let d = currencyDigits(currency)
    let value = Decimal(minor) / pow(10, d)
    return value.formatted(.currency(code: currency).locale(locale).precision(.fractionLength(d)))
  }
}
