package io.github.tfar.tohoop.core.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month

/** The time in the short style of the current locale, for example "6:00 PM" or "18:00" (AGENTS.md §8.1). */
public expect fun LocalTime.formatShort(): String

/** The date in the medium style of the current locale, for example "Nov 24, 2026" or "24.11.2026". */
public expect fun LocalDate.formatMedium(): String

/** The short month name of the current locale, for example "Nov". */
public expect fun Month.shortName(): String

/** The short weekday name of the current locale, for example "Mon" or "Mo.". */
public expect fun DayOfWeek.shortName(): String
