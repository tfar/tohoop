import TohoopKit
import XCTest
@testable import Tohoop

/// The Swift twin of OnboardingErrorMessagesTest: every Kotlin error has a message.
final class OnboardingMessageTests: XCTestCase {
    func testEveryErrorHasAMessage() {
        for error in OnboardingError.entries {
            XCTAssertNotNil(onboardingMessage(error), "No message for \(error.name)")
        }
    }
}
