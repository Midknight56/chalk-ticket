import Foundation
import Testing
@testable import ChalkLogic

/// The same checks as the web's garment map tests.
@Suite struct GarmentMapTests {
  let maps = try! GarmentMaps(shared: sharedURL, rules: rules)

  @Test func everyLeftAnchorMirrorsItsRight() {
    for (d, parts) in maps.file.anchors {
      for (p, a) in parts {
        guard case .sides(let left, let right) = a else { continue }
        #expect(left.x > 100, "\(d) \(p)")
        #expect(right.x == 200 - left.x, "\(d) \(p)")
        #expect(right.y == left.y, "\(d) \(p)")
      }
    }
  }

  @Test func everyPartOfEachGarmentHasAPlaceOrARow() {
    for (g, row) in rules.garments {
      for part in row.parts {
        let m = maps.markers(garment: g, lines: [MapLine(id: "x", part: part, side: .both, red: false)])
        #expect(m.points.count + m.rows.count > 0, "\(g) \(part)")
      }
    }
  }

  @Test func bothLightsBothAndLeftOnlyTheWearersLeft() {
    #expect(maps.markers(garment: "trousers", lines: [MapLine(id: "a", part: "leg_hem", side: .both, red: false)]).points.map(\.x) == [134, 66])
    #expect(maps.markers(garment: "trousers", lines: [MapLine(id: "a", part: "leg_hem", side: .left, red: false)]).points.map(\.x) == [134])
  }

  @Test func aMustPartWithNoSideLightsBothInRed() {
    let m = maps.markers(garment: "trousers", lines: [MapLine(id: "a", part: "knee", side: .none, red: false)])
    #expect(m.points.map(\.x) == [130, 70])
    #expect(m.points.map(\.kind) == [.red, .red])
  }

  @Test func otherHasOnlyRows() {
    let m = maps.markers(garment: "other", lines: [MapLine(id: "a", part: "waist", side: .none, red: false)])
    #expect(m.points.isEmpty)
    #expect(m.rows.map(\.part) == ["waist"])
    #expect(m.drawing == "tag")
  }

  @Test func carriedLinesAreYellow() {
    let m = maps.markers(garment: "skirt", lines: [MapLine(id: "a", part: "hem", side: .none, red: false, carried: true)])
    #expect(m.points.map(\.kind) == [.yellow])
  }

  @Test func everyDrawingIsRead() {
    for name in ["trousers", "skirt", "dress", "top", "jacket", "tag"] {
      let steps = maps.drawings[name] ?? []
      #expect(steps.count > 5, "\(name)")
      #expect(steps.first.map { if case .move = $0 { true } else { false } } == true, "\(name)")
    }
    #expect(maps.drawings["tag"]!.contains(.circle(100, 92, 9)))
    #expect(GarmentMaps.parse(d: "M44 14 H156 V30 H44 Z") == [.move(44, 14), .line(156, 14), .line(156, 30), .line(44, 30), .close])
    #expect(GarmentMaps.parse(d: "M60 125 Q100 132 140 125") == [.move(60, 125), .quad(100, 132, 140, 125)])
  }
}
