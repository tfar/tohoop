package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/** A list in one of the shared folders: where shared text, widgets and shortcuts add items (ADR-0030). */
public data class ListTarget(
    val folder: String,
    val folderName: String,
    val list: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val kind: ListKind,
    val favorite: Boolean,
)

/** An open item that a list widget shows (ADR-0030). */
public data class WidgetItem(
    val id: TaskId,
    val title: String,
    val quantity: String?,
)

/**
 * Lists across all shared folders (ADR-0017), for the entry points outside the app's screens.
 * [connected] gives the connected folders, [folders] their names (SessionManager in the app).
 */
public class ListTargets(
    private val connected: suspend () -> List<SessionState.Connected>,
    private val folders: () -> List<FolderInfo>,
) {
    /** All lists: favorites first, then the shown folder, then by name. */
    public suspend fun all(): List<ListTarget> {
        val connected = connected()
        val folders = folders().associateBy { it.localId }
        return connected
            .flatMap { session ->
                val view = session.coordinator.view.value
                val folder = folders[session.account.localId]
                val favorites = view.favorites[session.account.userId].orEmpty()
                view.lists.values.map { list ->
                    ListTarget(
                        folder = session.account.localId,
                        folderName = folder?.name.orEmpty(),
                        list = list.id,
                        name = list.name,
                        emoji = list.emoji,
                        color = list.color,
                        kind = list.kind,
                        favorite = list.id in favorites,
                    )
                }
            }.sortedWith(
                compareByDescending<ListTarget> { it.favorite }
                    .thenByDescending { folders[it.folder]?.active == true }
                    .thenBy { it.name.lowercase() },
            )
    }

    /** The connected session of [folder], or null when the folder was removed. */
    public suspend fun session(folder: String): SessionState.Connected? =
        connected().firstOrNull {
            it.account.localId ==
                folder
        }
}

/**
 * The open top-level items of [list] for a widget, in the list's manual order. Open means:
 * not done, or repeating and due (Scheduler.isOpen). Pure, so tests call it directly.
 */
public fun widgetItems(
    view: RepositoryView,
    list: ListId,
    now: Instant,
    timeZone: TimeZone,
): List<WidgetItem> =
    view.tasks.values
        .filter { it.listId == list && it.parentId == null && Scheduler.isOpen(it, view.completions, now, timeZone) }
        .sortedBy { it.sortKey }
        .map { WidgetItem(it.id, it.title, it.quantity) }
