import ChalkLogic
import SwiftUI

/// The garment drawings from shared/garments, the same files the web and Android draw.
enum Drawings {
  nonisolated(unsafe) static var maps: GarmentMaps?
}

/// A garment's small drawing, for rows, tiles and headers.
struct GarmentIcon: View {
  var garment: Garment
  var size: CGFloat = 24
  /// The drawings' own line weight on their 200 by 320 grid.
  static let gridLine: CGFloat = 3

  var body: some View {
    GarmentDrawing(steps: Drawings.maps.map { $0.drawings[$0.drawing(for: garment.rawValue)] ?? [] } ?? [])
      .stroke(Tokens.ink, style: StrokeStyle(lineWidth: max(Tokens.Stroke.thin, size * Self.gridLine / GarmentMaps.height), lineCap: .round, lineJoin: .round))
      .frame(width: size, height: size)
      .accessibilityLabel(garment.title)
  }
}

/// One drawing, fitted into its frame and centred. The drawing's grid is 200 by 320.
nonisolated struct GarmentDrawing: Shape {
  var steps: [DrawStep]

  static func fit(_ rect: CGRect) -> (scale: CGFloat, x: CGFloat, y: CGFloat) {
    let s = min(rect.width / GarmentMaps.width, rect.height / GarmentMaps.height)
    return (s, rect.midX - GarmentMaps.width * s / 2, rect.midY - GarmentMaps.height * s / 2)
  }

  func path(in rect: CGRect) -> Path {
    let f = Self.fit(rect)
    func p(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: f.x + x * f.scale, y: f.y + y * f.scale) }
    var path = Path()
    for step in steps {
      switch step {
      case .move(let x, let y): path.move(to: p(x, y))
      case .line(let x, let y): path.addLine(to: p(x, y))
      case .quad(let cx, let cy, let x, let y): path.addQuadCurve(to: p(x, y), control: p(cx, cy))
      case .close: path.closeSubpath()
      case .circle(let x, let y, let r):
        let across = (r + r) * f.scale
        path.addEllipse(in: CGRect(x: f.x + (x - r) * f.scale, y: f.y + (y - r) * f.scale, width: across, height: across))
      }
    }
    return path
  }
}
