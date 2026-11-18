import SwiftUI

/// The work screens a ticket opens, pushed on the Queue or History stack.
enum Route: Hashable {
  case note(ticketId: String, fittingId: String?)
  case review(ticketId: String, fittingId: String)
  case compare(ticketId: String)
  case approve(ticketId: String)
  case paper(ticketId: String, versionId: String)
  case pickup(ticketId: String)
  case copy(ticketId: String)
}

extension View {
  /// Registers every work screen on a stack whose path is `path`.
  func workRoutes(_ path: Binding<NavigationPath>, showGate: @escaping () -> Void) -> some View {
    navigationDestination(for: String.self) { id in TicketScreen(ticketId: id, showGate: showGate, path: path) }
      .navigationDestination(for: Route.self) { route in
        switch route {
        case let .note(t, f): NoteScreen(ticketId: t, fittingId: f, path: path)
        case let .review(t, f): ReviewScreen(ticketId: t, fittingId: f)
        case let .compare(t): CompareScreen(ticketId: t)
        case let .approve(t): ApproveScreen(ticketId: t, path: path)
        case let .paper(t, v): PaperScreen(ticketId: t, versionId: v)
        case let .pickup(t): PickupScreen(ticketId: t, path: path)
        case let .copy(t): CustomerCopyScreen(ticketId: t)
        }
      }
  }
}
