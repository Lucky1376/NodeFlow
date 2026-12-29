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
import com.nodeflow.vpn.NodeFlowModel
import com.nodeflow.vpn.Sheet
import com.nodeflow.vpn.data.*
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import com.nodeflow.vpn.BuildConfig

@Composable
internal fun Settings(data: Library, vm: NodeFlowModel) {
    val context = LocalContext.current
    val current = data.preferences
    val feedback = LocalFeedback.current
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Title("Оформление")
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Surface(color = colors.surfaceContainer, shape = groupShape(0, 3)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnimatedContent(current.theme) { mode ->
                            Glyph(when (mode) {
                                AppTheme.SYSTEM -> Icons.Rounded.BrightnessAuto
                                AppTheme.LIGHT -> Icons.Rounded.LightMode
                                AppTheme.DARK -> Icons.Rounded.DarkMode
                            })
                        }
                        Title("Тема приложения")
                    }
                    Connected(listOf("Система", "Светлая", "Тёмная"), current.theme.ordinal) { index ->
                        vm.preferences(current.copy(theme = AppTheme.entries[index]))
                    }
                }
            }
            SettingSwitch(Icons.Rounded.Palette, "Динамические цвета",
                if (Build.VERSION.SDK_INT >= 31) "Палитра из обоев телефона" else "Доступно с Android 12",
                current.dynamic && Build.VERSION.SDK_INT >= 31, 1, Build.VERSION.SDK_INT >= 31) {
                feedback.toggle(it)
                vm.preferences(current.copy(dynamic = it))
            }
            SettingSwitch(Icons.Rounded.Vibration, "Вибрация", "Тактильный отклик при действиях",
                current.haptics, 2) {
                if (!it) feedback.toggle(false)
                vm.preferences(current.copy(haptics = it))
            }
            var previous by remember { mutableStateOf(current.haptics) }
            LaunchedEffect(current.haptics) {
                if (current.haptics && !previous) feedback.toggle(true)
                previous = current.haptics
            }
        }
        Title("Данные")
        LocalNetworkAccess(vm)
        Surface(onClick = tap { vm.sheet = Sheet.Backups }, color = colors.surfaceContainer,
            shape = MaterialTheme.shapes.extraLarge) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Glyph(Icons.Rounded.Backup, hue = 1)
                Column(Modifier.weight(1f)) {
                    Title("Резервная копия")
                    Caption("Экспорт и восстановление данных")
                }
                Icon(Icons.Rounded.FolderOpen, null, tint = colors.onSurfaceVariant)
            }
        }
        Title("Обновление приложения")
        Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Glyph(Icons.Rounded.SystemUpdate, hue = 3)
                    Column(Modifier.weight(1f)) {
                        Title("NodeFlow ${BuildConfig.VERSION_NAME}")
                        Caption("Стабильные версии на GitHub")
                    }
                    if (vm.checkingUpdate) LoadingIndicator(Modifier.size(28.dp))
                }
                vm.updateResult?.let { Caption(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                vm.release?.let { release ->
                    Primary("Открыть релиз", Icons.AutoMirrored.Rounded.OpenInNew) {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, release.page.toUri())) }
                        catch (_: ActivityNotFoundException) { vm.error = "Нет приложения для просмотра ссылок" }
                    }
                }
                FilledTonalButton(onClick = tap { vm.checkUpdates() }, enabled = !vm.checkingUpdate,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Refresh, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (vm.checkingUpdate) "Проверяю GitHub" else "Проверить обновления")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(icon: ImageVector, title: String, subtitle: String, checked: Boolean,
    index: Int, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Surface(shape = groupShape(index, 3), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = change)
            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Title(title)
                Caption(subtitle)
            }
            StateSwitch(checked, enabled)
        }
    }
}

@Composable
internal fun StateSwitch(checked: Boolean, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Switch(checked = checked, onCheckedChange = null, enabled = enabled,
        colors = SwitchDefaults.colors(checkedThumbColor = colors.onPrimary, checkedIconColor = colors.primary),
        thumbContent = {
            Icon(if (checked) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(16.dp))
        })
}
