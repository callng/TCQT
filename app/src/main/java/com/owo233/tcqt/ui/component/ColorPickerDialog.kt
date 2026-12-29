package com.owo233.tcqt.ui.component

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.formatHexColor
import com.owo233.tcqt.core.config.parseHexColor
import top.yukonga.miuix.kmp.basic.HsvAlphaSlider
import top.yukonga.miuix.kmp.basic.HsvValueSlider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun ColorPickerDialog(
    title: String,
    initialColor: Color,
    onDismissRequest: () -> Unit,
    onConfirm: (Color) -> Unit,
    supportsAlpha: Boolean = false,
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor.toArgb(), it) }
    }
    var hue by rememberSaveable(initialColor) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by rememberSaveable(initialColor) { mutableFloatStateOf(initialHsv[1]) }
    var value by rememberSaveable(initialColor) { mutableFloatStateOf(initialHsv[2]) }
    var alpha by rememberSaveable(initialColor) { mutableFloatStateOf(if (supportsAlpha) initialColor.alpha else 1f) }
    var hexText by rememberSaveable(initialColor) { mutableStateOf(formatHexColor(initialColor.toArgb())) }
    val complete = hexText.removePrefix("#").length == 6

    val selectedColor = Color.hsv(hue, saturation, value, alpha)

    fun syncHexFromHsv(h: Float = hue, s: Float = saturation, v: Float = value) {
        hexText = formatHexColor(Color.hsv(h, s, v).toArgb())
    }

    TCQTAlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(selectedColor, CircleShape)
                            .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape),
                    )
                    GlassTextField(
                        value = hexText,
                        onValueChange = { input ->
                            val normalized = input.uppercase()
                            if (HEX_INPUT_PATTERN.matches(normalized)) {
                                hexText = normalized
                                parseHexColor(normalized)?.let { argb ->
                                    val hsv = FloatArray(3)
                                    AndroidColor.colorToHSV(argb, hsv)
                                    hue = hsv[0]
                                    saturation = hsv[1]
                                    value = hsv[2]
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "#RRGGBB",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        cornerRadius = 12.dp,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii,
                        ),
                    )
                }

                if (!complete) {
                    Text("请输入 6 位十六进制颜色值", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                }
                ColorWheel(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onHueSatChange = { newHue, newSat ->
                        hue = newHue
                        saturation = newSat
                        syncHexFromHsv(h = newHue, s = newSat)
                    },
                    modifier = Modifier.size(220.dp),
                )

                HsvValueSlider(
                    currentHue = hue,
                    currentSaturation = saturation,
                    currentValue = value,
                    onValueChanged = { newValue ->
                        value = newValue
                        syncHexFromHsv(v = newValue)
                    },
                )

                if (supportsAlpha) {
                    HsvAlphaSlider(
                        currentHue = hue,
                        currentSaturation = saturation,
                        currentValue = value,
                        currentAlpha = alpha,
                        onAlphaChanged = { alpha = it },
                    )
                }
            }
        },
        dismissButton = {
            SecondaryButton(onClick = onDismissRequest) {
                Text("取消")
            }
        },
        confirmButton = {
            ActionButton(enabled = complete, onClick = { onConfirm(selectedColor) }) {
                Text("确定")
            }
        },
    )
}

@Composable
fun ColorWheel(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSatChange: (hue: Float, saturation: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = MiuixTheme.colorScheme.outline
    val currentColor = Color.hsv(hue, saturation, value)
    val latestOnHueSatChange by rememberUpdatedState(onHueSatChange)

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val radius = minOf(size.width, size.height) / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                if (radius <= 0f) return@awaitEachGesture

                fun update(pos: Offset) {
                    val [h, s] = wheelPointToHueSat(pos.x - center.x, pos.y - center.y, radius)
                    latestOnHueSatChange(h, s)
                }

                down.consume()
                update(down.position)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    update(change.position)
                }
            }
        },
    ) {
        val radius = size.minDimension / 2f
        val center = this.center
        drawCircle(brush = Brush.sweepGradient(HUE_WHEEL_COLORS, center), radius = radius, center = center)
        drawCircle(
            brush = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = center, radius = radius),
            radius = radius,
            center = center,
        )
        if (value < 1f) {
            drawCircle(color = Color.Black.copy(alpha = 1f - value), radius = radius, center = center)
        }
        drawCircle(color = borderColor, radius = radius, center = center, style = Stroke(width = 1.dp.toPx()))

        val angleRad = Math.toRadians(hue.toDouble())
        val indicator = Offset(
            x = center.x + (cos(angleRad) * saturation * radius).toFloat(),
            y = center.y + (sin(angleRad) * saturation * radius).toFloat(),
        )
        val indicatorRadius = 10.dp.toPx()
        drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = indicatorRadius + 2.dp.toPx(), center = indicator)
        drawCircle(color = currentColor, radius = indicatorRadius, center = indicator)
        drawCircle(color = Color.White, radius = indicatorRadius, center = indicator, style = Stroke(width = 2.5.dp.toPx()))
    }
}

internal fun wheelPointToHueSat(dx: Float, dy: Float, radius: Float): Pair<Float, Float> {
    val hue = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()) + 360f) % 360f
    val saturation = (hypot(dx.toDouble(), dy.toDouble()).toFloat() / radius).coerceIn(0f, 1f)
    return hue to saturation
}

private val HEX_INPUT_PATTERN = Regex("#?[0-9A-F]{0,6}")
private val HUE_WHEEL_COLORS = listOf(
    Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red,
)
