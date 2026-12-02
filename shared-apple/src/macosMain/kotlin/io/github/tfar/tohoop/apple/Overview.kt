package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.FolderInfo
import io.github.tfar.tohoop.feature.lists.FolderSource

/** The shared folders of this install (ADR-0017). A class, so Swift keeps the element type. */
public data class FolderList(
    val folders: List<FolderInfo>,
)

/**
 * What the list overview shows (ADR-0032): [merged] holds the folders of the merged overview,
 * or null for the active folder alone. [allFolders] is the device setting.
 */
public data class Overview(
    val merged: List<FolderSource>?,
    val allFolders: Boolean,
)
