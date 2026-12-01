package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.core.data.SessionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The folders of the merged overview (ADR-0032), in folder order with name and look, or null
 * when the overview shows one folder: "All folders" is off, or fewer than two folders are open.
 * Compose and the SwiftUI app (ADR-0033) both use it.
 */
public fun overviewSources(
    folders: Flow<List<FolderInfo>>,
    allFolders: Flow<Boolean>,
    openSessions: suspend () -> List<SessionState.Connected>,
): Flow<List<FolderSource>?> =
    combine(folders, allFolders) { list, all -> list.takeIf { all && it.size > 1 } }
        .distinctUntilChanged()
        .map { merged ->
            merged
                ?.let { list ->
                    val open = openSessions().associateBy { it.account.localId }
                    list.mapNotNull { folder ->
                        open[folder.localId]?.let { FolderSource(it, folder.name, folder.look) }
                    }
                }?.takeIf { it.size > 1 }
        }
