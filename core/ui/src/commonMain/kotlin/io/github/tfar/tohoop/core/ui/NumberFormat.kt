package io.github.tfar.tohoop.core.ui

/** The number with [fractionDigits] digits in the current locale, for example "1.5" or "1,5" (AGENTS.md §8.1). */
public expect fun Double.formatDecimal(fractionDigits: Int): String
