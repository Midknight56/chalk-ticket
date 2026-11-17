import SwiftUI

/// Garment outlines drawn on a 24 by 24 grid, all with one line weight. Stand ins until shared/garments has the SVGs.
struct GarmentIcon: View {
  var garment: Garment
  var size: CGFloat = 24

  var body: some View {
    GarmentOutline(garment: garment)
      .stroke(Tokens.ink, style: StrokeStyle(lineWidth: min(3, max(1.4, size / 16)), lineCap: .round, lineJoin: .round))
      .frame(width: size, height: size)
      .accessibilityLabel(garment.title)
  }
}

nonisolated struct GarmentOutline: Shape {
  var garment: Garment

  func path(in rect: CGRect) -> Path {
    let s = min(rect.width, rect.height) / 24
    let ox = rect.midX - 12 * s
    let oy = rect.midY - 12 * s
    func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: ox + x * s, y: oy + y * s) }
    func poly(_ path: inout Path, _ pts: [(CGFloat, CGFloat)], close: Bool = true) {
      path.move(to: p(pts[0].0, pts[0].1))
      for q in pts.dropFirst() { path.addLine(to: p(q.0, q.1)) }
      if close { path.closeSubpath() }
    }
    func dot(_ path: inout Path, _ x: CGFloat, _ y: CGFloat) {
      path.addEllipse(in: CGRect(x: ox + (x - 0.45) * s, y: oy + (y - 0.45) * s, width: 0.9 * s, height: 0.9 * s))
    }
    var path = Path()
    switch garment {
    case .trousers, .jeans:
      poly(&path, [(6.5, 2.5), (17.5, 2.5), (17.5, 4.5), (6.5, 4.5)])
      poly(&path, [(6.5, 4.5), (5, 21.5), (10.5, 21.5), (12, 9), (13.5, 21.5), (19, 21.5), (17.5, 4.5)], close: false)
      poly(&path, [(12, 4.5), (12, 9)], close: false)
      if garment == .jeans {
        path.move(to: p(6.8, 7.8))
        path.addQuadCurve(to: p(9.6, 4.5), control: p(9.2, 7.6))
        path.move(to: p(17.2, 7.8))
        path.addQuadCurve(to: p(14.4, 4.5), control: p(14.8, 7.6))
        dot(&path, 9.4, 5.6)
        dot(&path, 14.6, 5.6)
        poly(&path, [(5.6, 19.8), (10.2, 19.8)], close: false)
        poly(&path, [(13.8, 19.8), (18.4, 19.8)], close: false)
      }
    case .skirt:
      poly(&path, [(7.5, 3), (16.5, 3), (16.5, 5.5), (7.5, 5.5)])
      poly(&path, [(7.5, 5.5), (4, 20.5), (20, 20.5), (16.5, 5.5)], close: false)
      poly(&path, [(10.5, 5.5), (9, 20.5)], close: false)
      poly(&path, [(13.5, 5.5), (15, 20.5)], close: false)
    case .dress:
      poly(&path, [(9, 1.5), (9, 5)], close: false)
      poly(&path, [(15, 1.5), (15, 5)], close: false)
      path.move(to: p(9, 5))
      path.addQuadCurve(to: p(15, 5), control: p(12, 8.5))
      poly(&path, [(15, 5), (16, 8.5), (14.6, 11), (19.5, 22.5), (4.5, 22.5), (9.4, 11), (8, 8.5), (9, 5)], close: false)
      poly(&path, [(9.4, 11), (14.6, 11)], close: false)
    case .shirt:
      poly(&path, [(8.5, 3), (3, 6.5), (5, 10.5), (7.5, 9.2), (7.5, 21.5), (16.5, 21.5), (16.5, 9.2), (19, 10.5),
                   (21, 6.5), (15.5, 3)], close: false)
      poly(&path, [(8.5, 3), (12, 6.5), (15.5, 3)], close: false)
      poly(&path, [(12, 6.5), (12, 21.5)], close: false)
      dot(&path, 13.3, 10.5)
      dot(&path, 13.3, 14.5)
    case .jacket, .coat:
      let hem: CGFloat = garment == .coat ? 23 : 19
      let cuff: CGFloat = garment == .coat ? 17 : 15.5
      poly(&path, [(8.5, 2.5), (3.5, 5), (2.5, cuff), (5, cuff), (6.5, 8.5), (6.5, hem), (17.5, hem), (17.5, 8.5),
                   (19, cuff), (21.5, cuff), (20.5, 5), (15.5, 2.5)], close: false)
      poly(&path, [(8.5, 2.5), (12, 11), (15.5, 2.5)], close: false)
      poly(&path, [(12, 11), (12, hem)], close: false)
      poly(&path, [(8.5, 2.5), (10, 7.5), (9, 8.5)], close: false)
      poly(&path, [(15.5, 2.5), (14, 7.5), (15, 8.5)], close: false)
      if garment == .coat {
        poly(&path, [(6.5, 14), (17.5, 14)], close: false)
        dot(&path, 10.5, 12)
        dot(&path, 13.5, 12)
        dot(&path, 10.5, 17)
        dot(&path, 13.5, 17)
      } else {
        dot(&path, 13.3, 13.5)
        dot(&path, 13.3, 16.5)
      }
    case .other:
      poly(&path, [(4, 11), (12.5, 2.5), (21.5, 2.5), (21.5, 11.5), (13, 20)])
      path.addEllipse(in: CGRect(x: ox + 16.5 * s, y: oy + 6 * s, width: 2 * s, height: 2 * s))
    }
    return path
  }
}

#Preview {
  HStack {
    ForEach(Garment.allCases, id: \.self) { GarmentIcon(garment: $0, size: 40) }
  }
  .padding()
}
