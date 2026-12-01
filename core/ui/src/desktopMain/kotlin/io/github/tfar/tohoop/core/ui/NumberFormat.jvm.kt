package io.github.tfar.tohoop.core.ui

import java.text.NumberFormat
import java.util.Locale

// Both app targets run on the JVM, so java.text formats for the current locale.
public actual fun Double.formatDecimal(fractionDigits: Int): String =
    NumberFormat
        .getNumberInstance(Locale.getDefault())
        .apply {
            minimumFractionDigits = fractionDigits
            maximumFractionDigits = fractionDigits
        }.format(this)
