@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nodeflow.vpn.data.*
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import kotlin.math.roundToInt

internal fun Int.hex() = toHexString().takeLast(6).uppercase()

@Composable
internal fun ColorGrid(colors: List<Int>, current: Int, select: (Int) -> Unit) {
    val haptics = LocalFeedback.current
    FlowRow(horizontalArrangement = Arrangement.SpaceEvenly, maxItemsInEachRow = 6,
        modifier = Modifier.fillMaxWidth().selectableGroup()) {
        colors.forEach { color ->
            val (bg, fg) = tint(color)
            val chosen = color == current
            val radius by animateDpAsState(if (chosen) 11.dp else 20.dp, MaterialTheme.motionScheme.fastSpatialSpec())
            val shape = RoundedCornerShape(radius.coerceIn(0.dp, 20.dp))
            val label = hues.getOrNull(color) ?: "#${color.hex()}"
            Box(
                Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = label }
                    .selectable(chosen, role = Role.RadioButton) {
                        if (!chosen) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        select(color)
                    }.padding(4.dp).background(bg, shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                contentAlignment = Alignment.Center,
            ) { if (chosen) Icon(Icons.Rounded.Check, null, tint = fg) }
        }
    }
}

@Composable
internal fun ColorMixer(color: Int, hex: String, onChange: (Int, String) -> Unit) {
    val feedback = LocalFeedback.current
    var lastTick by remember { mutableLongStateOf(0L) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = hex,
            onValueChange = { input ->
                val text = input.trim().removePrefix("#").uppercase()
                if (text.length <= 6 && text.all { it in "0123456789ABCDEF" }) {
                    onChange(if (text.length == 6) text.toInt(16) or 0xff000000.toInt() else color, text)
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            label = { Text("Цвет HEX") }, prefix = { Text("#") }, isError = hex.length != 6,
            singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
            trailingIcon = { Box(Modifier.size(28.dp).background(Color(color), CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)) },
        )
        if (hex.length != 6) Caption("Введите 6 символов от 0 до 9 и от A до F", error = true)
        val channels = listOf("Красный" to 16, "Зелёный" to 8, "Синий" to 0)
        val tracks = listOf(Color(0xFFD65B60), Color(0xFF2F9865), Color(0xFF5886DA))
        channels.forEachIndexed { index, (name, shift) ->
            val value = (color ushr shift) and 255
            val slider = remember { SliderState(value.toFloat(), 0, 0f..255f) }
            SideEffect { slider.value = value.toFloat() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name.take(1), style = MaterialTheme.typography.labelLarge)
                Slider(
                    state = slider,
                    onValueChange = { position ->
                        val channel = position.roundToInt()
                        val changed = (color and (255 shl shift).inv()) or (channel shl shift)
                        val now = SystemClock.uptimeMillis()
                        if (channel / 8 != value / 8 && now - lastTick >= 55) {
                            feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            lastTick = now
                        }
                        onChange(changed, changed.hex())
                    },
                    onValueChangeFinished = {},
                    modifier = Modifier.weight(1f).semantics { contentDescription = name },
                    colors = SliderDefaults.colors(thumbColor = tracks[index], activeTrackColor = tracks[index]),
                )
                Text("$value", Modifier.widthIn(min = 30.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
