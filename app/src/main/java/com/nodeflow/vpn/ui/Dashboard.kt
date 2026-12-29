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
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.nodeflow.vpn.data.deploy.updateAvailable
import java.text.NumberFormat

@Composable
internal fun TrafficRow(totals: Totals, online: Boolean = false, mtOnly: Boolean = false, includeMt: Boolean = mtOnly) {
    val context = LocalContext.current
    @Composable fun Counter(icon: ImageVector, label: String, value: Long) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, label, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
            Text(Formatter.formatShortFileSize(context, value), style = MaterialTheme.typography.labelLarge)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!mtOnly) {
            Counter(Icons.Rounded.South, "Получено нодой", totals.received)
            Counter(Icons.Rounded.North, "Отправлено нодой", totals.sent)
        }
        if (includeMt || totals.combined > 0) Counter(Icons.Rounded.SwapVert, "MTProxy, всего", totals.combined)
        if (online) Text("В сети", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun NodeActions(node: Node, vm: NodeFlowModel) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ActionRow(Icons.Rounded.Key, "Строка подключения и токен API", 0, 2) { vm.sheet = Sheet.Access(node.id) }
        ActionRow(Icons.AutoMirrored.Rounded.DriveFileMove, "Перенести на другой сервер", 1, 2) { vm.connect(move = node) }
    }
}

@Composable
internal fun groupShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index + 1 == count) 24.dp else 6.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, index: Int, count: Int, click: () -> Unit) {
    Surface(onClick = tap(action = click), shape = groupShape(index, count), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun AccessSheet(node: Node, vm: NodeFlowModel) {
    Headline("Ручное подключение")
    Caption("${node.name} · Для добавления ноды на другом телефоне выберите «Уже есть нода и токен».")
    Credential("Строка подключения", node.connectionLine(), vm, sensitive = true)
    Credential("Токен API", node.token, vm, sensitive = true)
    Caption("Токен даёт управление нодой. Храните его как пароль. Чтобы перенести ещё и приватные ключи конфигов, используйте резервную копию.")
    Title("Отпечаток TLS · SHA-256")
    Text(node.fingerprint.chunked(8).joinToString(" "), style = MaterialTheme.typography.bodyMedium)
    Primary("Резервная копия", Icons.Rounded.Backup) { vm.sheet = Sheet.Backups }
}

@Composable
internal fun StatusRefresh(node: Node, vm: NodeFlowModel) {
    val status = vm.statuses[node.id]
    val loading = status?.health == null && status?.error == null
    FilledTonalIconButton(onClick = tap { vm.refresh(node) }, enabled = !loading, shapes = IconButtonDefaults.shapes()) {
        if (loading) LoadingIndicator(Modifier.size(24.dp)) else Icon(Icons.Rounded.Refresh, "Обновить статус")
    }
}

@Composable
internal fun Dashboard(node: Node, data: Library, vm: NodeFlowModel) {
    val status = vm.statuses[node.id]
    val health = status?.health
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Headline(node.name)
            Caption("${node.host}:${node.apiPort}")
        }
        IconButton(onClick = tap { vm.sheet = Sheet.Server(node.id) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Tune, "Настройки")
        }
        StatusRefresh(node, vm)
    }
    if (health?.updateAvailable == true) {
        Primary("Обновить ядро", Icons.Rounded.SystemUpdateAlt) { vm.connect(node) }
    }
    status?.error?.let { Caption(it, error = true) }
    if (health != null) {
        val system = status.system
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Title("Ядро · ${health.version}", Modifier.weight(1f))
                }
                if (system == null) Caption("Загрузка системы недоступна")
                else with(system) {
                    val uptime = buildString {
                        if (uptime_sec >= 86400) append("${uptime_sec / 86400} дн. ")
                        if (uptime_sec >= 3600) append("${uptime_sec / 3600 % 24} ч. ")
                        if (uptime_sec < 60) append("$uptime_sec с.") else append("${uptime_sec / 60 % 60} мин.")
                    }
                    Caption("Время работы · $uptime")
                    Meter("Процессор", cpu_load_percent)
                    Meter("Память", memory.percent, "${memory.used_mb} / ${memory.total_mb} МБ")
                    Meter("Диск", disk.percent, "${disk.used_gb} / ${disk.total_gb} ГБ")
                }
            }
        }
        val stats = status.services?.values?.flatMap { it.users.values }?.totals()
        if (stats != null && stats.count > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title("Трафик ноды", Modifier.weight(1f))
                Title(Formatter.formatShortFileSize(LocalContext.current, stats.total))
            }
            TrafficRow(stats, includeMt = true)
        }
    }
    Title("Сервисы")
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Protocol.entries.forEachIndexed { index, protocol ->
            val count = data.group(node.id, protocol).size
            Surface(onClick = tap { vm.sheet = Sheet.Service(node.id, protocol) },
                shape = groupShape(index, Protocol.entries.size), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileIcon(protocol)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Title(protocol.title)
                        ServiceSummary(protocol, status, count)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                }
            }
        }
    }
    Caption("Стрелки показывают приём и передачу со стороны сервера. Для MTProxy указан общий объём. Счётчики могут обнулиться при перезапуске.")
    NodeActions(node, vm)
}

@Composable
internal fun ServiceSummary(protocol: Protocol, status: NodeStatus?, count: Int) {
    val key = protocol.service
    val service = status?.services?.get(key)
    val error = key in status?.health?.degraded.orEmpty()
    val paused = key in status?.health?.paused.orEmpty()
    val users = service?.users.orEmpty()
    val total = maxOf(count, users.size)
    val text = when {
        paused -> "Выключен · конфигов $count"
        error -> "Ошибка запуска"
        status?.services == null -> "Статус недоступен"
        service == null -> if (status.health?.revisions?.get(key) == "empty") "Нет конфигов" else "Остановлен"
        protocol == Protocol.SOCKS -> "Сессии · ${service.active_connections}   Конфиги · $total"
        else -> "В сети ${users.values.count { it.is_online }} из $total"
    }
    Caption(text, error = error)
    if (!paused && service != null && (users.isNotEmpty() || protocol == Protocol.SOCKS)) {
        TrafficRow(users.values.totals(), mtOnly = protocol == Protocol.MT)
    }
}

@Composable
private fun Meter(name: String, value: Float, detail: String = "") {
    val progress by animateFloatAsState(value.coerceIn(0f, 100f) / 100f, MaterialTheme.motionScheme.defaultEffectsSpec())
    val percent = remember(value) { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(value) }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (detail.isNotEmpty()) Caption(detail)
            Text("$percent%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp))
    }
}

@Composable
internal fun BackToNode(node: Node, vm: NodeFlowModel) {
    IconButton(onClick = tap { vm.sheet = Sheet.Dashboard(node.id) }, shapes = IconButtonDefaults.shapes()) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "К ноде")
    }
}
