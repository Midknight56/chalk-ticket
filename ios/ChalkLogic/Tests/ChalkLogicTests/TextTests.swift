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
  /// A phone is 7 or more digits with a run of 3. Six digits stay as typed.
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

/// One and many forms in the shared strings: {n|pin|pins} is "pin" when n is 1, else "pins".
struct PluralTests {
  let s = rules.strings

  @Test func footerReadsRightForZeroOneAndTwo() {
    #expect(Sentences.fill(s["s6.footer"]!, ["lines": "0", "pins": "0", "dropped": "0"]) == "0 lines. 0 pins left. 0 dropped.")
    #expect(Sentences.fill(s["s6.footer"]!, ["lines": "1", "pins": "1", "dropped": "1"]) == "1 line. 1 pin left. 1 dropped.")
    #expect(Sentences.fill(s["s6.footer"]!, ["lines": "2", "pins": "2", "dropped": "2"]) == "2 lines. 2 pins left. 2 dropped.")
  }

  @Test func otherCountsReadRight() {
    let one = [
      "s4.lineCount": "1 line", "s4.pinCount": "1 pin", "s6.signalLost": "Signal lost. 1 sentence not read.",
      "s15.backupSummary": "1 ticket, 1 newer on this device", "s17.size": "Size: 1 byte.",
      "s17.appText": "Application text: 1 byte.", "s19.tickets": "1 ticket", "s21.movePreview": "1 ticket will move.",
    ]
    for (k, want) in one { #expect(Sentences.fill(s[k]!, ["n": "1", "newer": "1"]) == want, "\(k)") }
    #expect(Sentences.fill(s["s13.done"]!, ["added": "1", "dropped": "0"]) == "1 row added. 0 dropped.")
    #expect(Sentences.fill(s["s19.tickets"]!, ["n": "2"]) == "2 tickets")
    #expect(Sentences.fill(s["s4.pinCount"]!, ["n": "0"]) == "0 pins")
  }

  @Test func aMissingCountLeavesTheFormAsItWas() {
    #expect(Sentences.fill("{n} {n|pin|pins}", [:]) == "{n} {n|pin|pins}")
  }
}
