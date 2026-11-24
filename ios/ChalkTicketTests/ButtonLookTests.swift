import Testing

@testable import Chalk_Ticket

/// The shared rule for an off control (the kit's off look): a dashed outline, no fade, no tape fill.
@MainActor
struct ButtonLookTests {
  @Test func anOffStitchButtonHasADashedOutlineAndIsNotFaded() {
    let off = ButtonLook.look(filled: true, enabled: false)
    #expect(off.dash == [6, 4])
    #expect(!off.faded)
    #expect(!off.tape)
  }

  @Test func anOffOutlinedButtonHasADashedOutlineAndIsNotFaded() {
    let off = ButtonLook.look(filled: false, enabled: false)
    #expect(off.dash == [6, 4])
    #expect(!off.faded)
  }

  @Test func anOnButtonKeepsItsSolidOutline() {
    #expect(ButtonLook.look(filled: true, enabled: true) == ButtonLook(dash: [], faded: false, tape: true))
    #expect(ButtonLook.look(filled: false, enabled: true) == ButtonLook(dash: [], faded: false, tape: false))
  }
}
