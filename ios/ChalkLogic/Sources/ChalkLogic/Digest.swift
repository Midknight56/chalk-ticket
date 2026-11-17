import CryptoKit
import Foundation

// Port of shared/logic/digest.ts: canonical JSON (16.A4) and SHA-256.

public enum Digest {
  public enum Failure: Error { case notWhole, unsupported }

  /// SHA-256 of the UTF-8 bytes of `text`, as lower case hex.
  public static func sha256Hex(_ text: String) -> String {
    SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
  }

  /// Canonical JSON: keys sorted by UTF-16 code unit, no spaces, arrays in order, whole numbers only (16.A4).
  /// `value` is what JSONSerialization gives: NSNull, NSNumber, String, arrays and dictionaries.
  public static func canonicalJson(_ value: Any) throws -> String {
    switch value {
    case is NSNull: return "null"
    case let s as String: return quote(s)
    case let n as NSNumber:
      if CFGetTypeID(n) == CFBooleanGetTypeID() { return n.boolValue ? "true" : "false" }
      let d = n.doubleValue
      guard d.rounded() == d, abs(d) <= 9_007_199_254_740_991 else { throw Failure.notWhole }
      return String(n.int64Value)
    case let a as [Any]: return "[" + (try a.map(canonicalJson).joined(separator: ",")) + "]"
    case let o as [String: Any]:
      let keys = o.keys.sorted { Array($0.utf16).lexicographicallyPrecedes(Array($1.utf16)) }
      return "{" + (try keys.map { "\(quote($0)):\(try canonicalJson(o[$0]!))" }.joined(separator: ",")) + "}"
    default: throw Failure.unsupported
    }
  }

  public static func approvalDigest(_ draft: Any) throws -> String { sha256Hex(try canonicalJson(draft)) }

  /// The string escaping of JavaScript's JSON.stringify.
  static func quote(_ s: String) -> String {
    var out = "\""
    for u in s.unicodeScalars {
      switch u {
      case "\"": out += "\\\""
      case "\\": out += "\\\\"
      case "\u{08}": out += "\\b"
      case "\u{0C}": out += "\\f"
      case "\n": out += "\\n"
      case "\r": out += "\\r"
      case "\t": out += "\\t"
      default:
        if u.value < 0x20 { out += String(format: "\\u%04x", u.value) } else { out.unicodeScalars.append(u) }
      }
    }
    return out + "\""
  }
}
