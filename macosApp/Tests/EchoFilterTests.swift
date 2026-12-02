import XCTest
@testable import Tohoop

/// BoundField keeps fast typing: late echoes of sent text must not reset the field.
final class EchoFilterTests: XCTestCase {
    func testLateEchoesOfTypedTextAreIgnored() {
        var filter = EchoFilter()
        for text in ["2", "2 ", "2 l"] { filter.sent(text) }
        XCTAssertFalse(filter.adopts("2"), "an old echo while the user types on")
        XCTAssertFalse(filter.adopts("2 l"))
    }

    func testAChangeOfTheViewModelItselfIsTaken() {
        var filter = EchoFilter()
        filter.sent("Milch")
        XCTAssertFalse(filter.adopts("Milch"))
        XCTAssertTrue(filter.adopts(""), "the ViewModel cleared the field after Add")
    }

    func testAnEchoDropsOlderPendingValues() {
        var filter = EchoFilter()
        for text in ["a", "ab"] { filter.sent(text) }
        XCTAssertFalse(filter.adopts("ab"))
        XCTAssertTrue(filter.adopts("a"), "after the newest echo, older text is a real change")
    }
}
