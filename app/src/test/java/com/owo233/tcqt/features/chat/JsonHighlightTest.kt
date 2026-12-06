package com.owo233.tcqt.features.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.owo233.tcqt.ui.component.textMatchRanges
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JsonHighlightTest {
    private val colors = jsonSyntaxColors(lightColorScheme())

    private fun tokens(line: String): List<Pair<String, Color>> {
        val highlighted = formatJsonLine(line, colors)
        assertEquals(line, highlighted.text)
        return highlighted.spanStyles.drop(1).map {
            highlighted.text.substring(it.start, it.end) to it.item.color
        }
    }

    @Test
    fun `inline objects and arrays color every token independently`() {
        assertEquals(
            listOf(
                "\"values\"" to colors.key,
                "\"text\"" to colors.string,
                "-12.75e+2" to colors.number,
                "true" to colors.boolean,
                "false" to colors.boolean,
                "null" to colors.nullValue,
                "\"nested\"" to colors.key,
                "0" to colors.number,
            ),
            tokens("""{"values": ["text", -12.75e+2, true, false, null, {"nested": 0}]}"""),
        )
    }

    @Test
    fun `colons escaped quotes and backslashes inside strings do not become tokens`() {
        assertEquals(
            listOf(
                """"a:\"key"""" to colors.key,
                """"https://a:80/\"true\":null\\end"""" to colors.string,
                """"tail"""" to colors.key,
                """"C:\\"""" to colors.string,
                """"empty"""" to colors.key,
                "\"\"" to colors.string,
            ),
            tokens("""{"a:\"key": "https://a:80/\"true\":null\\end", "tail": "C:\\", "empty": ""}"""),
        )
    }

    @Test
    fun `array primitives on their own lines have syntax colors`() {
        assertEquals(listOf("true" to colors.boolean), tokens("    true,"))
        assertEquals(listOf("false" to colors.boolean), tokens("    false,"))
        assertEquals(listOf("null" to colors.nullValue), tokens("    null,"))
        assertEquals(listOf("-1.2E-3" to colors.number), tokens("    -1.2E-3,"))
        assertEquals(listOf("\"a:b\"" to colors.string), tokens("    \"a:b\","))
    }

    @Test
    fun `original whitespace unicode and escaped content survive formatting`() {
        val json = " \t{\r\n  \"😀:key\" : \"İ / \\u4f60 / \\n / \\\\\", \t\r\n \"tail\": null   \r\n} \t\n"
        val reconstructed = json.split("\n").joinToString("\n") {
            formatJsonLine(it, colors).text
        }
        assertEquals(json, reconstructed)
        assertEquals(emptyList(), tokens(" \t} , [ ] \r"))
    }

    @Test
    fun `long escaped message is one string token`() {
        val value = "\"" + "文字\\\"true:null\\\\😀".repeat(4096) + "\""
        assertEquals(listOf(value to colors.string), tokens(value))
    }

    @Test
    fun `search overlays use original offsets after unicode and override syntax colors`() {
        val line = """{"text": "İX 😀 xx"}"""
        val ranges = textMatchRanges(line, "x")
        val current = ranges[1]
        val highlighted = formatJsonLine(line, colors, ranges, current)
        assertEquals(line, highlighted.text)
        val highlights = highlighted.spanStyles.takeLast(ranges.size)
        assertEquals(ranges, highlights.map { it.start until it.end })
        highlights.forEachIndexed { index, span ->
            assertEquals("x", line.substring(span.start, span.end).lowercase())
            assertEquals(
                if (index == 1) colors.currentSearchBackground else colors.searchBackground,
                span.item.background,
            )
            assertEquals(
                if (index == 1) colors.currentSearchText else colors.searchText,
                span.item.color,
            )
        }
    }

    @Test
    fun `syntax and search text have readable contrast in light dark and tinted themes`() {
        val schemes = listOf(lightColorScheme(), darkColorScheme()) +
            listOf(15f, 100f, 155f, 245f, 305f).flatMap { hue ->
                listOf(
                    lightColorScheme(
                        primary = Color.hsl(hue, 0.55f, 0.40f),
                        surfaceContainer = Color.hsl(hue, 0.15f, 0.95f),
                    ),
                    darkColorScheme(
                        primary = Color.hsl(hue, 0.45f, 0.75f),
                        surfaceContainer = Color.hsl(hue, 0.15f, 0.15f),
                    ),
                )
            }
        schemes.forEach { scheme ->
            val palette = jsonSyntaxColors(scheme)
            val tokenColors = listOf(palette.key, palette.string, palette.number, palette.boolean, palette.nullValue)
            assertEquals(5, tokenColors.distinct().size)
            val pairs = (tokenColors + palette.punctuation).map { it to scheme.surfaceContainer } +
                listOf(
                    palette.searchText to palette.searchBackground,
                    palette.currentSearchText to palette.currentSearchBackground,
                )
            pairs.forEach { (text, background) ->
                val fg = text.compositeOver(background).luminance()
                val bg = background.luminance()
                val ratio = (max(fg, bg) + 0.05f) / (min(fg, bg) + 0.05f)
                assertTrue(ratio >= 4.5f, "Unreadable JSON text: $text on $background ($ratio)")
            }
        }
    }
}
