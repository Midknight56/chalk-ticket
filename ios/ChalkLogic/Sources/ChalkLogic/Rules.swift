import Foundation

/// The rule tables in `shared/rules/`, read once. The app passes the bundled `shared` folder; tests pass the repo's.
public struct Rules: Sendable {
  public struct Words: Decodable, Sendable {
    public var unitWords: [String: [String]]
    public var sideWords: [String: [String]]
    public var basisWords: [String: [String]]
    public var negationWords: [String]
    public var rangeWords: [String]
    public var fractionSigns: [String: Double]
  }

  public struct Limits: Decodable, Sendable {
    public var r11Nm: [String: Int]
    public var maxNm: Int
    public var maxInputAmount: Int
    public var maxMinor: [String: Int]
    public var noteMaxChars: Int
    public var clauseMaxChars: Int
    public var chunksPerRead: Int
    public var quoteMaxChars: Int
    public var fittingsPerTicket: Int
    public var linesPerFitting: Int
    public var versionLines: Int
    public var priceListMaxChars: Int
    public var taxPctMax: Int
    public var rushPctMax: Int
  }

  public var words: Words
  public var limits: Limits
  public let shared: URL

  public init(shared: URL) throws {
    self.shared = shared
    let decoder = JSONDecoder()
    words = try decoder.decode(Words.self, from: Data(contentsOf: shared.appending(path: "rules/words.json")))
    limits = try decoder.decode(Limits.self, from: Data(contentsOf: shared.appending(path: "rules/limits.json")))
  }
}
