package io.github.tfar.tohoop.core.ui

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId

/** A place in the "Move to…" sheet. A null [id] is the top level of the list tree. */
public data class MoveTarget(
    val id: ListId?,
    val name: String,
    val emoji: String? = null,
    val color: ColorToken? = null,
    val depth: Int = 0,
    /** The item is here now. Shown, but it cannot be picked. */
    val current: Boolean = false,
)
