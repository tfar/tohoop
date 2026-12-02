import XCTest
@testable import Tohoop

/// The Swift twin of ByteSizeTest: base 1000, small files never "0 kB" (ADR-0034).
final class ByteSizeTests: XCTestCase {
    func testUnitsAndRounding() {
        XCTAssertEqual(ByteSize.text(2048), L10n.Ui.sizeKb(3.formatted()))
        XCTAssertEqual(ByteSize.text(224), L10n.Ui.sizeKb(1.formatted()))
        XCTAssertEqual(ByteSize.text(1_500_000), L10n.Ui.sizeMb(1.5.formatted(.number.precision(.fractionLength(1)))))
    }
}
