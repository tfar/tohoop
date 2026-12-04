package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.QuickAddPart
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.ui.resources.ic_close
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.quick_due
import io.github.tfar.tohoop.feature.tasks.resources.quick_keep_text
import io.github.tfar.tohoop.feature.tasks.resources.quick_price
import io.github.tfar.tohoop.feature.tasks.resources.quick_quantity
import io.github.tfar.tohoop.feature.tasks.resources.quick_repeat
import io.github.tfar.tohoop.feature.tasks.resources.quick_tags
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * What quick add recognized in the typed title (ADR-0030): quantity, tags, repeat. Each chip
 * keeps its part as plain text when tapped, so nothing is changed without being seen.
 */
@Composable
internal fun QuickAddChips(
    result: QuickAddResult,
    onKeepAsText: (QuickAddPart) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickAddPart.entries.forEach { part ->
            val text = result.found[part] ?: return@forEach
            val keep = stringResource(Res.string.quick_keep_text, text)
            InputChip(
                selected = true,
                onClick = { onKeepAsText(part) },
                label = { Text(stringResource(part.label(), text)) },
                trailingIcon = {
                    Icon(
                        painterResource(UiRes.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                modifier = Modifier.semantics { contentDescription = keep },
            )
        }
    }
}

private fun QuickAddPart.label(): StringResource =
    when (this) {
        QuickAddPart.QUANTITY -> Res.string.quick_quantity
        QuickAddPart.TAGS -> Res.string.quick_tags
        QuickAddPart.REPEAT -> Res.string.quick_repeat
        QuickAddPart.DUE -> Res.string.quick_due
        QuickAddPart.PRICE -> Res.string.quick_price
    }
