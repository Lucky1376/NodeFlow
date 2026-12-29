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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ServiceSheet(node: Node, protocol: Protocol, data: Library, vm: NodeFlowModel) {
    val status = vm.statuses[node.id]
    val health = status?.health
    val group = data.group(node.id, protocol)
    val paused = protocol.service in health?.paused.orEmpty()
    val feedback = LocalFeedback.current
    val canWrite = (protocol != Protocol.MT || node.pendingMt == null) &&
        health?.revisions?.get(protocol.service) == node.revision(protocol) &&
        group.none { it.pending != null }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BackToNode(node, vm)
        Column(Modifier.weight(1f)) {
            Headline(protocol.title)
            Caption("${node.name} · ${node.port(protocol)} ${if (protocol.vpn) "UDP" else "TCP"}")
        }
        StatusRefresh(node, vm)
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (health?.paused != null) {
                Row(Modifier.fillMaxWidth().toggleable(!paused, canWrite, Role.Switch) {
                    feedback.toggle(it)
                    vm.setPaused(node, protocol, !it)
                }, verticalAlignment = Alignment.CenterVertically) {
                    Title(if (paused) "Сервис выключен" else "Сервис включён", Modifier.weight(1f))
                    StateSwitch(!paused, canWrite)
                }
                if (!canWrite) Caption("Завершите синхронизацию или восстановите конфиги из копии.", error = true)
            }
            ServiceSummary(protocol, status, group.size)
        }
    }
    if (status?.error != null) Caption(status.error, error = true)
    if (health != null && health.paused == null) {
        Caption("Чтобы выключать сервисы без потери конфигов, обновите ядро.")
        Primary("Обновить ядро", Icons.Rounded.SystemUpdateAlt) { vm.connect(node) }
    }
    if (paused) Caption("Конфиги сохранены. Доступ вернётся после включения.")
    else if (health?.revisions?.get(protocol.service) == "empty") Caption("Сервис запустится с первым конфигом.")
    Diagnostics(node, protocol, paused)
    if (protocol == Protocol.MT) MtSettings(node, canWrite, vm)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Title("Конфиги · ${group.size}", Modifier.weight(1f))
        FilledTonalButton(onClick = tap { vm.sheet = Sheet.Editor(node = node.id, protocol = protocol) },
            shapes = ButtonDefaults.shapes(), enabled = canWrite) {
            Icon(Icons.Rounded.Add, null)
            Text("Создать")
        }
    }
    group.forEach { profile ->
        val stats = remember(status, profile) { status?.traffic(profile) }
        Surface(onClick = tap { vm.sheet = Sheet.Detail(profile.id) }, shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Title(profile.name)
                Caption(if (protocol.vpn) profile.address else profile.identity)
                if (stats != null) TrafficRow(listOf(stats).totals(), stats.is_online, protocol == Protocol.MT)
                TagList(data.badges.filter { it.id in profile.badges })
            }
        }
    }
}

@Composable
private fun MtSettings(node: Node, canWrite: Boolean, vm: NodeFlowModel) {
    node.pendingMt?.let { change ->
        Caption("Нода не подтвердила параметры MTProxy для ${change.domain}. Повторите запись тех же настроек.", error = true)
        Primary("Повторить сохранение", Icons.Rounded.Refresh) { vm.configureMt(node, change.domain, change.adTag) }
        return
    }
    var expanded by remember { mutableStateOf(false) }
    var domain by remember(node) { mutableStateOf(node.tlsDomain) }
    var adTag by remember(node) { mutableStateOf(node.adTag) }
    val valid = validDomain(domain.trim()) && validAdTag(adTag.trim())
    val changed = domain.trim() != node.tlsDomain || adTag.trim() != node.adTag
    OutlinedButton(onClick = tap { expanded = !expanded }, shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Icon(Icons.Rounded.Tune, null)
        Spacer(Modifier.width(8.dp))
        Text("Домен и спонсорский канал")
    }
    AnimatedVisibility(expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NameField(domain, "Домен маскировки", 253) { domain = it }
            if (!validDomain(domain.trim())) Caption("Нужен домен без https:// и пути", error = true)
            else if (domain.trim() != node.tlsDomain) Caption("После смены домена отправьте новые ссылки и QR-коды всем, кто пользуется MTProxy.")
            NameField(adTag, "Спонсорский канал · ad_tag", 32) { adTag = it }
            Caption("Метка от Telegram · 32 шестнадцатеричных символа. Оставьте поле пустым, чтобы убрать канал.",
                error = !validAdTag(adTag.trim()))
            Primary(if (changed) "Применить к MTProxy" else "Настройки сохранены", Icons.Rounded.Check,
                canWrite && valid && changed) { vm.configureMt(node, domain.trim(), adTag.trim()) }
        }
    }
}

private val checks = mapOf(
    "process" to "Процесс", "interface" to "Интерфейс", "peers" to "Пиры в конфиге",
    "ip_forward" to "Пересылка IP", "nat" to "NAT и выход в интернет", "auth" to "Авторизация",
    "listen" to "Внутренний порт", "local_api" to "Локальный API", "fake_tls" to "Домен маскировки",
    "external" to "Подключение с телефона",
)

@Composable
private fun Diagnostics(node: Node, protocol: Protocol, paused: Boolean) {
    var attempt by remember(paused) { mutableIntStateOf(0) }
    var result by remember(node, paused) { mutableStateOf<List<Diagnostic>?>(null) }
    var error by remember(node, paused) { mutableStateOf<String?>(null) }
    val loading = attempt > 0 && result == null && error == null
    LaunchedEffect(node, attempt) {
        if (attempt > 0 && !paused) try {
            result = withContext(Dispatchers.IO) { NodeApi(node).diagnose(protocol) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? NodeError)?.message ?: "Не удалось получить результаты. Проверьте соединение и повторите."
        }
    }
    FilledTonalButton(onClick = tap { result = null; error = null; attempt++ },
        enabled = !loading && !paused, shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        if (loading) LoadingIndicator(Modifier.size(24.dp)) else Icon(Icons.Rounded.MonitorHeart, null)
        Spacer(Modifier.width(8.dp))
        Text(when {
            loading -> "Проверяю сервис"
            attempt == 0 -> "Диагностика"
            else -> "Повторить диагностику"
        })
    }
    error?.let { Caption(it, error = true) }
    result?.let { items ->
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Title(if (items.any { it.status == "fail" || it.status == "warn" }) "Есть замечания" else "Проверки завершены")
                items.forEach { check ->
                    val colors = MaterialTheme.colorScheme
                    val (icon, label, tint) = when (check.status) {
                        "ok" -> Triple(Icons.Rounded.CheckCircle, "В порядке", colors.primary)
                        "warn" -> Triple(Icons.Rounded.Warning, "Предупреждение", colors.tertiary)
                        "fail" -> Triple(Icons.Rounded.Error, "Ошибка", colors.error)
                        else -> Triple(Icons.Rounded.RemoveCircleOutline, "Пропущено", colors.outline)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(icon, label, tint = tint)
                        Column(Modifier.weight(1f)) {
                            Text(checks[check.id] ?: check.id, fontWeight = FontWeight.Medium)
                            if (check.detail.isNotBlank()) Caption(check.detail.take(220))
                        }
                        check.latency_ms?.let { Caption("$it мс") }
                    }
                }
            }
        }
    }
}
