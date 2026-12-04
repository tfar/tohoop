package io.github.tfar.tohoop.core.model

/**
 * A price at the end of a typed shopping item (ADR-0052): "1,29 €", "1.29€", "€1.29",
 * "\$1.29", "2 EUR". The currency sign is required, so "Kapitel 15" stays a title.
 */
internal object Prices {
    /** Phrase as typed, the price in hundredths, and the text before the phrase. */
    fun match(text: String): Triple<String, Long, String>? {
        val found = PATTERN.find(text) ?: return null
        val number = found.groupValues[1].ifEmpty { found.groupValues[2] }
        val rest = text.substring(0, found.range.first).trim()
        val hundredths = parse(number)
        return if (hundredths != null && rest.isNotEmpty()) Triple(found.value.trim(), hundredths, rest) else null
    }

    private fun parse(number: String): Long? {
        val parts = number.replace(',', '.').split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        val cents = parts.getOrNull(1)?.padEnd(2, '0')?.toLongOrNull() ?: 0
        return whole * CENTS + cents
    }

    private const val AMOUNT = "(\\d{1,6}(?:[.,]\\d{1,2})?)"
    private val PATTERN =
        Regex("(?:^|\\s)(?:[€\\$£]\\s?$AMOUNT|$AMOUNT\\s?(?:€|eur|euro|\\$|£))\\s*$", RegexOption.IGNORE_CASE)
    private const val CENTS = 100
}
