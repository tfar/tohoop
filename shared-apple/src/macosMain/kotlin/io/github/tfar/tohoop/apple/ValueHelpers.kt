package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.feature.lists.ListRow

// Kotlin value classes (ListId, ColorToken) reach Swift as opaque objects. These helpers give
// Swift their text and build them from text (ADR-0033: hand-written wrappers).

/** The color name of the list, for example "teal", or null for no color. */
public fun ListRow.colorName(): String? = color?.key

/** A key that is unique in the merged overview (ADR-0032): folder and list id. */
public fun ListRow.key(): String = "$folder/${id.value}"

public fun ListDraft.colorName(): String? = color?.key

public fun MoveTarget.colorName(): String? = color?.key

/** The color name of a folder mark (ADR-0032). */
public fun FolderLook.colorName(): String = color.key

/** A key for the move target. The top level has no id. */
public fun MoveTarget.key(): String = id?.value ?: ""

/** The color token for a name, or null for no color. */
public fun colorToken(name: String?): ColorToken? = name?.let(::ColorToken)

/** The list id as text, to open the list (TohoopKit.Screens.listDetail). */
public fun ListRow.idText(): String = id.value
