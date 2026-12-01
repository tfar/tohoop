package io.github.tfar.tohoop.main

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import io.github.tfar.tohoop.core.model.ListId

/** Screens of the connected app. [Lists] is the root. */
internal sealed interface Route {
    data object Lists : Route

    data class ListDetail(
        val id: ListId,
        /** Focus the add field once, after "Add to list" from a widget or shortcut (ADR-0030). Not saved. */
        val focusAdd: Boolean = false,
    ) : Route

    data object People : Route

    data object Stats : Route

    /** All open tasks, grouped by due date (ADR-0035). */
    data object AllTasks : Route

    data object Settings : Route

    /** About Tohoop: version and licenses (ADR-0026). */
    data object About : Route
}

// Save the back stack as strings, so it survives configuration changes and process death.
internal val backStackSaver =
    listSaver<SnapshotStateList<Route>, String>(
        save = { stack -> stack.map { it.encode() } },
        restore = { saved -> mutableStateListOf(*saved.map(::decodeRoute).toTypedArray()) },
    )

private fun Route.encode(): String =
    when (this) {
        Route.Lists -> ""
        Route.People -> PEOPLE_KEY
        Route.Stats -> STATS_KEY
        Route.AllTasks -> ALL_TASKS_KEY
        Route.Settings -> SETTINGS_KEY
        Route.About -> ABOUT_KEY
        is Route.ListDetail -> LIST_PREFIX + id.value
    }

private fun decodeRoute(saved: String): Route =
    when {
        saved == PEOPLE_KEY -> Route.People
        saved == STATS_KEY -> Route.Stats
        saved == ALL_TASKS_KEY -> Route.AllTasks
        saved == SETTINGS_KEY -> Route.Settings
        saved == ABOUT_KEY -> Route.About
        saved.startsWith(LIST_PREFIX) -> Route.ListDetail(ListId(saved.removePrefix(LIST_PREFIX)))
        else -> Route.Lists
    }

private const val PEOPLE_KEY = "people"
private const val STATS_KEY = "stats"
private const val ALL_TASKS_KEY = "all-tasks"
private const val SETTINGS_KEY = "settings"
private const val ABOUT_KEY = "about"
private const val LIST_PREFIX = "list:"
