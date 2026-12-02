package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.ListTarget
import io.github.tfar.tohoop.core.model.DueSummary

// Helpers for the desktop integration of the SwiftUI app (ADR-0025, ADR-0030).

/** A key for a quick add target, unique across folders. */
public fun ListTarget.key(): String = "$folder/${list.value}"

public fun ListTarget.colorName(): String? = color?.key

/** Up to three task names of the summary, as the Compose SummaryText; more end with "…". */
public fun DueSummary.taskNames(): String {
    val names = tasks.take(MAX_TITLES).map { it.title }
    return if (tasks.size > MAX_TITLES) names.joinToString(", ") + ", …" else names.joinToString(", ")
}

private const val MAX_TITLES = 3
