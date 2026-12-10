package com.owo233.tcqt.core.config

import java.util.Locale

/** Returns an opaque ARGB color for a six-digit RGB value, with or without `#`. */
internal fun parseHexColor(value: String): Int? {
    val digits = value.removePrefix("#")
    if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null

    return (0xFF shl 24) or
        (digits.substring(0, 2).toInt(16) shl 16) or
        (digits.substring(2, 4).toInt(16) shl 8) or
        digits.substring(4, 6).toInt(16)
}

/** Formats an ARGB color int as uppercase `#RRGGBB`. */
internal fun formatHexColor(argb: Int): String =
    String.format(Locale.ROOT, "#%06X", argb and 0x00FFFFFF)
