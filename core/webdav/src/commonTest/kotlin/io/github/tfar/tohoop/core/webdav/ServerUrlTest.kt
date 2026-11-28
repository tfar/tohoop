package io.github.tfar.tohoop.core.webdav

import kotlin.test.Test
import kotlin.test.assertEquals

class ServerUrlTest {
    private fun valid(input: String) = (ServerUrl.parse(input) as ServerUrlResult.Valid).url.toString()

    private fun problem(input: String) = (ServerUrl.parse(input) as ServerUrlResult.Invalid).problem

    @Test
    fun addsHttpsAndDropsTrailingSlashQueryAndFragment() {
        assertEquals("https://cloud.example.org", valid("cloud.example.org"))
        assertEquals("https://cloud.example.org/nextcloud", valid("  https://cloud.example.org/nextcloud/?x=1#top "))
        assertEquals("https://cloud.example.org:8443", valid("cloud.example.org:8443"))
    }

    @Test
    fun refusesUnsafeOrBrokenInput() {
        assertEquals(ServerUrlProblem.EMPTY, problem("   "))
        assertEquals(ServerUrlProblem.NOT_HTTPS, problem("http://192.168.1.10"))
        assertEquals(ServerUrlProblem.NOT_HTTPS, problem("ftp://cloud.example.org"))
        assertEquals(ServerUrlProblem.CONTAINS_CREDENTIALS, problem("https://anna:secret@cloud.example.org"))
        assertEquals(ServerUrlProblem.MALFORMED, problem("https://"))
    }
}
