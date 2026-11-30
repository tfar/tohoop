package io.github.tfar.tohoop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Requests from the desktop menus wait until a screen handles them (ADR-0025). */
class AppRequestsTest {
    @Test
    fun theSameRequestTwiceIsTwoRequests() {
        val requests = AppRequests()
        requests.send(AppRequest.ABOUT)
        val first = requests.requests.value
        requests.send(AppRequest.ABOUT)
        val second = requests.requests.value
        assertEquals(AppRequest.ABOUT, second?.request)
        assertEquals(first?.id?.plus(1), second?.id)
    }

    @Test
    fun doneClearsOnlyTheHandledRequest() {
        val requests = AppRequests()
        requests.send(AppRequest.NEW_LIST)
        val handled = requireNotNull(requests.requests.value)
        requests.send(AppRequest.SETTINGS)
        requests.done(handled)
        assertEquals(AppRequest.SETTINGS, requests.requests.value?.request, "a newer request stays")
        requests.done(requireNotNull(requests.requests.value))
        assertNull(requests.requests.value)
    }
}
