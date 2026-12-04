package io.github.tfar.tohoop.core.ui

/** The number with [fractionDigits] digits in the current locale, for example "1.5" or "1,5" (AGENTS.md §8.1). */
public expect fun Double.formatDecimal(fractionDigits: Int): String

/** A price in hundredths in the currency of the current locale, for example "1,29 €" (ADR-0052). */
public expect fun Long.formatPrice(): String
