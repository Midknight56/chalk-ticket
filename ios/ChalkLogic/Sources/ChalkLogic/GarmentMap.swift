import Foundation

/// Garment map markers: where each line sits on the garment drawing. Left and right are the wearer's, so a left
/// anchor sits on the right half of the drawing. No drawing code here.
public struct MapLine: Equatable, Sendable {
  public var id: String
  public var part: String
  public var side: Side
  public var red: Bool
  public var carried: Bool

  public init(id: String, part: String, side: Side, red: Bool, carried: Bool = false) {
    self.id = id
    self.part = part
    self.side = side
    self.red = red
    self.carried = carried
  }
}

public enum MarkerKind: String, Sendable { case ink, red, yellow }

public struct MapPoint: Equatable, Sendable {
  public var x: Double
  public var y: Double
  public var kind: MarkerKind
  public var lineId: String
  public var part: String
}

public struct MapRow: Equatable, Sendable {
  public var part: String
  public var kind: MarkerKind
  public var lineId: String
}

public struct Markers: Equatable, Sendable {
  public var drawing: String
  public var points: [MapPoint] = []
  public var rows: [MapRow] = []
}

/// One step of a garment drawing, on the drawing's own 200 by 320 grid.
public enum DrawStep: Equatable, Sendable {
  case move(Double, Double)
  case line(Double, Double)
  case quad(Double, Double, Double, Double)
  case close
  case circle(Double, Double, Double)
}

public struct GarmentMaps: Sendable {
  public struct XY: Decodable, Equatable, Sendable { public var x: Double; public var y: Double }
  enum Anchor: Decodable, Sendable {
    case one(XY)
    case sides(left: XY, right: XY)
    init(from decoder: Decoder) throws {
      struct Two: Decodable { var left: XY; var right: XY }
      if let t = try? Two(from: decoder) { self = .sides(left: t.left, right: t.right) } else { self = .one(try XY(from: decoder)) }
    }
  }
  struct File: Decodable {
    var drawingFor: [String: String?]
    var labels: [String: XY]
    var anchors: [String: [String: Anchor]]
  }

  /// The drawing's grid size.
  public static let width = 200.0
  public static let height = 320.0

  let file: File
  let sided: [String: String]
  public let drawings: [String: [DrawStep]]
  public var labels: [String: XY] { file.labels }

  public init(shared: URL, rules: Rules) throws {
    file = try JSONDecoder().decode(File.self, from: Data(contentsOf: shared.appending(path: "garments/anchors.json")))
    sided = rules.parts.mapValues(\.sided)
    var d: [String: [DrawStep]] = [:]
    for name in Set(file.drawingFor.values.compactMap { $0 } + ["tag"]) {
      d[name] = Self.parse(svg: try String(contentsOf: shared.appending(path: "garments/\(name).svg"), encoding: .utf8))
    }
    drawings = d
  }

  /// The drawing a garment uses. A garment with none uses the tag.
  public func drawing(for garment: String) -> String { (file.drawingFor[garment] ?? nil) ?? "tag" }

  /// Every line gets a marker at its part, or a row under the drawing when the drawing has no place for that part.
  /// A part that must have a side but has none lights both places in red.
  public func markers(garment: String, lines: [MapLine]) -> Markers {
    let drawing = drawing(for: garment)
    let anchors = file.anchors[drawing] ?? [:]
    var out = Markers(drawing: drawing)
    for l in lines {
      let noSide = sided[l.part] == "must" && l.side == .none
      let kind: MarkerKind = l.red || noSide ? .red : l.carried ? .yellow : .ink
      guard let a = anchors[l.part] else {
        out.rows.append(MapRow(part: l.part, kind: kind, lineId: l.id))
        continue
      }
      func push(_ p: XY) { out.points.append(MapPoint(x: p.x, y: p.y, kind: kind, lineId: l.id, part: l.part)) }
      switch a {
      case .one(let p): push(p)
      case .sides(let left, let right):
        switch l.side {
        case .left: push(left)
        case .right: push(right)
        default: push(left); push(right)
        }
      }
    }
    return out
  }

  /// Reads the paths and circles of a garment drawing. Only the commands the drawings use: M, L, H, V, Q and Z.
  public static func parse(svg: String) -> [DrawStep] {
    var steps: [DrawStep] = []
    let circle = try! NSRegularExpression(pattern: #"<circle cx="([\d.]+)" cy="([\d.]+)" r="([\d.]+)""#)
    let path = try! NSRegularExpression(pattern: #"<path d="([^"]*)""#)
    let ns = svg as NSString
    for m in path.matches(in: svg, range: NSRange(location: 0, length: ns.length)) {
      steps += parse(d: ns.substring(with: m.range(at: 1)))
    }
    for m in circle.matches(in: svg, range: NSRange(location: 0, length: ns.length)) {
      let v = (1...3).map { Double(ns.substring(with: m.range(at: $0)))! }
      steps.append(.circle(v[0], v[1], v[2]))
    }
    return steps
  }

  static func parse(d: String) -> [DrawStep] {
    var steps: [DrawStep] = []
    var tokens: [String] = []
    var current = ""
    for c in d {
      if c.isLetter {
        if !current.isEmpty { tokens.append(current); current = "" }
        tokens.append(String(c))
      } else if c == " " || c == "," {
        if !current.isEmpty { tokens.append(current); current = "" }
      } else {
        current.append(c)
      }
    }
    if !current.isEmpty { tokens.append(current) }
    var i = 0
    var x = 0.0
    var y = 0.0
    var command = ""
    func num() -> Double { defer { i += 1 }; return Double(tokens[i]) ?? 0 }
    while i < tokens.count {
      if tokens[i].first!.isLetter { command = tokens[i]; i += 1 }
      switch command {
      case "M": x = num(); y = num(); steps.append(.move(x, y)); command = "L"
      case "L": x = num(); y = num(); steps.append(.line(x, y))
      case "H": x = num(); steps.append(.line(x, y))
      case "V": y = num(); steps.append(.line(x, y))
      case "Q":
        let cx = num()
        let cy = num()
        x = num(); y = num()
        steps.append(.quad(cx, cy, x, y))
      case "Z": steps.append(.close)
      default: i += 1
      }
    }
    return steps
  }
}
