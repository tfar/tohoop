package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Text for a count, with a "one" and an "other" form.
 *
 * Use this instead of `pluralStringResource`: Compose Multiplatform 1.12 has no plural rules
 * for Low German (`nds`) and throws `NoSuchElementException` (found on 2026-11-28). English,
 * German and Low German share the CLDR rule "one for exactly 1, other otherwise", so two
 * strings cover all app languages (AGENTS.md §8.1). Both strings take the count as `%1$d`,
 * and [formatArgs] as `%2$s` and up.
 */
@Composable
public fun countText(
    count: Int,
    one: StringResource,
    other: StringResource,
    vararg formatArgs: Any,
): String = stringResource(pluralForm(count, one, other), count, *formatArgs)

/** The resource for [count]. Separate from [countText] so tests can check the rule. */
public fun pluralForm(
    count: Int,
    one: StringResource,
    other: StringResource,
): StringResource = if (count == 1) one else other
