package io.github.tfar.tohoop.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.PlatformInfo
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.model.LicenseCatalog
import io.github.tfar.tohoop.core.model.LicenseInfo
import io.github.tfar.tohoop.core.model.ThirdPartyLibrary
import io.github.tfar.tohoop.core.sync.RepositoryMarker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One library on the About screen. */
public data class LibraryRow(
    /** "group:name", the name people search for. */
    val name: String,
    val version: String,
    val licenses: List<LicenseInfo>,
)

/** Immutable state of the About screen. */
public data class AboutUiState(
    val version: String,
    /** For example "Android 17" or "macOS 26.1". */
    val system: String,
    /** Major version of the sync format (ADR-0002). */
    val syncFormat: Int,
    /** All shipped libraries (ADR-0026). */
    val libraryCount: Int,
    /** The libraries that match [query], sorted by name. */
    val libraries: List<LibraryRow>,
    val query: String = "",
)

/** App version, system, sync format and the open-source licenses of this build (ADR-0026). */
public class AboutViewModel(
    licenses: LicenseCatalog,
    updates: UpdateChecker,
    platform: PlatformInfo,
) : ViewModel() {
    private val all =
        licenses
            .libraries()
            .map(::row)
            .sortedBy { it.name.lowercase() }
    private val base =
        AboutUiState(
            version = updates.currentVersion.toString(),
            system = listOf(platform.name, platform.osVersion).filter { it.isNotBlank() }.joinToString(" "),
            syncFormat = RepositoryMarker.CURRENT_MAJOR_VERSION,
            libraryCount = all.size,
            libraries = all,
        )
    private val query = MutableStateFlow("")

    public val state: StateFlow<AboutUiState> =
        query
            .map { text -> base.copy(query = text, libraries = filter(text)) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, base)

    public fun onQueryChange(text: String) {
        query.value = text
    }

    private fun filter(text: String): List<LibraryRow> {
        val needle = text.trim()
        if (needle.isEmpty()) return all
        return all.filter { row ->
            row.name.contains(needle, ignoreCase = true) ||
                row.licenses.any { it.name.contains(needle, ignoreCase = true) }
        }
    }
}

private fun row(library: ThirdPartyLibrary): LibraryRow =
    LibraryRow("${library.group}:${library.name}", library.version, library.licenses)
