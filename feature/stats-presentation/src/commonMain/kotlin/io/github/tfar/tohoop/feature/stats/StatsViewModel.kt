package io.github.tfar.tohoop.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.FolderFacts
import io.github.tfar.tohoop.core.data.FolderFileStats
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.folderFacts
import io.github.tfar.tohoop.core.model.Award
import io.github.tfar.tohoop.core.model.AwardScope
import io.github.tfar.tohoop.core.model.Awards
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.EarnedAward
import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Statistics
import io.github.tfar.tohoop.core.model.StatsInput
import io.github.tfar.tohoop.core.model.StatsPeriod
import io.github.tfar.tohoop.core.model.TaskHistory
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskStats
import io.github.tfar.tohoop.core.model.TimePeriod
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration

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

/** The folder's files on the server (ADR-0034): loading, unknown (offline), or known. */
public sealed interface ServerFiles {
    public data object Loading : ServerFiles

    public data object Unknown : ServerFiles

    public data class Known(
        val stats: FolderFileStats,
    ) : ServerFiles
}

public data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val people: List<Bar> = emptyList(),
    val lists: List<Bar> = emptyList(),
    val tasks: List<TaskRow> = emptyList(),
    val heatMap: HeatMapUi? = null,
    /** The "Shared folder" section (ADR-0034, issue #21). */
    val facts: FolderFacts? = null,
    val files: ServerFiles = ServerFiles.Loading,
    /** Household awards, oldest first; everyone sees them (ADR-0038 rule 3, issue #53). */
    val awards: List<EarnedAward> = emptyList(),
    /** My awards, oldest first; only I see them. */
    val myAwards: List<EarnedAward> = emptyList(),
    /** An award this device has not shown yet: the screen plays the milestone burst once (ADR-0023). */
    val newAward: Award? = null,
    /** The opened task of "Per task" with its statistics (ADR-0038 rule 1, issue #51). */
    val task: TaskDetail? = null,
    /** Tracked time (ADR-0053). */
    val time: TimeStatsUi = TimeStatsUi(),
)

/** One repeating task's statistics, opened from "Per task" (ADR-0038 rule 1). */
public data class TaskDetail(
    val id: TaskId,
    val title: String,
    val stats: TaskStats,
    /** Who did it how often, most first; no ranking words in the UI. */
    val people: List<PersonTimes>,
    /** Tracked time of the task and its average per occurrence (ADR-0053 rule 3). */
    val time: Duration = Duration.ZERO,
    val averageTime: Duration? = null,
) {
    /** For the native app, which cannot read a Kotlin [Duration]. */
    val timeMinutes: Long get() = time.inWholeMinutes
    val averageMinutes: Long? get() = averageTime?.inWholeMinutes
}

/** A person and how often they did a task. */
public data class PersonTimes(
    val person: PersonLabel,
    val count: Int,
)

