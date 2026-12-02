package io.github.tfar.tohoop.main

import io.github.tfar.tohoop.core.ui.resources.ic_bar_chart
import io.github.tfar.tohoop.core.ui.resources.ic_group
import io.github.tfar.tohoop.core.ui.resources.ic_schedule
import io.github.tfar.tohoop.core.ui.resources.ic_view_agenda
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.all_tasks_action
import io.github.tfar.tohoop.resources.menu_lists
import io.github.tfar.tohoop.resources.nav_people
import io.github.tfar.tohoop.resources.stats_action
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** The destinations of the navigation bar or rail, in screen order (ADR-0037). */
internal enum class Destination(
    val route: Route,
    val icon: DrawableResource,
    val label: StringResource,
) {
    LISTS(Route.Lists, UiRes.drawable.ic_view_agenda, Res.string.menu_lists),
    ALL_TASKS(Route.AllTasks, UiRes.drawable.ic_schedule, Res.string.all_tasks_action),
    STATS(Route.Stats, UiRes.drawable.ic_bar_chart, Res.string.stats_action),
    PEOPLE(Route.People, UiRes.drawable.ic_group, Res.string.nav_people),
}

/** The destination the back stack is in: the newest destination on it. Settings and About belong to Lists. */
internal fun List<Route>.destination(): Destination =
    Destination.entries.lastOrNull { it != Destination.LISTS && it.route in this } ?: Destination.LISTS

/** True if the top screen is a destination's first screen, so a compact window shows the bar. */
internal fun List<Route>.atDestinationRoot(): Boolean = Destination.entries.any { it.route == lastOrNull() }

/**
 * Opens [destination]: Lists stays at the root, the destination goes on top. Choosing the
 * shown destination again goes back to its first screen (ADR-0037).
 */
internal fun MutableList<Route>.select(destination: Destination) {
    retainAll { it == Route.Lists }
    if (destination != Destination.LISTS) add(destination.route)
}
