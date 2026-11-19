import Foundation

// Port of the pure parts of web/src/ai/read.ts, setup.ts and hooks.ts: the prompt, the merge onto the draft, the
// model chains and the error words. No model calls here.

/// What one read of a note gives: the grounded lines, the quotes code dropped, and who read it.
public struct ReadResult: Equatable, Sendable {
  public var lines: [Line]
  public var dropped: [Dropped]
  /// device, cloud or mixed.
  public var readBy: String
  public var models: [String]
  /// The next chunk when more than `chunksPerRead` remain unread (S6 then offers "Read the rest"), else nil.
  public var next: Int?
  /// A chunk was refused (spec line 3815): it has no line and is manual work.
  public var refused = false

  public init(lines: [Line], dropped: [Dropped], readBy: String, models: [String], next: Int? = nil) {
    self.lines = lines
    self.dropped = dropped
    self.readBy = readBy
    self.models = models
    self.next = next
  }
}

public enum ModelRead {
  /// The read prompt with the garment, the earlier lines and the note filled in. A "$" in a note stays as typed.
  public static func prompt(_ template: String, garment: String, earlier: [String], text: String) -> String {
    let prior = earlier.isEmpty ? "none" : earlier.joined(separator: "\n")
    return first(first(first(template, "{GARMENT}", garment), "{EARLIER}", prior), "{TEXT}", text)
  }

  /// `{EARLIER}` (spec line 1315): one row per state line as `part op side amount unit`, at most `cap` (4 small, 12
  /// whole). First the lines whose part words are in the chunk, then the newest others, in the state's order.
  public static func earlierRows(_ state: [StateLine], chunk: String, cap: Int, rules: Rules) -> [String] {
    let lower = chunk.lowercased()
    let said = state.indices.filter { i in (rules.parts[state[i].part]?.words ?? []).contains { Units.hasWord(lower, $0) } }
    let first = Array(said.suffix(cap))
    let rest = Array(state.indices.filter { !first.contains($0) }.suffix(cap - first.count))
    return (first + rest).sorted().map { i in
      let l = state[i]
      let amount = l.nm.flatMap { nm in Unit(rawValue: l.unit).map { Units.amountText(nm, $0) } }
      return ([l.part, l.op, l.side.rawValue] + (amount.map { [$0] } ?? [])).joined(separator: " ")
    }
  }

  /// Replaces only the first place, like the web's string replace.
  static func first(_ s: String, _ token: String, _ value: String) -> String {
    guard let r = s.range(of: token) else { return s }
    return s.replacingCharacters(in: r, with: value)
  }

  /// device and cloud together read as mixed.
  public static func readBy(_ sources: Set<String>) -> String {
    // R40: unknown only when it is the only side; with another side the read is mixed.
    sources.count > 1 ? "mixed" : sources.contains("device") ? "device" : sources.contains("unknown") ? "unknown" : "cloud"
  }

  /// The read goes onto the draft: lines added, each clause it covers linked, dropped quotes kept for the sheet.
  public static func merge(_ f: Fitting, _ r: ReadResult, now: String) -> Fitting {
    var out = f
    out.lines = f.lines + r.lines
    if var review = f.review {
      review.clauses = review.clauses.map { c in
        let add = r.lines.filter { $0.sourceClauseIds?.contains(c.id) == true }.map(\.id)
        var next = c
        next.lineIds += add
        return next
      }
      out.review = review
    }
    let kept = r.dropped.map { Dropped(reason: $0.reason, quote: String(utf16Prefix: $0.quote, 280)) }
    out.dropped = Array(((f.dropped ?? []) + kept).prefix(40))
    let before = f.readBy ?? "none"
    out.readBy = before == "none" || before == r.readBy ? r.readBy : "mixed"
    out.readAt = now
    out.updatedAt = now
    return out
  }

  /// "Use new lines" (16.A1 step 12, web `useNewLines`): a new read replaces only the model's untouched proposals.
  /// Lines the tailor added, edited, confirmed or removed stay, and so do their clause marks; the old dropped quotes
  /// give way to the new ones.
  public static func useNewLines(_ f: Fitting, _ r: ReadResult, now: String) -> Fitting {
    var base = f
    base.lines = f.lines.filter { $0.origin == "manual" || $0.status != "proposed" }
    let keep = Set(base.lines.map(\.id))
    if var review = f.review {
      review.clauses = review.clauses.map { c in
        var next = c
        next.lineIds = c.lineIds.filter { keep.contains($0) }
        return next
      }
      base.review = review
    }
    base.dropped = []
    return merge(base, r, now: now)
  }

  /// The read chain starts with model_read_cloud and steps down the list on a 429.
  public static func readChain(read: [String], stepDown: [String]) -> [String] { unique(read + stepDown) }

  /// The second reader never uses the first reader's model while another is left.
  public static func secondChain(read: [String], second: [String], stepDown: [String]) -> [String] {
    let first = read.first
    let rest = unique(second + stepDown).filter { $0 != first }
    return rest.isEmpty ? (first.map { [$0] } ?? []) : rest
  }

  static func unique(_ xs: [String]) -> [String] {
    var seen = Set<String>()
    return xs.filter { seen.insert($0).inserted }
  }

  /// The words key for a failed read: a quota or a busy server waits for the cloud, no signal waits too, App Check
  /// refused asks for an update (spec 5c), else nothing was read.
  public static func errorKey(_ kind: String) -> String {
    switch kind {
    case "rate_limited", "server_busy": "err.quota"
    case "offline": "s6.waitingCloud"
    case "app_check": "err.appCheck"
    // Spec 5c "Other failures": each says its own sentence.
    case "timeout": "err.timeout"
    case "device_busy": "err.deviceBusy"
    case "device_quota": "err.deviceQuota"
    case "device_missing": "err.deviceMissing"
    default: "s6.readFailed"
    }
  }
}

extension String {
  /// The first `n` UTF-16 units, like the web's `slice(0, n)`.
  init(utf16Prefix s: String, _ n: Int) {
    let ns = s as NSString
    self = ns.length <= n ? s : ns.substring(to: n)
  }
}
