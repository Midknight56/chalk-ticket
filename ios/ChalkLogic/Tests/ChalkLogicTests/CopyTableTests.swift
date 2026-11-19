import ChalkLogic
import Testing

/// The customer copy's fixed table (16.A6, web/src/data/copy.ts copyRows): code built rows in English, Spanish or French.
struct CopyTableTests {
  let table = try! CopyTable(rules: rules)
  let lines = [
    CopyLine(part: "leg_hem", side: "left", op: "shorten", kind: "change", nm: 20_000_000, unit: "cm", cut: "cut", sentence: "Shorten the left leg hem by 2 cm."),
    CopyLine(part: "waist", side: "none", op: "take_in", kind: "finished", nm: 15_000_000, unit: "cm", cut: "na", sentence: "Waist finished 1.5 cm."),
    CopyLine(part: "sleeve_hem", side: "both", op: "lengthen", kind: "change", nm: nil, unit: nil, cut: "turn_up", sentence: "Lengthen both sleeves."),
  ]

  @Test func englishRowsUseTheShownNamesAndTheFixedWarnings() {
    let r = table.rows(lines, .en)
    #expect(r[0] == CopyRow(part: rules.parts["leg_hem"]!.shown, op: rules.ops["shorten"]!.shown, side: rules.strings["side.left"]!,
                            amount: "2 cm", warning: rules.strings["fixed.cut"]))
    #expect(r[1].op == "Finished" && r[1].side == "" && r[1].warning == nil)
    #expect(r[2].amount == "" && r[2].warning == rules.strings["fixed.turn_up"])
  }

  @Test func spanishAndFrenchRowsComeFromTheirFiles() {
    let es = table.rows(lines, .es)
    #expect(es[0].warning == table.dict(.es).fixed["cut"] && es[0].side == table.dict(.es).sides["left"])
    let fr = table.rows(lines, .fr)
    #expect(fr[1].op == "Mesure finale" && fr[2].side == "les deux")
    #expect(table.dict(.fr).fixed["title"] == "Ce que nous allons faire")
  }

  @Test func theEnglishTitleIsTheFixedKey() {
    #expect(table.dict(.en).fixed["title"] == rules.strings["fixed.title"])
    #expect(table.dict(.en).fields["finished"] == "Finished")
  }

  /// CH-IOS-GAPS 22.1 (spec C line 3383): a fixed table no person has reviewed carries "Check this translation." in its
  /// own language until a review receipt (`"reviewed": true`) exists. English is the code owned original.
  @Test func anUnreviewedTableCarriesCheckThisTranslation() {
    #expect(table.dict(.es).checkNote == "Revise esta traducción.")
    #expect(table.dict(.fr).checkNote == "Vérifiez cette traduction.")
    #expect(table.dict(.en).checkNote == nil)
  }
}
