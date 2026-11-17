import Foundation

// Records in the shapes of shared/schemas. The schema files are the truth; every write is checked against them.

enum Garment: String, Codable, CaseIterable, Identifiable {
  case trousers, jeans, skirt, dress, jacket, coat, shirt, other
  var id: String { rawValue }
  var title: String { rawValue.prefix(1).uppercased() + rawValue.dropFirst() }
  /// Stand in drawings until shared/garments lands.
  var symbol: String {
    switch self {
    case .trousers, .jeans: "figure.walk"
    case .skirt, .dress: "figure.dress.line.vertical.figure"
    case .jacket, .coat: "jacket"
    case .shirt: "tshirt"
    case .other: "tag"
    }
  }
}

enum TicketState: String, Codable, CaseIterable {
  case draft, fitted, approved, inWork = "in_work", ready, pickedUp = "picked_up", cancelled

  static let open: [TicketState] = [.draft, .fitted, .approved, .inWork, .ready]

  /// The state word on a card.
  var word: String {
    switch self {
    case .draft: "To read"
    case .fitted: "To approve"
    case .approved: "Approved"
    case .inWork: "In work"
    case .ready: "Ready"
    case .pickedUp: "Picked up"
    case .cancelled: "Cancelled"
    }
  }
}

struct Shop: Codable, Equatable {
  var schemaVersion = 1
  var shopId: String
  var shopName = ""
  var unit: String
  var currency: String
  var taxPct: Double = 0
  var rushPct: Double = 0
  var deviceOnly = false
  var secondReader = true
  var shareUsage = true
  var printName = false
  var deleting = false
  var createdAt: String
  var updatedAt: String
}

struct Allowance: Codable, Equatable {
  var part: String
  var side: String
  var amount: Double
  var unit: String
}

struct CutChoice: Codable, Equatable {
  var key: String
  var choice: String
  var nm: Int
  var instructionDigest: String
}

struct Ticket: Codable, Equatable, Identifiable {
  var schemaVersion = 1
  var id: String
  var number: String
  var garment: Garment
  var label: String
  var dueDate: String
  var rush: Bool
  var state: TicketState = .draft
  var fittingCount = 0
  var currentVersion = 0
  var approvedFittingSeq = 0
  var stale = false
  var openPins = 0
  var remarks: [String] = []
  var allowances: [Allowance] = []
  var cutChoices: [CutChoice] = []
  var paidMinor: Int?
  var pickedUpAt: String?
  var customerRef: String?
  var previousTicketId: String?
  var workVersionId: String?
  var currentVersionId: String?
  var createdAt: String
  var updatedAt: String
  var createdOn = "ios"
}

/// A customer. Kept only on this device, never in the account and never sent to a model.
struct Customer: Codable, Equatable, Identifiable {
  var id: String
  var name: String
  var phone: String?
  var email: String?
  var createdAt: String
  var updatedAt: String
}
