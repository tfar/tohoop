package io.github.tfar.tohoop.core.webdav

import io.ktor.http.decodeURLPart
import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.XmlException
import nl.adaptivity.xmlutil.XmlReader
import nl.adaptivity.xmlutil.xmlStreaming

/** One `<d:response>` of a WebDAV multistatus answer. */
internal data class DavEntry(
    /** Decoded path of the resource, without a trailing slash. */
    val path: String,
    val isCollection: Boolean,
    val etag: String?,
    /** `getcontentlength` in bytes, if the server sent a valid one (ADR-0034). */
    val size: Long? = null,
)

/** Parses PROPFIND answers (RFC 4918). The server is untrusted, so the parser is strict. */
internal object Multistatus {
    private const val DAV = "DAV:"

    /** Parses [xml]. Fails if it is not a valid multistatus document. */
    fun parse(xml: String): Result<List<DavEntry>> =
        if ("<!DOCTYPE" in xml || "<!ENTITY" in xml) {
            // No document type declarations: they enable entity expansion attacks.
            Result.failure(IllegalArgumentException("Document type declarations are not allowed"))
        } else {
            try {
                Result.success(readEntries(xml))
            } catch (e: XmlException) {
                Result.failure(IllegalArgumentException("Malformed multistatus document", e))
            } catch (e: IllegalStateException) {
                // The parser reports some structure errors this way. Server input must never crash the app.
                Result.failure(IllegalArgumentException("Malformed multistatus document", e))
            }
        }

    private fun readEntries(xml: String): List<DavEntry> {
        val reader = xmlStreaming.newGenericReader(xml)
        val collector = EntryCollector()
        while (reader.hasNext()) {
            when (reader.next()) {
                EventType.START_ELEMENT -> collector.start(davName(reader))
                EventType.TEXT, EventType.CDSECT, EventType.ENTITY_REF -> collector.text(reader.text)
                EventType.END_ELEMENT -> collector.end(davName(reader))
                else -> Unit
            }
        }
        return collector.entries
    }

    /** The local name of the current element, if it is in the DAV: namespace. Call only on element events. */
    private fun davName(reader: XmlReader): String? = reader.localName.takeIf { reader.namespaceURI == DAV }

    /** Collects `href`, `getetag` and `collection` per `response`. Element names are in the DAV: namespace. */
    private class EntryCollector {
        val entries = mutableListOf<DavEntry>()
        private var href: String? = null
        private var etag: String? = null
        private var collection = false
        private var size: Long? = null
        private val text = StringBuilder()

        fun start(davName: String?) {
            text.clear()
            when (davName) {
                "response" -> {
                    href = null
                    etag = null
                    collection = false
                    size = null
                }

                "collection" -> {
                    collection = true
                }
            }
        }

        fun text(value: String) {
            text.append(value)
        }

        fun end(davName: String?) {
            when (davName) {
                "href" -> {
                    href = text.toString().trim()
                }

                "getetag" -> {
                    etag =
                        text
                            .toString()
                            .trim()
                            .removePrefix("W/")
                            .trim('"')
                }

                "getcontentlength" -> {
                    // Untrusted input: only plain non-negative numbers count.
                    size =
                        text
                            .toString()
                            .trim()
                            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                            ?.toLongOrNull()
                }

                "response" -> {
                    href?.let { entries += DavEntry(DavPath.fromHref(it), collection, etag, size) }
                }
            }
        }
    }
}

internal object DavPath {
    /** Turns an href (absolute URL or path, percent-encoded) into a decoded path without a trailing slash. */
    fun fromHref(href: String): String {
        val path = if ("://" in href) "/" + href.substringAfter("://").substringAfter('/', "") else href
        return path.trimEnd('/').split('/').joinToString("/") { it.decodeURLPart() }
    }
}
