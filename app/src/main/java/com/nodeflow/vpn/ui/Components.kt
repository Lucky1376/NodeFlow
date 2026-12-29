@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.Badge

internal val Protocol.icon get() = when (this) {
    Protocol.WG -> Icons.Rounded.Shield
    Protocol.AWG -> Icons.Rounded.EnhancedEncryption
    Protocol.SOCKS -> Icons.Rounded.SwapHoriz
    Protocol.MT -> Icons.AutoMirrored.Rounded.Send
}

internal val hues = listOf(
    "Сиреневый", "Мятный", "Персиковый", "Голубой", "Розовый", "Жёлтый",
    "Красный", "Апельсиновый", "Лаймовый", "Изумрудный", "Бирюзовый", "Лазурный",
    "Индиго", "Фиолетовый", "Фуксия", "Какао", "Серо-синий", "Графитовый",
)
private val light = listOf(
    0xFFE9DDFE, 0xFFC5F3DC, 0xFFFFDDC5, 0xFFCEE7FF, 0xFFFFD9E7, 0xFFFFEDAA,
    0xFFFFDAD6, 0xFFFFDF9B, 0xFFD8F796, 0xFFB4F1B5, 0xFFA3F3EB, 0xFFB0ECFF,
    0xFFDDE1FF, 0xFFF0DBFF, 0xFFFFD4F5, 0xFFF5DBC9, 0xFFD6E5EF, 0xFFE5E2E6,
)
private val dark = listOf(
    0xFF503B70, 0xFF18513F, 0xFF693D21, 0xFF1E486E, 0xFF71344F, 0xFF5C4B13,
    0xFF842622, 0xFF784008, 0xFF364F00, 0xFF095326, 0xFF00504B, 0xFF004D61,
    0xFF333F85, 0xFF622D83, 0xFF7C226C, 0xFF5F4130, 0xFF374A56, 0xFF464548,
)

internal fun onColor(color: Color) = if (color.luminance() > .179f) Color.Black else Color.White

@Composable
internal fun tint(index: Int): Pair<Color, Color> {
    if (index.customColor()) return Color(index) to onColor(Color(index))
    val night = MaterialTheme.colorScheme.surface.luminance() < 0.4f
    val pale = Color(light[index])
    val deep = Color(dark[index])
    return if (night) deep to pale else pale to deep
}

@Composable
internal fun Glyph(icon: ImageVector, modifier: Modifier = Modifier, hue: Int? = null, shape: Shape = CircleShape) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = hue?.let { tint(it) } ?: (colors.primaryContainer to colors.onPrimaryContainer)
    Box(modifier.size(50.dp).background(bg, shape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.fillMaxSize(.52f), tint = fg)
    }
}

@Composable
internal fun ProfileIcon(protocol: Protocol) {
    val shape = when (protocol) {
        Protocol.WG -> MaterialShapes.Cookie9Sided
        Protocol.AWG -> MaterialShapes.PuffyDiamond
        Protocol.MT -> MaterialShapes.Circle
        Protocol.SOCKS -> MaterialShapes.Cookie4Sided
    }.toShape()
    Glyph(protocol.icon, hue = protocol.ordinal, shape = shape)
}

@Composable
internal fun Pill(badge: Badge) {
    val (container, content) = tint(badge.color)
    Surface(color = container, contentColor = content, shape = CircleShape) {
        Text(badge.name, Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun TagList(badges: List<Badge>) {
    if (badges.isNotEmpty()) FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        badges.forEach { Pill(it) }
    }
}

@Composable
internal fun TagChoice(badge: Badge, checked: Boolean, toggle: () -> Unit) {
    val haptics = LocalFeedback.current
    val (bg, fg) = tint(badge.color)
    FilterChip(
        selected = checked,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            toggle()
        },
        label = { Text(badge.name) },
        shape = CircleShape,
        leadingIcon = {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
            else Box(Modifier.size(12.dp).background(if (bg.luminance() < .4f) fg else fg.copy(alpha = .8f), CircleShape))
        },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = bg, selectedLabelColor = fg, selectedLeadingIconColor = fg),
    )
}

@Composable
internal fun Connected(options: List<String>, current: Int, onChoice: (Int) -> Unit) {
    val haptics = LocalFeedback.current
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { index, text ->
            ToggleButton(
                checked = index == current,
                onCheckedChange = { selected ->
                    if (selected) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onChoice(index)
                    }
                },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp),
            ) { Text(text, textAlign = TextAlign.Center) }
        }
    }
}

internal class Action(val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
internal fun Actions(name: String, vararg actions: Action) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = tap { open = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.MoreVert, "Действия · $name")
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1), containerColor = MenuDefaults.groupVibrantContainerColor) {
                actions.forEachIndexed { index, action ->
                    DropdownMenuItem(
                        onClick = tap { open = false; action.run() },
                        shape = MenuDefaults.itemShape(index, actions.size).shape,
                        colors = MenuDefaults.itemVibrantColors(),
                        leadingIcon = { Icon(action.icon, null) },
                        text = { Text(action.label) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun BadgeFilters(badges: List<Badge>, active: String?, onSelect: (String?) -> Unit) {
    val selected = badges.find { it.id == active }
    val favorites = badges.take(2).toMutableList()
    if (selected != null && selected !in favorites) favorites[1] = selected
    Row(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = active == null, onClick = tap(HapticFeedbackType.SegmentTick) { onSelect(null) }, label = { Text("Все") }, shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
            favorites.forEach { badge ->
                TagChoice(badge, badge == selected) { onSelect(if (badge == selected) null else badge.id) }
            }
        }
        if (badges.size > favorites.size) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = tap { open = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.FilterList, "Все бейджи")
                }
                DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1), containerColor = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        badges.forEachIndexed { index, badge ->
                            DropdownMenuItem(
                                text = { Pill(badge) },
                                shape = MenuDefaults.itemShape(index, badges.size).shape,
                                onClick = tap(HapticFeedbackType.SegmentTick) { open = false; onSelect(if (badge == selected) null else badge.id) },
                                trailingContent = if (badge == selected) {{ Icon(Icons.Rounded.Check, null) }} else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Primary(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = tap(action = onClick),
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
    ) {
        Icon(icon, null, Modifier.size(21.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, lineHeight = 20.sp,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Empty(
    icon: ImageVector,
    title: String,
    detail: String,
    button: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val growth by animateFloatAsState(if (started) 1f else .62f, MaterialTheme.motionScheme.defaultSpatialSpec())
    val flower = MaterialShapes.Cookie9Sided.toShape()
    val diamond = MaterialShapes.PuffyDiamond.toShape()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(200.dp, 144.dp).graphicsLayer {
            scaleX = growth
            scaleY = growth
            rotationZ = (growth - 1f) * 55f
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp).size(45.dp)
                .background(colors.tertiaryContainer, diamond))
            Box(Modifier.align(Alignment.BottomStart).padding(bottom = 12.dp).size(32.dp)
                .background(colors.secondaryContainer, CircleShape))
            Glyph(icon, Modifier.size(132.dp), shape = flower)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
            lineHeight = 23.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = tap(action = onClick), shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 52.dp)) {
            Icon(if (icon == Icons.Rounded.SearchOff) Icons.Rounded.Close else Icons.Rounded.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(button)
        }
    }
}
