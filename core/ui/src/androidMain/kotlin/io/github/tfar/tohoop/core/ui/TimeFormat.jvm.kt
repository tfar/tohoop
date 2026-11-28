package io.github.tfar.tohoop.core.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

// Both app targets run on the JVM, so java.time formats for the current locale.
public actual fun LocalTime.formatShort(): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()).format(toJavaLocalTime())

public actual fun LocalDate.formatMedium(): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(toJavaLocalDate())

public actual fun Month.shortName(): String =
    java.time.Month
        .of(ordinal + 1)
        .getDisplayName(TextStyle.SHORT, Locale.getDefault())

public actual fun DayOfWeek.shortName(): String =
    java.time.DayOfWeek
        .of(ordinal + 1)
        .getDisplayName(TextStyle.SHORT, Locale.getDefault())
