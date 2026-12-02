package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.feature.people.DeviceRow
import io.github.tfar.tohoop.feature.people.OfferUi
import io.github.tfar.tohoop.feature.people.PersonRow
import io.github.tfar.tohoop.feature.people.ProfileDraft

// Helpers for the People view of the SwiftUI app (ADR-0033: hand-written wrappers).

public fun ProfileDraft.withNickname(nickname: String): ProfileDraft = copy(nickname = nickname)

public fun ProfileDraft.withEmoji(emoji: String): ProfileDraft = copy(emoji = emoji)

/** Null for no color. */
public fun ProfileDraft.withColor(name: String?): ProfileDraft = copy(color = name?.let(::ColorToken))

public fun ProfileDraft.colorName(): String? = color?.key

/** The color of a person, for the QR code accent and the avatar. */
public fun PersonRow.colorName(): String? = person.color?.key

public fun PersonRow.key(): String = person.id.value

public fun DeviceRow.key(): String = id.value

/** When the link code expires, as seconds since 1970. */
public fun OfferUi.expiresEpochSeconds(): Long = expires.epochSeconds

/** The code in groups of three, like "K7P 2QX", easy to read aloud and to type. */
public fun OfferUi.spacedCode(): String = code.chunked(CODE_GROUP).joinToString(" ")

private const val CODE_GROUP = 3
