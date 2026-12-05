package io.github.tfar.tohoop.core.model

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** An active link code of a person (ADR-0015). */
public data class LinkOffer(
    val code: String,
    val expires: Instant,
) {
    public fun isValidAt(now: Instant): Boolean = now < expires
}

/** The content of a link QR code (ADR-0015). */
public data class LinkRequest(
    val repoId: String,
    val user: UserId,
    val code: String,
)

/** Link codes and the link QR format (ADR-0015). Input is untrusted: parsing never throws. */
public object LinkCodes {
    /** No 0, O, 1, I or L: easy to read aloud and to type. Typed and scanned codes use this alphabet. */
    public const val ALPHABET: String = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    /**
     * The characters of new codes: [ALPHABET] without the vowels A, E, U and Y, so a code cannot
     * spell a word. Codes of older versions still use [ALPHABET], so input accepts all of it.
     */
    private const val GENERATED_ALPHABET: String = "BCDFGHJKMNPQRSTVWXZ23456789"
    public const val LENGTH: Int = 6
    public val VALIDITY: Duration = 15.minutes

    private const val SCHEME_PREFIX = "tohoop://link?"
    private const val VERSION = "1"
    private const val MAX_URI_LENGTH = 512
    private const val MAX_ID_LENGTH = 64

    public fun generate(random: Random): String =
        (1..LENGTH)
            .map {
                GENERATED_ALPHABET[random.nextInt(GENERATED_ALPHABET.length)]
            }.joinToString("")

    /** Upper case without spaces and dashes; null if it cannot be a code. */
    public fun normalize(input: String): String? {
        val cleaned = input.uppercase().filterNot { it == ' ' || it == '-' }
        return cleaned.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    // Ids are UUID-based and need no URL escaping.
    public fun toUri(request: LinkRequest): String =
        "${SCHEME_PREFIX}v=$VERSION&repo=${request.repoId}&user=${request.user.value}&code=${request.code}"

    /** Parses a scanned QR text. Returns null for anything that is not a valid version 1 link. */
    public fun parseUri(text: String): LinkRequest? {
        if (text.length > MAX_URI_LENGTH || !text.startsWith(SCHEME_PREFIX)) return null
        val params =
            text
                .removePrefix(SCHEME_PREFIX)
                .split('&')
                .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                .toMap()
        // Anything that needs escaping is rejected, not decoded.
        val repo = params["repo"]?.takeIf { it.isSafeId() }
        val user = params["user"]?.takeIf { it.isSafeId() }
        val code = params["code"]?.let(::normalize)
        val request = if (repo != null && user != null && code != null) LinkRequest(repo, UserId(user), code) else null
        return request.takeIf { params["v"] == VERSION }
    }

    private fun String.isSafeId(): Boolean =
        isNotEmpty() && length <= MAX_ID_LENGTH && all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
