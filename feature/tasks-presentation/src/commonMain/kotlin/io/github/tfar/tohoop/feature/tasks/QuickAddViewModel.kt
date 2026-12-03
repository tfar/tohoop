package io.github.tfar.tohoop.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.ListTarget
import io.github.tfar.tohoop.core.data.ListTargets
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.QuickAddResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** State of the quick add screen: shared text, the Android widget and the desktop tray (ADR-0030). */
public data class QuickAddUiState(
    val text: String = "",
    val targets: List<ListTarget> = emptyList(),
    val selected: ListTarget? = null,
    /** The items that [text] gives in the [selected] list, one per line. */
    val items: List<QuickAddResult> = emptyList(),
    val loading: Boolean = true,
    /** Set once the items are added: the screen closes. */
    val added: Int? = null,
) {
    /** More than one shared folder: rows show the folder name too. */
    val manyFolders: Boolean get() = targets.distinctBy { it.folder }.size > 1
}

/** Adds lines of text as items to a list in any shared folder (ADR-0030). */
public class QuickAddViewModel(
    private val targets: ListTargets,
    initialText: String,
    /** For due dates in the text, such as "tomorrow" (ADR-0041). Null: no dates. */
    private val clock: Clock? = null,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {
    private val mutable = MutableStateFlow(QuickAddUiState(text = initialText))
    public val state: StateFlow<QuickAddUiState> = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            val all = targets.all()
            mutable.update { it.copy(targets = all, selected = all.firstOrNull(), loading = false).parsed() }
        }
    }

    public fun onTextChange(text: String) {
        mutable.update { it.copy(text = text).parsed() }
    }

    /** Spoken text goes on a new line. */
    public fun onSpoken(text: String) {
        mutable.update { s ->
            s.copy(text = listOf(s.text.trimEnd(), text).filter { it.isNotBlank() }.joinToString("\n")).parsed()
        }
    }

    public fun onSelect(target: ListTarget) {
        mutable.update { it.copy(selected = target).parsed() }
    }

    public fun onAdd() {
        val s = mutable.value
        val target = s.selected ?: return
        if (s.items.isEmpty() || s.added != null) return
        viewModelScope.launch {
            val session = targets.session(target.folder) ?: return@launch
            val ids = session.commands.quickAdd.add(target.list, s.items)
            mutable.update { it.copy(added = ids.size) }
        }
    }

    private fun QuickAddUiState.parsed() =
        copy(
            items =
                QuickAddLines.parse(
                    text,
                    selected?.kind ?: ListKind.SHOPPING,
                    clock?.now()?.toLocalDateTime(timeZone())?.date,
                ),
        )
}

/** Shared text to items: one per line, without list bullets or check boxes. Pure, for tests. */
internal object QuickAddLines {
    fun parse(
        text: String,
        kind: ListKind,
        today: LocalDate? = null,
    ): List<QuickAddResult> =
        text
            .lines()
            .map { line -> BULLET.replace(line, "").trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_ITEMS)
            .map { QuickAdd.parse(it.take(MAX_TITLE), quantities = kind == ListKind.SHOPPING, today = today) }
            .filter { it.title.isNotBlank() }

    /** "- ", "* ", "• ", "1. ", "[ ] ", "- [x] " and similar at the start of a line. */
    private val BULLET = Regex("^\\s*(?:(?:[-*•·–]|\\d{1,3}[.)])\\s+)?(?:\\[[ xX]?]\\s*|[☐☑✓✔□▢]\\s*)?")

    /** Shared text can be long; a list does not need more in one go. */
    const val MAX_ITEMS = 100

    private const val MAX_TITLE = 500
}
