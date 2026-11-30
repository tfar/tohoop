package io.github.tfar.tohoop.android

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.tfar.tohoop.core.data.ListTargets
import io.github.tfar.tohoop.core.data.WidgetItem
import io.github.tfar.tohoop.core.data.widgetItems
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock
import androidx.glance.appwidget.action.actionStartActivity as actionStartIntent

/**
 * A home-screen widget for one list (ADR-0030): its open items with check boxes, the title
 * opens the list, + opens it with the add field focused. The configure activity stores the list.
 */
internal class ListWidget :
    GlanceAppWidget(),
    KoinComponent {
    private val targets: ListTargets by inject()
    private val clock: Clock by inject()

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent {
            // Read inside the composition: update() after the list is chosen only recomposes.
            val prefs = currentState<Preferences>()
            val folder = prefs[FOLDER]
            val list = prefs[LIST]?.let(::ListId)
            val content by remember(folder, list) { content(folder, list) }.collectAsState(initial = null)
            GlanceTheme { ListWidgetContent(content) }
        }
    }

    /** The widget's content, live while the widget session runs. */
    private fun content(
        folder: String?,
        list: ListId?,
    ): Flow<WidgetContent> =
        flow {
            val session = folder?.let { targets.session(it) }
            if (session == null || list == null) {
                emit(WidgetContent.Missing)
            } else {
                emitAll(session.coordinator.view.map { view -> view.widgetContent(folder, list) })
            }
        }

    private fun RepositoryView.widgetContent(
        folder: String,
        list: ListId,
    ): WidgetContent {
        val shown = lists[list] ?: return WidgetContent.Missing
        val title = listOfNotNull(shown.emoji, shown.name).joinToString(" ")
        return WidgetContent.Items(
            folder,
            list,
            title,
            widgetItems(this, list, clock.now(), TimeZone.currentSystemDefault()),
        )
    }

    companion object {
        val FOLDER = stringPreferencesKey("folder")
        val LIST = stringPreferencesKey("list")
    }
}

/** What a list widget shows. */
internal sealed interface WidgetContent {
    /** No list chosen, or the list or its folder is gone. */
    data object Missing : WidgetContent

    data class Items(
        val folder: String,
        val list: ListId,
        val title: String,
        val items: List<WidgetItem>,
    ) : WidgetContent
}

@Composable
private fun ListWidgetContent(content: WidgetContent?) {
    val context = LocalContext.current
    Column(
        GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(8.dp),
    ) {
        // Null while the content loads: only the background shows.
        when (content) {
            null -> {
                Spacer()
            }

            WidgetContent.Missing -> {
                Text(
                    context.getString(R.string.widget_missing),
                    style = TextStyle(color = GlanceTheme.colors.onSurface),
                )
            }

            is WidgetContent.Items -> {
                Header(content)
                if (content.items.isEmpty()) {
                    Text(
                        context.getString(R.string.widget_empty),
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                        modifier = GlanceModifier.padding(8.dp),
                    )
                } else {
                    ItemList(content)
                }
            }
        }
    }
}

@Composable
private fun Header(content: WidgetContent.Items) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            content.title,
            maxLines = 1,
            style = TextStyle(fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
            modifier =
                GlanceModifier
                    .defaultWeight()
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .clickable(
                        actionStartIntent(ListLinks.intent(context, ListLink(content.folder, content.list, false))),
                    ),
        )
        Image(
            ImageProvider(R.drawable.widget_add),
            contentDescription = context.getString(R.string.widget_add),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
            modifier =
                GlanceModifier
                    .size(48.dp)
                    .padding(12.dp)
                    .clickable(
                        actionStartIntent(ListLinks.intent(context, ListLink(content.folder, content.list, true))),
                    ),
        )
    }
}

@Composable
private fun ItemList(content: WidgetContent.Items) {
    LazyColumn {
        items(content.items, itemId = {
            it.id.value
                .hashCode()
                .toLong()
        }) { item ->
            CheckBox(
                checked = false,
                onCheckedChange =
                    actionRunCallback<CheckItemAction>(
                        actionParametersOf(
                            CheckItemAction.FOLDER to content.folder,
                            CheckItemAction.TASK to item.id.value,
                        ),
                    ),
                text = listOfNotNull(item.quantity, item.title).joinToString(" "),
                style = TextStyle(color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }
    }
}

/** Checks an item from the widget: done, or a completion for a repeating task. */
internal class CheckItemAction :
    ActionCallback,
    KoinComponent {
    private val targets: ListTargets by inject()

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val session = parameters[FOLDER]?.let { targets.session(it) }
        val task =
            parameters[TASK]?.let {
                session
                    ?.coordinator
                    ?.view
                    ?.value
                    ?.tasks
                    ?.get(TaskId(it))
            }
        when {
            session == null || task == null -> Unit
            task.recurrence != null -> session.commands.completions.complete(task.id)
            else -> session.commands.tasks.setDone(task.id, true)
        }
        ListWidget().update(context, glanceId)
    }

    companion object {
        val FOLDER = ActionParameters.Key<String>("folder")
        val TASK = ActionParameters.Key<String>("task")
    }
}

internal class ListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ListWidget()
}

/** One button that opens the add screen (ADR-0030). */
internal class QuickAddWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent { GlanceTheme { QuickAddContent() } }
    }
}

@Composable
private fun QuickAddContent() {
    val context = LocalContext.current
    Row(
        GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(16.dp)
            .padding(8.dp)
            .clickable(actionStartActivity<ShareActivity>()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            ImageProvider(R.drawable.widget_add),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
            modifier = GlanceModifier.size(24.dp),
        )
        Text(
            context.getString(R.string.widget_quick_label),
            maxLines = 1,
            style = TextStyle(fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onPrimaryContainer),
            modifier = GlanceModifier.padding(start = 8.dp),
        )
    }
}

internal class QuickAddWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickAddWidget()
}
