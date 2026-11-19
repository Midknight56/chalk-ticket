import ChalkLogic
import Foundation

extension AppModel {
  /// The approved version's lines, or the open state's lines with their code built sentences; and the sentences that
  /// go to the model (a remark line has none). Nothing else goes up: no name, remark, number or price (R-17).
  func copyLines(_ ticket: Ticket, _ version: Version?) -> ([CopyLine], [String]) {
    if let version {
      let lines = version.lines.map {
        CopyLine(part: $0.part, side: $0.side, op: $0.op, kind: $0.kind, nm: $0.nm, unit: $0.unit, cut: $0.cut, sentence: $0.sentence)
      }
      return (lines, version.lines.filter { ($0.remark ?? "").isEmpty }.map(\.sentence))
    }
    let s = Sentences(rules)
    let state = currentState(ticket.id).lines
    let lines = state.map {
      CopyLine(part: $0.part, side: $0.side.rawValue, op: $0.op, kind: $0.kind.rawValue, nm: $0.nm, unit: $0.unit == "none" ? nil : $0.unit,
               cut: nil, sentence: s.sentence($0))
    }
    return (lines, zip(state, lines).filter { ($0.0.remark ?? "").isEmpty }.map(\.1.sentence))
  }
}
