package io.github.tfar.tohoop.feature.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.minuteTicker
import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.Turns
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** The groups of the "All tasks" view (ADR-0035), in screen order. */
public enum class DueGroup {
    OVERDUE,
    TODAY,
    NEXT_7_DAYS,

    /** One-time tasks due after the next 7 days (ADR-0041 rule 3). */
    LATER,
    NO_DATE,
}

/** One task in the "All tasks" view. [due] is null for a one-time task without a due date. */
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
    val effort: Effort? = null,
    /** Whose turn the chore is (ADR-0048). */
    val turn: PersonLabel? = null,
)

public data class TaskGroup(
    val group: DueGroup,
    val rows: List<AllTaskRow>,
)

/** Immutable UI state of the "All tasks" view (AGENTS.md §4.2). */
public data class AllTasksUiState(
    val groups: List<TaskGroup> = emptyList(),
    val today: LocalDate? = null,
    /** Repeating tasks are overdue or due today: "Plan the day" is offered (ADR-0040 rule 5). */
    val canPlan: Boolean = false,
    /** "Plan the day" is open; null when closed. */
    val plan: PlanUi? = null,
    /** Only quick tasks are shown, a setting of this device (ADR-0051). */
    val quickOnly: Boolean = false,
)

/**
 * "Plan the day" (ADR-0040 rule 5): one card at a time, oldest first. [card] is null when no
 * task is left; [left] counts the cards still to go, this one included.
 */
public data class PlanUi(
    val card: AllTaskRow?,
    val left: Int,
)

/**
 * All open top-level tasks of the shown folders, grouped by due date (ADR-0035, issue #22).
 * The check completes a task in its own folder's session.
 */
public class AllTasksViewModel(
    private val sources: List<FolderSource>,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    ticker: Flow<Instant> = minuteTicker(clock),
    private val preferences: ViewPreferences = ViewPreferences.InMemory(),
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

    /** The cards set aside with "Later" while the plan is open; null when it is closed. */
    private val planning = MutableStateFlow<Set<Pair<String, TaskId>>?>(null)

    public val state: StateFlow<AllTasksUiState> =
        combine(allViews(), ticker, planning, preferences.quickOnly) { views, now, later, quick ->
            val zone = timeZone()
            val today = now.toLocalDateTime(zone).date
            val rows =
                sources
                    .zip(views)
                    .flatMap { (source, view) -> openRows(view, source.folder, marks[source.folder], now, zone) }
                    .filter { !quick || it.effort == Effort.QUICK }
            val due = planRows(rows, today)
            AllTasksUiState(
                groups = groupRows(rows, today),
                today = today,
                canPlan = due.isNotEmpty(),
                plan = later?.let { set -> due.filterNot { (it.folder to it.id) in set }.toPlan() },
                quickOnly = quick,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AllTasksUiState())

    private fun allViews() = combine(sources.map { it.session.coordinator.view }) { it.toList() }

    private fun List<AllTaskRow>.toPlan() = PlanUi(firstOrNull(), size)

    /** "Quick tasks only" on this device (ADR-0051). */
    public fun onQuickOnly(quick: Boolean) {
        viewModelScope.launch { preferences.setQuickOnly(quick) }
    }

    /** Opens "Plan the day", for example from the daily summary notification (ADR-0040 rule 5). */
    public fun onPlanStart() {
        planning.value = emptySet()
    }

    public fun onPlanClose() {
        planning.value = null
    }

    /** "Later": leaves the task as it is and shows the next card. */
    public fun onPlanLater(row: AllTaskRow) {
        planning.update { it?.plus(row.folder to row.id) }
    }

    /** "Skip this time" on a card (ADR-0040). One-time tasks cannot be skipped. */
    public fun onSkip(row: AllTaskRow) {
        if (!row.repeating) return
        val commands = commandsOf(row)
        viewModelScope.launch { commands.completions.skip(row.id, clock.now(), timeZone()) }
    }

    /** "Postpone" on a card: to [date], for example tomorrow (ADR-0040). */
    public fun onPostponeTo(
        row: AllTaskRow,
        date: LocalDate,
    ) {
        val commands = commandsOf(row)
        viewModelScope.launch {
            // A one-time task gets a new due date (ADR-0040 rule 6).
            if (row.repeating) {
                commands.completions.postponeTo(row.id, date, clock.now(), timeZone())
            } else {
                commands.tasks.setDue(row.id, date, postponed = true)
            }
        }
    }

    private fun commandsOf(row: AllTaskRow) = sources.first { it.folder == row.folder }.session.commands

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
                Scheduler
                    .schedule(task, view.completions, now, zone)
                    .due
                    ?.toLocalDateTime(zone)
                    ?.date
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
                effort = task.effort,
                turn = Turns.of(task, view.completions, now, zone)?.let { PersonLabel.of(it, view.users[it]) },
            )
        }

/** The cards of "Plan the day": tasks overdue or due today, oldest first (ADR-0040, ADR-0041). */
internal fun planRows(
    rows: List<AllTaskRow>,
    today: LocalDate,
): List<AllTaskRow> =
    rows
        .filter { row -> row.due?.let { it <= today } == true }
        .sortedWith(compareBy({ it.due }, { it.title.lowercase() }, { it.id.value }))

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
                due == null -> if (row.repeating) null else DueGroup.NO_DATE

                due < today -> DueGroup.OVERDUE

                due == today -> DueGroup.TODAY

                due <= lastAhead -> DueGroup.NEXT_7_DAYS

                // Repeating tasks show their next week only (ADR-0035); dated tasks show all (ADR-0041).
                row.repeating -> null

                else -> DueGroup.LATER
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
