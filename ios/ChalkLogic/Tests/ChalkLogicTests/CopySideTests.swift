import ChalkLogic
import Testing

/// CH-IOS-GAPS 25.5, R-33 (spec C: "Translation swaps left and right while keeping all numbers ... Mark explanation
/// review failure"; Android CopySideTest): the check reads each left and right in the shared side words
/// (strings.es.json and strings.fr.json "sides", with the feminine form), so a swap or a drop fails with "side".
struct CopySideTests {
  let en = ["Shorten left leg 2 cm.", "Take in right sleeve 1.5 cm."]
  let table = try! CopyTable(rules: rules)

  @Test func aSpanishCopyThatSwapsOrDropsASideFails() {
    let es = CopyCheck.sides(table, .es)
    #expect(CopyCheck.check(en, ["Acortar la pierna izquierda 2 cm.", "Estrechar la manga derecha 1,5 cm."], sides: es) == nil)
    #expect(CopyCheck.check(en, ["Acortar la pierna derecha 2 cm.", "Estrechar la manga izquierda 1,5 cm."], sides: es) == "side")
    #expect(CopyCheck.check(en, ["Acortar la pierna 2 cm.", "Estrechar la manga derecha 1,5 cm."], sides: es) == "side")
  }

  @Test func aFrenchCopyThatSwapsASideFails() {
    let fr = CopyCheck.sides(table, .fr)
    #expect(CopyCheck.check(en, ["Raccourcir la jambe gauche 2 cm.", "Resserrer la manche droite 1,5 cm."], sides: fr) == nil)
    #expect(CopyCheck.check(en, ["Raccourcir la jambe droite 2 cm.", "Resserrer la manche gauche 1,5 cm."], sides: fr) == "side")
  }

  @Test func numbersAndUnitsAreStillCheckedFirst() {
    #expect(CopyCheck.check(en, ["Acortar la pierna izquierda 3 cm.", "Estrechar la manga derecha 1,5 cm."], sides: CopyCheck.sides(table, .es)) == "numbers")
  }
}
