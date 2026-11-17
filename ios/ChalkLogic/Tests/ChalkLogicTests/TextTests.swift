import ChalkLogic
import Foundation
import Testing

struct DigestTests {
  @Test func cases_() throws {
    for c in cases("digest.json", "cases") {
      let want = c["sha256"] as! String
      if let text = c["text"] as? String {
        #expect(Digest.sha256Hex(text) == want)
        continue
      }
      let canonical = c["canonical"] as! String
      #expect(try Digest.canonicalJson(c["value"]!) == canonical)
      #expect(Digest.sha256Hex(canonical) == want)
    }
  }

  @Test func refusesFractions() {
    #expect(throws: Digest.Failure.self) { try Digest.canonicalJson(["a": 1.5]) }
  }
}

struct MaskTests {
  @Test func cases_() {
    for c in cases("mask.json", "cases") {
      #expect(Mask.mask(c["text"] as! String, customerName: c["customer"] as? String) == c["expect"] as! String, "\(c)")
    }
  }
}

extension MaskTests {
  /// spec 6h: a phone is 7 or more digits with a run of 3. Six digits stay as typed.
  @Test func sevenDigitsIsTheEdge() {
    #expect(Mask.mask("call 555 1234 after 5") == "call [phone] after 5")
    #expect(Mask.mask("hem 555 123 seams") == "hem 555 123 seams")
  }
}

struct SentenceTests {
  let s = Sentences(rules)

  @Test func cases_() {
    for c in cases("sentences.json", "cases") {
      let l = c["line"] as! [String: Any]
      let got = s.sentence(part: l["part"] as! String, side: Side(rawValue: l["side"] as! String)!, op: l["op"] as! String,
                           kind: EntryKind(rawValue: l["kind"] as! String)!, nm: l["nm"] as? Int,
                           unit: l["unit"] as? String ?? "none", remark: l["remark"] as? String)
      #expect(got == c["expect"] as! String, "\(c)")
    }
  }
}
