package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.data.FolderFacts
import io.github.tfar.tohoop.core.ui.sizeText
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_devices
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_done
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_files
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_lists
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_open
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_people
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_storage
import io.github.tfar.tohoop.feature.stats.resources.folder_fact_tasks
import io.github.tfar.tohoop.feature.stats.resources.folder_files_loading
import io.github.tfar.tohoop.feature.stats.resources.folder_files_unknown
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The "Shared folder" section (ADR-0034, issue #21): one label and value per row. */
@Composable
internal fun FolderFactsSection(
    facts: FolderFacts,
    files: ServerFiles,
) {
    Column {
        Fact(Res.string.folder_fact_lists, facts.lists.toString())
        Fact(Res.string.folder_fact_tasks, facts.tasks.toString())
        Fact(Res.string.folder_fact_open, facts.open.toString())
        Fact(Res.string.folder_fact_done, facts.done.toString())
        Fact(Res.string.folder_fact_people, facts.people.toString())
        Fact(Res.string.folder_fact_devices, facts.devices.toString())
        when (files) {
            ServerFiles.Loading -> {
                Fact(Res.string.folder_fact_files, stringResource(Res.string.folder_files_loading))
            }

            ServerFiles.Unknown -> {
                Fact(Res.string.folder_fact_files, stringResource(Res.string.folder_files_unknown))
                Fact(Res.string.folder_fact_storage, stringResource(Res.string.folder_files_unknown))
            }

            is ServerFiles.Known -> {
                Fact(Res.string.folder_fact_files, files.stats.files.toString())
                Fact(Res.string.folder_fact_storage, sizeText(files.stats.bytes))
            }
        }
    }
}

@Composable
private fun Fact(
    label: StringResource,
    value: String,
) {
    // One row is one fact for screen readers: "Lists, 12".
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
