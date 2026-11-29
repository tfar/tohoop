package io.github.tfar.tohoop.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Statistics
import io.github.tfar.tohoop.core.model.StatsInput
import io.github.tfar.tohoop.core.model.StatsPeriod
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * One bar: a person or a list with its count. A person's bar has [person]; [name] is then
 * the nickname, or null for a person who left.
 */
public data class Bar(
    val key: String,
    val name: String?,
    val emoji: String?,
    val color: ColorToken?,
    val count: Int,
    val person: PersonLabel? = null,
)

public data class TaskRow(
    val id: TaskId,
    val title: String,
    val listName: String,
    val count: Int,
    val lastDone: LocalDate?,
    val people: List<PersonLabel>,
)

public data class HeatMapUi(
    val days: List<HeatMapDay>,
    val today: LocalDate,
    val total: Int,
    val activeDays: Int,
    val busiest: HeatMapDay?,
)

public data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val people: List<Bar> = emptyList(),
    val lists: List<Bar> = emptyList(),
    val tasks: List<TaskRow> = emptyList(),
    val heatMap: HeatMapUi? = null,
)

/** Statistics of the repository (G6). Counts are occurrences (ADR-0011 rule 5). */
public class StatsViewModel(
    session: SessionState.Connected,
    private val clock: Clock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {
    private val period = MutableStateFlow(StatsPeriod.WEEK)

    public val state: StateFlow<StatsUiState> =
        combine(session.coordinator.view, period) { view, selected -> build(view, selected) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, StatsUiState())

    public fun onPeriod(selected: StatsPeriod) {
        period.value = selected
    }

    private fun build(
        view: RepositoryView,
        selected: StatsPeriod,
    ): StatsUiState {
        val today = clock.now().toLocalDateTime(zone).date
        val from = Statistics.periodStart(selected, today)
        // Completions older than 90 days come as monthly counts after compaction (ADR-0003 rule 3).
        val input = StatsInput(view.completions, view.folded)
        val person = { user: UserId -> PersonLabel.of(user, view.users[user]) }
        val people =
            Statistics.countByUser(input, from, zone).map { (id, count) ->
                val user = view.users[id]
                Bar(id.value, user?.nickname, user?.avatarEmoji, user?.color, count, person(id))
            }
        val lists =
            Statistics.countByList(input, from, zone, view.tasks).mapNotNull { (id, count) ->
                view.lists[id]?.let { Bar(id.value, it.name, it.emoji, it.color, count) }
            }
        val tasks =
            Statistics.countByTask(input, from, zone).mapNotNull { count ->
                val task = view.tasks[count.taskId] ?: return@mapNotNull null
                TaskRow(
                    id = task.id,
                    title = task.title,
                    listName = view.lists[task.listId]?.name.orEmpty(),
                    count = count.count,
                    lastDone = count.lastDone,
                    people = count.users.map(person).sortedBy { it.text.lowercase() },
                )
            }
        return StatsUiState(selected, people.sortedByCount(), lists.sortedByCount(), tasks, heatMap(input, today))
    }

    private fun heatMap(
        input: StatsInput,
        today: LocalDate,
    ): HeatMapUi {
        val days = Statistics.heatMap(input, today, zone)
        val active = days.filter { it.count > 0 }
        // A busiest day says something only if one day had more than one; ties go to the newest day.
        val busiest = active.lastOrNull { it.count == active.maxOf { day -> day.count } }?.takeIf { it.count > 1 }
        return HeatMapUi(days, today, active.sumOf { it.count }, active.size, busiest)
    }
}

private fun List<Bar>.sortedByCount() =
    sortedWith(
        compareByDescending<Bar> {
            it.count
        }.thenBy { it.name.orEmpty().lowercase() },
    )
