package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.size_gb
import io.github.tfar.tohoop.core.ui.resources.size_kb
import io.github.tfar.tohoop.core.ui.resources.size_mb
import org.jetbrains.compose.resources.stringResource

/**
 * A file or storage size in the locale's number format, for example "412 kB" or "1.5 MB": base
 * 1000, as the shared folder facts (ADR-0034) and attachments use it.
 */
@Composable
public fun sizeText(bytes: Long): String {
    val (unit, value) = byteSize(bytes)
    val text = value.formatDecimal(if (unit == SizeUnit.KB) 0 else 1)
    return when (unit) {
        SizeUnit.KB -> stringResource(Res.string.size_kb, text)
        SizeUnit.MB -> stringResource(Res.string.size_mb, text)
        SizeUnit.GB -> stringResource(Res.string.size_gb, text)
    }
}

internal enum class SizeUnit { KB, MB, GB }

/**
 * The unit and value for [bytes], base 1000. Below 1 MB it is whole kB, rounded up, so a small
 * file never shows as "0 kB".
 */
internal fun byteSize(bytes: Long): Pair<SizeUnit, Double> =
    when {
        bytes >= GIGA -> SizeUnit.GB to bytes / GIGA.toDouble()
        bytes >= MEGA -> SizeUnit.MB to bytes / MEGA.toDouble()
        else -> SizeUnit.KB to ((bytes + KILO - 1) / KILO).toDouble()
    }

private const val KILO = 1_000L
private const val MEGA = 1_000_000L
private const val GIGA = 1_000_000_000L
