package io.github.tfar.tohoop.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.LicenseInfo
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.itemMotion
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.feature.settings.resources.Res
import io.github.tfar.tohoop.feature.settings.resources.about_libraries_one
import io.github.tfar.tohoop.feature.settings.resources.about_libraries_other
import io.github.tfar.tohoop.feature.settings.resources.about_licenses
import io.github.tfar.tohoop.feature.settings.resources.about_open_license
import io.github.tfar.tohoop.feature.settings.resources.about_search
import io.github.tfar.tohoop.feature.settings.resources.about_sync_format
import io.github.tfar.tohoop.feature.settings.resources.about_system
import io.github.tfar.tohoop.feature.settings.resources.about_title
import io.github.tfar.tohoop.feature.settings.resources.version
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/** About Tohoop: version, system, sync format and the licenses of all shipped libraries (ADR-0026). */
@Composable
public fun AboutScreen(
    viewModel: AboutViewModel,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = stringResource(Res.string.about_title),
                navigation = {
                    onBack?.let { IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), it) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().imePadding()) {
            item(key = "info") { AppInfo(state) }
            item(key = "search") {
                OutlinedTextField(
                    state.query,
                    viewModel::onQueryChange,
                    label = { Text(stringResource(Res.string.about_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(state.libraries, key = { it.name }) { row ->
                LibraryItem(row, Modifier.itemMotion(this))
            }
        }
    }
}

@Composable
private fun AppInfo(state: AboutUiState) {
    Column(Modifier.padding(16.dp)) {
        Text(stringResource(Res.string.version, state.version), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.about_system, state.system), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(Res.string.about_sync_format, state.syncFormat),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(Res.string.about_licenses),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 24.dp).semantics { heading() },
        )
        Text(
            countText(state.libraryCount, Res.string.about_libraries_one, Res.string.about_libraries_other),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A library; each license opens its text in the browser. */
@Composable
private fun LibraryItem(
    row: LibraryRow,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                row.version,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.licenses.forEach { LicenseLink(it) }
        }
    }
}

@Composable
private fun LicenseLink(license: LicenseInfo) {
    val uri = LocalUriHandler.current
    // Only web links open; the POM data is untrusted input (AGENTS.md §11.4).
    val url = license.url.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    val label = stringResource(Res.string.about_open_license, license.name)
    Text(
        license.name,
        style = MaterialTheme.typography.bodyMedium,
        color = if (url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .heightIn(min = 48.dp)
                .then(if (url != null) Modifier.clickable(onClickLabel = label) { uri.openUri(url) } else Modifier)
                .padding(vertical = 12.dp),
    )
}
