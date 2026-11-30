package io.github.tfar.tohoop.android

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import io.github.tfar.tohoop.core.data.ListTarget
import io.github.tfar.tohoop.core.data.ListTargets
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** Picks the list of a list widget (ADR-0030), when it is placed and when it is set up again. */
class ListWidgetConfigActivity : ComponentActivity() {
    private val targets: ListTargets by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Back or a missing id: the launcher does not place the widget.
        setResult(RESULT_CANCELED, result(widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            TohoopTheme {
                var lists by remember { mutableStateOf<List<ListTarget>?>(null) }
                LaunchedEffect(Unit) { lists = targets.all() }
                ListChooser(lists) { choose(widgetId, it) }
            }
        }
    }

    private fun choose(
        widgetId: Int,
        target: ListTarget,
    ) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@ListWidgetConfigActivity).getGlanceIdBy(widgetId)
            updateAppWidgetState(this@ListWidgetConfigActivity, glanceId) { prefs ->
                prefs[ListWidget.FOLDER] = target.folder
                prefs[ListWidget.LIST] = target.list.value
            }
            ListWidget().update(this@ListWidgetConfigActivity, glanceId)
            setResult(RESULT_OK, result(widgetId))
            finish()
        }
    }

    private fun result(widgetId: Int) = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}

@Composable
private fun ListChooser(
    lists: List<ListTarget>?,
    onChoose: (ListTarget) -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Text(
                stringResource(R.string.widget_choose),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }.padding(bottom = 12.dp),
            )
            if (lists?.isEmpty() == true) Text(stringResource(R.string.widget_no_lists))
            val manyFolders = lists.orEmpty().distinctBy { it.folder }.size > 1
            LazyColumn {
                items(lists.orEmpty(), key = { "${it.folder}/${it.list.value}" }) { target ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(
                                min = 56.dp,
                            ).clickable { onChoose(target) }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ListBadge(target.name, target.emoji, target.color, size = 32.dp)
                        Column {
                            Text(target.name, style = MaterialTheme.typography.bodyLarge)
                            if (manyFolders) {
                                Text(
                                    target.folderName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
