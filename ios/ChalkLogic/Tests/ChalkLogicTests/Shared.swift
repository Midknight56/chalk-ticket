import ChalkLogic
import Foundation

/// The repo's `shared/` folder, found from this file's place in the tree.
let sharedURL = URL(fileURLWithPath: #filePath)
  .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
  .deletingLastPathComponent().deletingLastPathComponent().appending(path: "shared")

let rules = try! Rules(shared: sharedURL)

func fixture(_ name: String) -> [String: Any] {
  let data = try! Data(contentsOf: sharedURL.appending(path: "fixtures/\(name)"))
  return try! JSONSerialization.jsonObject(with: data) as! [String: Any]
}

func cases(_ file: String, _ key: String) -> [[String: Any]] {
  fixture(file)[key] as! [[String: Any]]
}
