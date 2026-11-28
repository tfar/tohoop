package io.github.tfar.tohoop.feature.onboarding

import kotlin.test.Test
import kotlin.test.assertEquals

class OnboardingErrorMessagesTest {
    @Test
    fun everyErrorHasAMessage() {
        assertEquals(OnboardingError.entries.toSet(), ERROR_MESSAGES.keys)
    }
}
