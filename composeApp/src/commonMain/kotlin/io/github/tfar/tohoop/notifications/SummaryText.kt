package io.github.tfar.tohoop.notifications

import io.github.tfar.tohoop.core.model.DueSummary
import io.github.tfar.tohoop.core.ui.pluralForm
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.summary_behind_text
import io.github.tfar.tohoop.resources.summary_behind_title
import io.github.tfar.tohoop.resources.summary_title_one
import io.github.tfar.tohoop.resources.summary_title_other
import org.jetbrains.compose.resources.getString

/** Localized title and text of the daily summary, for platform notifiers (ADR-0013). */
public data class SummaryText(
    val title: String,
    val text: String,
) {
    public companion object {
        /** Up to [MAX_TITLES] task names; user content, so no translation needed. */
        public suspend fun of(summary: DueSummary): SummaryText {
            val count = summary.tasks.size
            if (count ==
                0
            ) {
                return SummaryText(
                    getString(Res.string.summary_behind_title),
                    getString(Res.string.summary_behind_text),
                )
            }
            val title =
                getString(pluralForm(count, Res.string.summary_title_one, Res.string.summary_title_other), count)
            val names = summary.tasks.take(MAX_TITLES).map { it.title }
            val text = if (count > MAX_TITLES) names.joinToString(", ") + ", …" else names.joinToString(", ")
            // ADR-0053 rule 5: the "behind" line joins the due tasks, so it never alerts twice a day.
            return SummaryText(
                title,
                if (summary.behind) text + "\n" + getString(Res.string.summary_behind_title) else text,
            )
        }

        private const val MAX_TITLES = 3
    }
}
