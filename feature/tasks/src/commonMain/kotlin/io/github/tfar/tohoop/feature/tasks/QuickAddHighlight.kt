package io.github.tfar.tohoop.feature.tasks

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import io.github.tfar.tohoop.core.model.QuickAddPart
import io.github.tfar.tohoop.core.model.QuickAddResult

/**
 * Marks what quick add found in the typed text (ADR-0030): the quantity at the start, the
 * tags, and the repeat or due date at the end. The text and the cursor stay as typed. The
 * chips below name each part in words, so color is not the only carrier (AGENTS.md §8.2).
 */
internal class QuickAddHighlight(
    private val result: QuickAddResult?,
    private val background: Color,
    private val color: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val found = result?.found.orEmpty()
        if (found.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val plain = text.text
        val ranges =
            found.flatMap { (part, phrase) ->
                when (part) {
                    QuickAddPart.QUANTITY -> {
                        listOfNotNull(rangeOf(plain, phrase, fromEnd = false))
                    }

                    QuickAddPart.TAGS -> {
                        phrase.split(' ').mapNotNull { rangeOf(plain, it, fromEnd = false) }
                    }

                    QuickAddPart.REPEAT, QuickAddPart.DUE, QuickAddPart.PRICE -> {
                        listOfNotNull(rangeOf(plain, phrase, fromEnd = true))
                    }
                }
            }
        val styled =
            buildAnnotatedString {
                append(text)
                ranges.forEach { addStyle(SpanStyle(background = background, color = color), it.first, it.last + 1) }
            }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun rangeOf(
        text: String,
        phrase: String,
        fromEnd: Boolean,
    ): IntRange? {
        if (phrase.isBlank()) return null
        val start =
            if (fromEnd) text.lastIndexOf(phrase, ignoreCase = true) else text.indexOf(phrase, ignoreCase = true)
        return start.takeIf { it >= 0 }?.let { it until it + phrase.length }
    }

    // The field compares transformations: equal results need no new layout.
    override fun equals(other: Any?): Boolean =
        other is QuickAddHighlight && other.result == result && other.background == background && other.color == color

    override fun hashCode(): Int = result.hashCode()
}
