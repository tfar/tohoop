package io.github.tfar.tohoop.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime

/** The notification settings of all shared folders, in one place of the settings. */
public data class NotificationSettingsUi(
    val folders: List<FolderNotifications> = emptyList(),
)

/** My notification settings in one shared folder (ADR-0013, ADR-0017, ADR-0053 rule 5). */
public data class FolderNotifications(
    /** The folder's local id, for the events. */
    val folder: String,
    /** The folder name. The screens show it only when there is more than one folder. */
    val name: String,
    val summaryTime: LocalTime,
    val behindReminder: Boolean,
    /** Every list of the folder, by name, with whether it is in my daily summary. */
    val lists: List<ListNotifyRow>,
)

/** One list and whether my daily summary includes it: the shared setting or my override. */
public data class ListNotifyRow(
    val id: ListId,
    val name: String,
    val on: Boolean,
)

/**
 * My notification settings across all shared folders. Before, the summary time sat in each
 * list's dialog, and the "behind" reminder in the statistics. [connected] gives the connected
 * folders; [folders] gives their names and changes when a folder is added or removed.
 */
public class NotificationSettingsViewModel(
    private val connected: suspend () -> List<SessionState.Connected>,
    folders: StateFlow<List<FolderInfo>>,
) : ViewModel() {
    private var sessions: Map<String, SessionState.Connected> = emptyMap()
    private val current = MutableStateFlow(NotificationSettingsUi())
    public val state: StateFlow<NotificationSettingsUi> = current.asStateFlow()

    init {
        viewModelScope.launch {
            var following: Job? = null
            // A changed set of folders follows the views of the new set; the old ones stop.
            folders.collect { infos ->
                following?.cancelAndJoin()
                val all = connected()
                sessions = all.associateBy { it.account.localId }
                following = launch { folderStates(infos, all).collect { current.value = NotificationSettingsUi(it) } }
            }
        }
    }

    private fun folderStates(
        infos: List<FolderInfo>,
        all: List<SessionState.Connected>,
    ): Flow<List<FolderNotifications>> {
        if (all.isEmpty()) return flowOf(emptyList())
        val names = infos.associate { it.localId to it.name }
        return combine(
            all.map { session ->
                session.coordinator.view.map { view ->
                    val name = names[session.account.localId]?.takeIf { it.isNotBlank() } ?: session.account.displayName
                    folderState(session, name, view)
                }
            },
        ) { it.toList() }
    }

    /** My summary time in [folder]. */
    public fun onSummaryTime(
        folder: String,
        time: LocalTime,
    ) {
        val session = sessions[folder] ?: return
        viewModelScope.launch { session.commands.notifications.setMySummaryTime(time) }
    }

    /** My "you're behind" reminder in [folder] (ADR-0053 rule 5). */
    public fun onBehindReminder(
        folder: String,
        on: Boolean,
    ) {
        val session = sessions[folder] ?: return
        viewModelScope.launch { session.commands.time.setBehindReminder(on) }
    }

    /**
     * Includes [list] in my summary or leaves it out. A choice equal to the shared setting
     * clears my override, so later changes of the shared setting reach me again.
     */
    public fun onListNotify(
        folder: String,
        list: ListId,
        on: Boolean,
    ) {
        val session = sessions[folder] ?: return
        val shared =
            session.coordinator.view.value.lists[list]
                ?.notify ?: return
        viewModelScope.launch {
            session.commands.notifications.setMyOverride(list, on.takeIf { it != shared })
        }
    }

    private fun folderState(
        session: SessionState.Connected,
        name: String,
        view: RepositoryView,
    ): FolderNotifications {
        val mine = view.notificationSettings[session.account.userId] ?: NotificationSettings()
        val lists =
            view.lists.values
                .sortedBy { it.name.lowercase() }
                .map { ListNotifyRow(it.id, it.name, mine.listOverrides[it.id] ?: it.notify) }
        return FolderNotifications(session.account.localId, name, mine.summaryTime, mine.behindReminder, lists)
    }
}
