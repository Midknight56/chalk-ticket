import ChalkLogic
import Foundation
import FoundationModels
import HybridKit

/// The values the read answer may use, the same as `shared/schemas/ai/read.wire.json` (ParityTests).
nonisolated enum ReadValues {
  static let parts = [
    "waist", "seat", "hip", "thigh", "knee", "leg_hem", "rise", "sleeve_hem", "sleeve_width", "shoulder", "chest", "back",
    "side_seam", "collar", "cuff", "hem", "bust", "strap", "zipper", "lining", "button", "pocket", "other",
  ]
  static let ops = ["shorten", "lengthen", "take_in", "let_out", "taper", "replace", "repair", "move", "add", "remove", "cancel", "other"]
  static let sides = ["left", "right", "both", "none"]
  static let units = ["cm", "in", "none"]
  static let bases = ["total", "additional", "finished", "same_as_before", "unstated"]
}

/// The shape the model is guided by. No limits here: the cloud model refuses a guide schema with limits ("too many
/// states"), so the row count is checked after the answer against the shared schema.
@Generable
nonisolated struct ReadAnswer: ReadShape {
  var lines: [ReadRow]
}

/// The part read's shape. It runs only on the device (c1 has no cloud model), so it can carry the row limit the cloud
/// refuses. Without it the device model once repeated one row until the answer ran out (the parity test keeps the 4
/// equal to `read.wire.json` maxItems: a part is up to 2 sentences with up to 4 lines).
@Generable
nonisolated struct DeviceReadAnswer: ReadShape {
  @Guide(.maximumCount(4)) var lines: [ReadRow]
}

nonisolated protocol ReadShape: Generable, Sendable {
  var lines: [ReadRow] { get }
}

@Generable
nonisolated struct ReadRow: Sendable {
  @Guide(.anyOf(ReadValues.parts)) var part: String
  @Guide(.anyOf(ReadValues.ops)) var op: String
  @Guide(.anyOf(ReadValues.sides)) var side: String
  var amount: Double?
  @Guide(.anyOf(ReadValues.units)) var unit: String
  @Guide(.anyOf(ReadValues.bases)) var basis: String
  var quote: String

  var wire: WireLine { WireLine(part: part, op: op, side: side, amount: amount, unit: unit, basis: basis, quote: quote) }
}

/// One value out of its limits refuses the whole answer. The router then asks once more with the broken limit named,
/// and after that the read shows its plain failed state.
nonisolated struct ReadLimits: Sendable {
  let guards: [String: SchemaGuard]

  func check(json: String, _ file: String) -> HybridKit.CheckResult {
    guard let g = guards[file], let value = try? JSONValue(json: json) else { return .fail(rule: "answer in the given shape") }
    let issues = g.validate(Self.withoutNulls(value))
    if issues.isEmpty { return .pass }
    return .fail(rule: "keep to the limits: " + issues.prefix(3).map { Self.words($0) }.joined(separator: "; "))
  }

  func check(_ answer: some ReadShape, _ file: String) -> HybridKit.CheckResult { check(json: answer.generatedContent.jsonString, file) }

  /// A missing amount may come back as null; the shared schema leaves it out instead.
  static func withoutNulls(_ value: JSONValue) -> JSONValue {
    switch value {
    case let .object(o): .object(o.filter { $0.value != .null }.mapValues(withoutNulls))
    case let .array(a): .array(a.map(withoutNulls))
    default: value
    }
  }

  /// ".lines: more than 2 items" reads as "lines more than 2 items", and ".lines[1].amount" as "amount".
  static func words(_ issue: SchemaIssue) -> String {
    let field = issue.path.split(whereSeparator: { "/.[]".contains($0) }).last { Int($0) == nil }.map(String.init) ?? "answer"
    return "\(field) \(issue.message)"
  }
}
