package com.owo233.tcqt.features.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import top.yukonga.miuix.kmp.theme.Colors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal data class JsonSyntaxColors(
    val key: Color,
    val string: Color,
    val number: Color,
    val boolean: Color,
    val nullValue: Color,
    val punctuation: Color,
    val searchBackground: Color,
    val searchText: Color,
    val currentSearchBackground: Color,
    val currentSearchText: Color,
)

internal fun jsonSyntaxColors(colors: Colors): JsonSyntaxColors {
    val primary = colors.primary.convert(ColorSpaces.Oklab)
    val dark = colors.surfaceContainer.luminance() < colors.onSurface.luminance()
    val lightness = if (dark) 0.80f else 0.48f
    val chroma = hypot(primary.green, primary.blue).coerceIn(0.08f, 0.12f)

    // Keep the theme's key hue/chroma; semantic hues share a readable perceptual lightness.
    fun tokenColor(hue: Float, tone: Float = lightness): Color {
        val radians = hue * (PI / 180).toFloat()
        return Color(
            red = tone,
            green = chroma * cos(radians),
            blue = chroma * sin(radians),
            colorSpace = ColorSpaces.Oklab,
        ).convert(ColorSpaces.Srgb)
    }

    val key = tokenColor(
        atan2(primary.blue, primary.green) * (180 / PI).toFloat(),
        // Keys remain distinct when a Monet accent shares a value's semantic hue.
        tone = if (dark) 0.86f else 0.43f,
    )
    return JsonSyntaxColors(
        key = key,
        string = tokenColor(155f),
        number = tokenColor(65f),
        boolean = tokenColor(305f),
        nullValue = tokenColor(355f),
        punctuation = colors.onSurfaceSecondary,
        searchBackground = lerp(colors.surfaceContainer, key, 0.16f),
        searchText = colors.onSurface,
        currentSearchBackground = key,
        currentSearchText = colors.surfaceContainer,
    )
}

/** Color the serializer's original text without parsing, reformatting or unescaping it. */
internal fun formatJsonLine(
    line: String,
    syntaxColors: JsonSyntaxColors,
    searchRanges: List<IntRange> = emptyList(),
    currentSearchRange: IntRange? = null,
): AnnotatedString = buildAnnotatedString {
    append(line)
    addStyle(SpanStyle(color = syntaxColors.punctuation), 0, line.length)
    var cursor = 0
    while (cursor < line.length) {
        val start = cursor
        val color = when (line[cursor]) {
            '"' -> {
                cursor++
                while (cursor < line.length) {
                    when (line[cursor++]) {
                        '\\' -> if (cursor < line.length) cursor++
                        '"' -> break
                    }
                }
                var next = cursor
                while (next < line.length && line[next].isWhitespace()) next++
                if (next < line.length && line[next] == ':') syntaxColors.key
                else syntaxColors.string
            }
            '-', in '0'..'9' -> {
                cursor++
                while (cursor < line.length &&
                    (line[cursor] in '0'..'9' || line[cursor] in ".eE+-")
                ) cursor++
                syntaxColors.number
            }
            't', 'f', 'n' -> {
                while (cursor < line.length && line[cursor].isLetter()) cursor++
                when (line.substring(start, cursor)) {
                    "true", "false" -> syntaxColors.boolean
                    "null" -> syntaxColors.nullValue
                    else -> null
                }
            }
            else -> {
                cursor++
                null
            }
        }
        if (color != null) addStyle(SpanStyle(color = color), start, cursor)
    }
    // Reuse search's original UTF-16 offsets; casing conversions can change string length.
    searchRanges.forEach { range ->
        val current = range == currentSearchRange
        addStyle(
            SpanStyle(
                color = if (current) syntaxColors.currentSearchText else syntaxColors.searchText,
                background = if (current) syntaxColors.currentSearchBackground else syntaxColors.searchBackground,
            ),
            range.first,
            range.last + 1,
        )
    }
}
