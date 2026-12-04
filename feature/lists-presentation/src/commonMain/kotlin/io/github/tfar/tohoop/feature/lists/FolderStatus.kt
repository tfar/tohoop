package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.model.Pause
import io.github.tfar.tohoop.core.sync.SyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** Sync state of one shared folder for the "Sync" dialog (ADR-0050). */
public data class FolderSync(
    val folder: String,
    val name: String,
    val lastSuccess: Instant?,
    /** Local changes waiting for upload. */
    val waiting: Int,
    /** The last sync failed. */
    val failed: Boolean,
)

/** The pause of one shared folder (ADR-0047). */
public data class FolderPause(
    val folder: String,
    val name: String,
    val pause: Pause,
)

/** Household pauses and sync details of the overview's folders (ADR-0047, ADR-0050). */
public data class FolderStatusUiState(
    val pauses: List<FolderPause> = emptyList(),
    val syncs: List<FolderSync> = emptyList(),
    val today: LocalDate? = null,
) {
    /** The newest successful sync of all folders. */
    val lastSuccess: Instant? get() = syncs.mapNotNull { it.lastSuccess }.maxOrNull()

    /** Changes of all folders waiting for upload. */
    val waiting: Int get() = syncs.sumOf { it.waiting }
}

/** Pause and sync status for [ListsViewModel], in its scope. */
public class FolderStatus internal constructor(
    private val sources: List<FolderSource>,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val timeZone: () -> TimeZone,
) {
    public val state: StateFlow<FolderStatusUiState> =
        combine(
            sources.map { source ->
                val c = source.session.coordinator
                combine(c.view, c.waiting, c.lastSuccess, c.lastOutcome) { view, waiting, success, outcome ->
                    val name = source.name.ifEmpty { source.session.account.displayName }
                    val failed = (outcome as? SyncOutcome.Completed)?.result?.let { it !is SyncResult.Success } == true
                    val pause =
                        view.lists.values
                            .mapNotNull { it.pause }
                            .maxByOrNull { it.until }
                    FolderSync(source.folder, name, success, waiting, failed) to
                        pause?.let { FolderPause(source.folder, name, it) }
                }
            },
        ) { parts ->
            FolderStatusUiState(
                pauses = parts.mapNotNull { it.second }.filter { it.pause.until > today() },
                syncs = parts.map { it.first },
                today = today(),
            )
        }.stateIn(scope, SharingStarted.Eagerly, FolderStatusUiState())

    /** Pauses the chores of [folder] from today up to [until] (ADR-0047). */
    public fun onPause(
        folder: String,
        until: LocalDate,
    ) {
        val today = today()
        if (until <= today) return
        val session = sources.first { it.folder == folder }.session
        scope.launch { session.commands.household.setPause(Pause(today, until)) }
    }

    /** Ends the pause of [folder]: chores are due again from today. */
    public fun onEndPause(folder: String) {
        val session = sources.first { it.folder == folder }.session
        val pause =
            state.value.pauses
                .firstOrNull { it.folder == folder }
                ?.pause ?: return
        val today = today()
        scope.launch {
            session.commands.household.setPause(if (pause.from < today) Pause(pause.from, today) else null)
        }
    }

    /** "Sync now" in the Sync dialog. */
    public fun onSyncNow() {
        sources.forEach { source -> scope.launch { source.session.coordinator.sync(SyncTrigger.MANUAL) } }
    }

    private fun today(): LocalDate = clock.now().toLocalDateTime(timeZone()).date
}
