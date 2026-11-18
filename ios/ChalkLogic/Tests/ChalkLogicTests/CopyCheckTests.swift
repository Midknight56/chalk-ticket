import ChalkLogic
import Testing

/// The cases of shared/logic/copyCheck.test.ts (C7, spec 5g).
struct CopyCheckTests {
  let en = ["Shorten the left leg hem by 2 cm.", "Take in the waist by 1.5 cm."]

  @Test func passesAFaithfulTranslationADecimalCommaCountsAsAPoint() {
    #expect(CopyCheck.check(en, ["Acortar el bajo izquierdo 2 cm.", "Estrechar la cintura 1,5 cm."]) == nil)
  }

  @Test func failsAWrongCountAChangedNumberALostUnitOrAnEmptySentence() {
    #expect(CopyCheck.check(en, ["Acortar 2 cm."]) == "count")
    #expect(CopyCheck.check(en, ["Acortar el bajo izquierdo 3 cm.", "Estrechar la cintura 1,5 cm."]) == "numbers")
    #expect(CopyCheck.check(en, ["Acortar el bajo izquierdo 2.", "Estrechar la cintura 1,5 cm."]) == "unit")
    #expect(CopyCheck.check(en, ["  ", "Estrechar la cintura 1,5 cm."]) == "empty")
  }

  @Test func foldsSentencesIntoCallsOfAtMostN() {
    let s = (0..<14).map { "S\($0)" }
    #expect(CopyCheck.fold(s, 6).map(\.count) == [6, 6, 2])
    #expect(CopyCheck.fold(s, 1).count == 14)
  }
}
