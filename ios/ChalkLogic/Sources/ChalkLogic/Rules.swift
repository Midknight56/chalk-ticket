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
    public var versionsPerTicket: Int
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

  public struct GarmentRow: Decodable, Sendable {
    public var shown: String
    public var plural: String
    public var drawing: String
    public var parts: [String]
  }

  public struct PinRow: Decodable, Sendable {
    public var colour: String
    public var stage: String?
    public var text: String?
    public var sameNumber: String?
    public var answers: [String]
  }

  public var words: Words
  public var limits: Limits
  public var ops: [String: OpRow]
  public var parts: [String: PartRow]
  public var enums: Enums
  public var garments: [String: GarmentRow]
  public var pins: [String: PinRow]
  /// Pin precedence: a line shows its first open red pin.
  public var pinOrder: [String]
  /// Ops that need no word of their own in the clause.
  public var groundExempt: [String]
  /// Shorthand (ti, lo) names an op but never grounds it: the tailor confirms (16.A1 step 9, decision D4).
  public var shorthandWords: [String]
  /// When two parts share the clause's word (sleeve), a LENGTH op takes the one listed here (decision D9).
  public var lengthParts: [String]
  /// English strings from `shared/rules/strings.en.json`, by key.
  public var strings: [String: String]
  public let shared: URL

  public init(shared: URL) throws {
    self.shared = shared
    let decoder = JSONDecoder()
    words = try decoder.decode(Words.self, from: Data(contentsOf: shared.appending(path: "rules/words.json")))
    limits = try decoder.decode(Limits.self, from: Data(contentsOf: shared.appending(path: "rules/limits.json")))
    struct OpsFile: Decodable { var ops: [String: OpRow]; var groundExempt: [String]?; var shorthandWords: [String]? }
    let opsFile = try decoder.decode(OpsFile.self, from: Data(contentsOf: shared.appending(path: "rules/ops.json")))
    ops = opsFile.ops
    groundExempt = opsFile.groundExempt ?? ["other"]
    shorthandWords = opsFile.shorthandWords ?? []
    struct GarmentsFile: Decodable { var garments: [String: GarmentRow] }
    garments = try decoder.decode(GarmentsFile.self, from: Data(contentsOf: shared.appending(path: "rules/garments.json"))).garments
    struct PinsFile: Decodable { var order: [String]; var pins: [String: PinRow] }
    let pinsFile = try decoder.decode(PinsFile.self, from: Data(contentsOf: shared.appending(path: "rules/pins.json")))
    pins = pinsFile.pins
    pinOrder = pinsFile.order
    struct PartsFile: Decodable { var parts: [String: PartRow]; var lengthParts: [String]? }
    let partsFile = try decoder.decode(PartsFile.self, from: Data(contentsOf: shared.appending(path: "rules/parts.json")))
    parts = partsFile.parts
    lengthParts = partsFile.lengthParts ?? []
    enums = try decoder.decode(Enums.self, from: Data(contentsOf: shared.appending(path: "rules/enums.json")))
    let en = try JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/strings.en.json")))
    strings = (en as? [String: Any])?.compactMapValues { $0 as? String } ?? [:]
  }
}