/** Statistics of the repository (G6). Counts are occurrences (ADR-0011 rule 5). */
public class StatsViewModel(
    private val session: SessionState.Connected,
    private val clock: Clock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    private val preferences: ViewPreferences = ViewPreferences.InMemory(),
) : ViewModel() {
    private val period = MutableStateFlow(StatsPeriod.WEEK)
    private val files = MutableStateFlow<ServerFiles>(ServerFiles.Loading)
    private val folder = session.account.localId
    private val opened = MutableStateFlow<TaskId?>(null)
    private val celebrated = MutableStateFlow<Set<Award>>(emptySet())
    private val seenAtStart = MutableStateFlow<Set<Award>?>(null)
    private val highscorePeriod = MutableStateFlow(TimePeriod.WEEK)

    public val state: StateFlow<StatsUiState> =
        combine(
            session.coordinator.view,
            combine(period, files, highscorePeriod, ::Triple),
            preferences.awards(folder),
            opened,
            combine(celebrated, seenAtStart, ::Pair),
        ) { view, (selected, server, scores), remembered, task, (shown, seen) ->
            val earned = earned(view)
            val all = remembered + earned.filterKeys { it !in remembered }
            val fresh = seen?.let { known -> earned.keys.filter { it !in known && it !in shown } }.orEmpty()
            build(view, selected).copy(
                facts = folderFacts(view, clock.now(), zone),
                files = server,
                awards = all.awards(AwardScope.HOUSEHOLD),
                myAwards = all.awards(AwardScope.PERSONAL),
                newAward = fresh.minOrNull(),
                task = task?.let { detail(view, it) },
                time =
                    TimeStatsBuilder.build(
                        view,
                        selected,
                        scores,
                        view.notificationSettings[session.account.userId]?.behindReminder ?: true,
                        clock.now(),
                        zone,
                    ),
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, StatsUiState())

    init {
        // The server numbers load once per screen; they are not cached (ADR-0034).
        viewModelScope.launch { files.value = session.files.stats()?.let(ServerFiles::Known) ?: ServerFiles.Unknown }
        // Awards are new if this device has not shown them; it remembers them from now on (ADR-0038).
        viewModelScope.launch {
            seenAtStart.value = preferences.awards(folder).first().keys
            session.coordinator.view.collect { view -> preferences.rememberAwards(folder, earned(view)) }
        }
    }

    public fun onPeriod(selected: StatsPeriod) {
        period.value = selected
    }

    /** Opens the statistics of one repeating task from "Per task" (ADR-0038 rule 1). */
    public fun onOpenTask(id: TaskId) {
        opened.value = id
    }

    public fun onCloseTask() {
        opened.value = null
    }

    /** The "Time" section (ADR-0053). */
    public val time: TimeEvents = TimeEvents()

    public inner class TimeEvents internal constructor() {
        /** The period of the high scores: day, week, month or quarter (ADR-0053 rule 4). */
        public fun onHighscorePeriod(selected: TimePeriod) {
            highscorePeriod.value = selected
        }

        /** "Compare time" for the whole household (ADR-0053 rule 4). */
        public fun onCompareTime(on: Boolean) {
            viewModelScope.launch { session.commands.time.setCompareTime(on) }
        }

        /** My reminder when I am behind this week (ADR-0053 rule 5). */
        public fun onBehindReminder(on: Boolean) {
            viewModelScope.launch { session.commands.time.setBehindReminder(on) }
        }
    }

    /** The burst for [award] has played; the next new award gets its own. */
    public fun onCelebrated(award: Award) {
        celebrated.update { it + award }
    }

    /** Household awards and my personal awards, earned by the history (ADR-0038 rule 3). */
    private fun earned(view: RepositoryView): Map<Award, LocalDate> {
        val input = StatsInput(view.completions, view.folded)
        val today = clock.now().toLocalDateTime(zone).date
        val compare = view.lists.values.any { it.compareTime }
        return (
            Awards.household(view.tasks.values, input, today, zone) +
                Awards.personal(session.account.userId, input, zone, view.tasks.values, today, compare)
        ).associate { it.award to it.on }
    }

    private fun Map<Award, LocalDate>.awards(scope: AwardScope): List<EarnedAward> =
        filterKeys { it.scope == scope }
            .map { (award, day) -> EarnedAward(award, day) }
            .sortedWith(compareBy({ it.on }, { it.award.ordinal }))

    private fun detail(
        view: RepositoryView,
        id: TaskId,
    ): TaskDetail? {
        val task = view.tasks[id]
        val today = clock.now().toLocalDateTime(zone).date
        val input = StatsInput(view.completions, view.folded)
        return task?.let { TaskHistory.stats(it, input, today, zone) }?.let { stats ->
            val people =
                stats.byUser
                    .map { (user, count) -> PersonTimes(PersonLabel.of(user, view.users[user]), count) }
                    .sortedWith(compareByDescending<PersonTimes> { it.count }.thenBy { it.person.text.lowercase() })
            val time = task.timeLog.fold(Duration.ZERO) { sum, entry -> sum + entry.length(clock.now()) }
            TaskDetail(task.id, task.title, stats, people, time, TimeStatsBuilder.average(view, id, clock.now()))
        }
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
