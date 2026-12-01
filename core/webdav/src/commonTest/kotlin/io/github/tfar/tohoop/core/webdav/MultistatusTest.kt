package io.github.tfar.tohoop.core.webdav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultistatusTest {
    @Test
    fun parsesNextcloudStyleResponse() {
        val xml =
            """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns">
              <d:response>
                <d:href>/remote.php/dav/files/anna/Tohoop/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype><d:getetag>"abc123"</d:getetag></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/anna/Tohoop/K%C3%BCche%20Liste/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>https://cloud.example.org/remote.php/dav/files/anna/Tohoop/tohoop.json</d:href>
                <d:propstat><d:prop><d:resourcetype/><d:getetag>W/"e2"</d:getetag></d:prop></d:propstat>
              </d:response>
            </d:multistatus>
            """.trimIndent()
        val entries = Multistatus.parse(xml).getOrThrow()
        assertEquals(
            listOf(
                DavEntry("/remote.php/dav/files/anna/Tohoop", isCollection = true, etag = "abc123"),
                DavEntry("/remote.php/dav/files/anna/Tohoop/Küche Liste", isCollection = true, etag = null),
                DavEntry("/remote.php/dav/files/anna/Tohoop/tohoop.json", isCollection = false, etag = "e2"),
            ),
            entries,
        )
    }

    @Test
    fun readsFileSizesAndIgnoresInvalidOnes() {
        val xml =
            """
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/dav/a.zst</d:href><d:propstat><d:prop><d:getcontentlength>224</d:getcontentlength></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/b.zst</d:href><d:propstat><d:prop><d:getcontentlength>-5</d:getcontentlength></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/c.zst</d:href><d:propstat><d:prop><d:getcontentlength>lots</d:getcontentlength></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/d/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
            </d:multistatus>
            """.trimIndent()
        assertEquals(listOf(224L, null, null, null), Multistatus.parse(xml).getOrThrow().map { it.size })
    }

    @Test
    fun refusesDocumentTypeDeclarations() {
        val xml = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY a "aaaa">]><d:multistatus xmlns:d="DAV:"/>"""
        assertTrue(Multistatus.parse(xml).isFailure)
    }

    @Test
    fun refusesMalformedXml() {
        assertTrue(Multistatus.parse("<d:multistatus xmlns:d=\"DAV:\"><d:response>").isFailure)
    }
}
