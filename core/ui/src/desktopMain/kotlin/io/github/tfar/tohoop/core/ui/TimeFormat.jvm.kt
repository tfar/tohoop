package io.github.tfar.tohoop.core.ui

import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// Both app targets run on the JVM, so java.time formats for the current locale.
public actual fun LocalTime.formatShort(): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()).format(toJavaLocalTime())
