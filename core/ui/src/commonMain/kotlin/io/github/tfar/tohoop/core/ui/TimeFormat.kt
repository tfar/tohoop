package io.github.tfar.tohoop.core.ui

import kotlinx.datetime.LocalTime

/** The time in the short style of the current locale, for example "6:00 PM" or "18:00" (AGENTS.md §8.1). */
public expect fun LocalTime.formatShort(): String
