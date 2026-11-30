package io.github.tfar.tohoop.android

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.glance.appwidget.updateAll
import io.github.tfar.tohoop.core.data.ListTarget
import io.github.tfar.tohoop.core.data.ListTargets
import io.github.tfar.tohoop.core.data.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the parts of Tohoop outside the app up to date (ADR-0030): list widgets and the
 * "Add to <list>" shortcuts for favorite lists. They follow every change of every shared
 * folder, local or synced, after a short pause.
 */
internal class OutsideSurfaces(
    private val context: Context,
    private val sessions: SessionManager,
    private val targets: ListTargets,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            sessions.folderList.collectLatest {
                val views = sessions.allSessions().map { it.coordinator.view }
                if (views.isEmpty()) {
                    refresh()
                } else {
                    merge(*views.toTypedArray()).collectLatest {
                        delay(PAUSE)
                        refresh()
                    }
                }
            }
        }
    }

    private suspend fun refresh() {
        ListWidget().updateAll(context)
        publishShortcuts(targets.all().filter { it.favorite }.take(MAX_SHORTCUTS))
    }

    private fun publishShortcuts(favorites: List<ListTarget>) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcuts =
            favorites.map { target ->
                val link = ListLink(target.folder, target.list, focusAdd = true)
                ShortcutInfo
                    .Builder(context, "list:${target.folder}:${target.list.value}")
                    .setShortLabel(target.name.take(MAX_SHORT_LABEL))
                    .setLongLabel(context.getString(R.string.shortcut_add_to, target.name).take(MAX_LONG_LABEL))
                    .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                    .setIntent(ListLinks.intent(context, link))
                    .build()
            }
        if (manager.dynamicShortcuts.map { it.id to it.shortLabel } != shortcuts.map { it.id to it.shortLabel }) {
            manager.dynamicShortcuts = shortcuts
        }
    }

    private companion object {
        val PAUSE = 1.seconds

        /** Launchers show about four shortcuts; three leave room for the system's own. */
        const val MAX_SHORTCUTS = 3

        /** Android's recommended label lengths. */
        const val MAX_SHORT_LABEL = 10
        const val MAX_LONG_LABEL = 25
    }
}
