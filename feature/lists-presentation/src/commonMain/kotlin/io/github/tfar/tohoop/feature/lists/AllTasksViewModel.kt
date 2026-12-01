package io.github.tfar.tohoop.feature.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.minuteTicker
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** The groups of the "All tasks" view (ADR-0035), in screen order. */
public enum class DueGroup { OVERDUE, TODAY, NEXT_7_DAYS, NO_DATE }

/** One task in the "All tasks" view. [due] is null for one-time tasks. */
public data class AllTaskRow(
    val id: TaskId,
    val title: String,
    val quantity: String?,
    val listId: ListId,
    val listName: String,
    val folder: String,
    val repeating: Boolean,
    val due: LocalDate?,
    /** The folder mark in the merged overview (ADR-0032); null with one folder. */
    val mark: FolderChoice? = null,
)

public data class TaskGroup(
    val group: DueGroup,
    val rows: List<AllTaskRow>,
)

/** Immutable UI state of the "All tasks" view (AGENTS.md §4.2). */
public data class AllTasksUiState(
    val groups: List<TaskGroup> = emptyList(),
    val today: LocalDate? = null,
)

/**
 * All open top-level tasks of the shown folders, grouped by due date (ADR-0035, issue #22).
 * The check completes a task in its own folder's session.
 */
public class AllTasksViewModel(
    private val sources: List<FolderSource>,
    clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    ticker: Flow<Instant> = minuteTicker(clock),
) : ViewModel() {
    init {
        require(sources.isNotEmpty()) { "The view needs at least one folder" }
    }

    /** Marks only with more than one folder (ADR-0032). */
    private val marks: Map<String, FolderChoice> =
        if (sources.size > 1) {
            sources
                .mapNotNull { source ->
                    source.look?.let {
                        source.folder to
                            FolderChoice(source.folder, source.name, it)
                    }
                }.toMap()
        } else {
            emptyMap()
        }

    public val state: StateFlow<AllTasksUiState> =
        combine(combine(sources.map { it.session.coordinator.view }) { it.toList() }, ticker) { views, now ->
            val zone = timeZone()
            val rows =
                sources.zip(views).flatMap { (source, view) ->
                    openRows(view, source.folder, marks[source.folder], now, zone)
                }
            AllTasksUiState(groupRows(rows, now.toLocalDateTime(zone).date), now.toLocalDateTime(zone).date)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AllTasksUiState())

    /** Completes [row]: a one-time task becomes done, a repeating task gets a completion (ADR-0011). */
    public fun onCheck(row: AllTaskRow) {
        val commands = sources.first { it.folder == row.folder }.session.commands
        viewModelScope.launch {
            if (row.repeating) commands.completions.complete(row.id) else commands.tasks.setDone(row.id, true)
        }
    }
}

/** The open top-level tasks of one folder with their due dates. */
internal fun openRows(
    view: RepositoryView,
    folder: String,
    mark: FolderChoice?,
    now: Instant,
    zone: TimeZone,
): List<AllTaskRow> =
    view.tasks.values
        .filter { it.parentId == null && (it.recurrence != null || !it.done) }
        .sortedBy { it.sortKey }
        .map { task ->
            val due =
                task.recurrence?.let {
                    Scheduler
                        .schedule(task, view.completions, now, zone)
                        .due
                        ?.toLocalDateTime(zone)
                        ?.date
                }
            AllTaskRow(
                id = task.id,
                title = task.title,
                quantity = task.quantity,
                listId = task.listId,
                listName = view.lists[task.listId]?.name.orEmpty(),
                folder = folder,
                repeating = task.recurrence != null,
                due = due,
                mark = mark,
            )
        }

/** Puts [rows] into the groups of ADR-0035; empty groups are left out. */
internal fun groupRows(
    rows: List<AllTaskRow>,
    today: LocalDate,
): List<TaskGroup> {
    val lastAhead = today.plus(DatePeriod(days = DAYS_AHEAD))
    val byGroup =
        rows.groupBy { row ->
            val due = row.due
            when {
                !row.repeating -> DueGroup.NO_DATE
                due == null -> null
                due < today -> DueGroup.OVERDUE
                due == today -> DueGroup.TODAY
                due <= lastAhead -> DueGroup.NEXT_7_DAYS
                else -> null
            }
        }
    return DueGroup.entries.mapNotNull { group ->
        val list = byGroup[group].orEmpty()
        val sorted =
            if (group == DueGroup.NO_DATE) {
                // Rows arrive in each list's order; a stable sort keeps it within a list.
                list.sortedBy { it.listName.lowercase() }
            } else {
                list.sortedWith(compareBy({ it.due }, { it.title.lowercase() }))
            }
        sorted.takeIf { it.isNotEmpty() }?.let { TaskGroup(group, it) }
    }
}

/** "Next 7 days": tomorrow up to seven days from today (ADR-0035). */
private const val DAYS_AHEAD = 7
