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

  public struct OpRow: Decodable, Sendable {
    public var shown: String
    public var family: String
    public var sign: Int
    public var needsAmount: Bool
    public var words: [String]
  }

  public struct PartRow: Decodable, Sendable {
    public var shown: String
    public var plural: String?
    public var sided: String
    public var words: [String]
  }

  public struct Enums: Decodable, Sendable {
    public var PARTS: [String]
    public var OPS: [String]
    public var GARMENTS: [String]
    public var OPEN_STATES: [String]
  }

  public var words: Words
  public var limits: Limits
  public var ops: [String: OpRow]
  public var parts: [String: PartRow]
  public var enums: Enums
  /// English strings from `shared/rules/strings.en.json`, by key.
  public var strings: [String: String]
  public let shared: URL

  public init(shared: URL) throws {
    self.shared = shared
    let decoder = JSONDecoder()
    words = try decoder.decode(Words.self, from: Data(contentsOf: shared.appending(path: "rules/words.json")))
    limits = try decoder.decode(Limits.self, from: Data(contentsOf: shared.appending(path: "rules/limits.json")))
    struct OpsFile: Decodable { var ops: [String: OpRow] }
    ops = try decoder.decode(OpsFile.self, from: Data(contentsOf: shared.appending(path: "rules/ops.json"))).ops
    struct PartsFile: Decodable { var parts: [String: PartRow] }
    parts = try decoder.decode(PartsFile.self, from: Data(contentsOf: shared.appending(path: "rules/parts.json"))).parts
    enums = try decoder.decode(Enums.self, from: Data(contentsOf: shared.appending(path: "rules/enums.json")))
    let en = try JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/strings.en.json")))
    strings = (en as? [String: Any])?.compactMapValues { $0 as? String } ?? [:]
  }
}
