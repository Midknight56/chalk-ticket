import ChalkLogic
import Foundation

/// Launch flags for screen tests. `-screen S4` opens a screen; `-seed` (debug builds only) fills an empty
/// install with a shop, one customer and four tickets.
enum Launch {
  static var screen: String? {
    let args = ProcessInfo.processInfo.arguments
    guard let i = args.firstIndex(of: "-screen"), i + 1 < args.count else { return nil }
    return args[i + 1]
  }

  static var seed: Bool { ProcessInfo.processInfo.arguments.contains("-seed") }
}

#if DEBUG
extension AppModel {
  func seedForScreens() {
    if shop == nil { startShop(unit: .cm, currency: "CAD") }
    guard tickets.isEmpty else { return }
    let now = Dates.stamp()
    let customer = Customer(id: ULID.make(), name: "Sam Okafor", phone: "902 555 0144", email: nil, createdAt: now, updatedAt: now)
    _ = saveCustomer(customer)
    let day = { (offset: Int) in Dates.today(now: Date().addingTimeInterval(Double(offset) * 86_400)) }
    var hem = makeTicket(number: newNumber(), garment: .trousers, label: "Navy wool, hem", due: day(-1), rush: false,
                         customerRef: customer.id)
    hem.fittingCount = 1
    hem.state = .fitted
    hem.openPins = 2
    _ = saveTicket(hem)
    var dress = makeTicket(number: newNumber(), garment: .dress, label: "Green silk, take in", due: day(2), rush: true,
                           customerRef: nil)
    dress.state = .approved
    dress.fittingCount = 2
    dress.currentVersion = 1
    dress.stale = true
    _ = saveTicket(dress)
    _ = saveTicket(makeTicket(number: newNumber(), garment: .jacket, label: "Grey tweed, sleeves", due: day(5), rush: false,
                              customerRef: nil))
    var shirt = makeTicket(number: newNumber(), garment: .shirt, label: "White cotton", due: day(1), rush: false, customerRef: nil)
    shirt.state = .ready
    _ = saveTicket(shirt)
  }
}
#endif
