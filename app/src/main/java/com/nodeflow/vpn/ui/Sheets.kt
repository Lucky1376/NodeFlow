@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import com.nodeflow.vpn.NodeFlowModel
import com.nodeflow.vpn.Sheet
import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.Badge

@Composable
internal fun Sheets(vm: NodeFlowModel, data: Library) {
    val sheet = vm.sheet ?: return
    val dismiss = {
        if (vm.busy == null) {
            if (sheet == Sheet.Backups) vm.cancelPreview()
            vm.hostKey = null
            vm.sheet = null
        }
    }
    when (sheet) {
        is Sheet.Revoke -> data.profiles.find { it.id == sheet.id }?.let {
            Confirm("Отозвать доступ?", "«${it.name}» перестанет работать. Другие конфиги останутся на ноде.", "Отозвать", dismiss) {
                vm.revoke(it)
            }
        }
        is Sheet.RemoveTag -> data.badges.find { it.id == sheet.id }?.let {
            Confirm("Удалить бейдж?", "«${it.name}» исчезнет со всех карточек. Сами конфиги сохранятся.", "Удалить", dismiss) {
                vm.removeBadge(it.id)
            }
        }
        is Sheet.Forget -> {
            val node = data.nodes.find { it.id == sheet.id } ?: return
            val used = data.profiles.any { it.nodeId == node.id }
            Confirm("Забыть ноду?", if (used) "Сначала отзовите конфиги этой ноды, чтобы не потерять доступ к ним."
                else "Телефон удалит ключи управления «${node.name}». Контейнер на сервере останется. Для повторного подключения понадобится токен API.",
                if (used) null else "Забыть", dismiss) { vm.forget(node) }
        }
        else -> {
            val secure = sheet is Sheet.Connect || sheet is Sheet.Detail || sheet is Sheet.Qr ||
                sheet is Sheet.Access || sheet == Sheet.Backups
            ModalBottomSheet(
                onDismissRequest = dismiss,
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                properties = ModalBottomSheetProperties(
                    securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
                ),
            ) {
                key(sheet) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (sheet) {
                            is Sheet.Tag -> BadgeEditor(data.badges.find { it.id == sheet.id }, vm)
                            is Sheet.Editor -> ProfileEditor(sheet, vm, data)
                            is Sheet.Server -> data.nodes.find { it.id == sheet.id }?.let { NodeSettings(it, vm) }
                            is Sheet.Connect -> ConnectSheet(sheet.update?.let(data::node), sheet.move?.let(data::node), vm, data)
                            is Sheet.Dashboard -> Dashboard(data.node(sheet.id), data, vm)
                            is Sheet.Service -> ServiceSheet(data.node(sheet.id), sheet.protocol, data, vm)
                            is Sheet.Access -> AccessSheet(data.node(sheet.id), vm)
                            Sheet.Backups -> BackupSheet(vm, data)
                            is Sheet.Qr -> data.profiles.find { it.id == sheet.id }?.let {
                                QrSheet(it, data.node(it.nodeId), vm)
                            }
                            is Sheet.Detail -> data.profiles.find { it.id == sheet.id }?.let {
                                ProfileDetail(it, data, vm)
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Confirm(title: String, detail: String, action: String?, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(detail) },
        confirmButton = {
            if (action == null) TextButton(onClick = tap(action = dismiss)) { Text("Понятно") }
            else Button(onClick = tap(action = confirm), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shapes = ButtonDefaults.shapes()) { Text(action) }
        },
        dismissButton = { if (action != null) TextButton(onClick = tap(action = dismiss)) { Text("Отмена") } },
    )
}

@Composable
internal fun Headline(label: String) {
    Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}

@Composable
internal fun NameField(name: String, label: String, limit: Int = 80, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = name, onValueChange = { if (it.length <= limit) onValue(it.replace('\n', ' ').replace('\r', ' ')) },
        label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun BadgeEditor(badge: Badge?, vm: NodeFlowModel) {
    var name by remember { mutableStateOf(badge?.name.orEmpty()) }
    var color by remember {
        val used = vm.data?.badges.orEmpty().map { it.color }
        mutableIntStateOf(badge?.color ?: hues.indices.firstOrNull { it !in used } ?: (used.size % hues.size))
    }
    var custom by remember { mutableStateOf(false) }
    var hex by remember { mutableStateOf("") }
    val palette = vm.data?.palette.orEmpty()
    val preview = name.trim().ifEmpty { "Семья" }
    val shade = tint(color).first
    Headline(if (badge == null) "Новый бейдж" else "Изменить бейдж")
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(16.dp), contentAlignment = Alignment.Center) {
            if (custom) Pill(Badge(preview, color, id = "preview"))
            else AnimatedContent(color, transitionSpec = { (scaleIn() + fadeIn()).togetherWith(scaleOut() + fadeOut()) }) {
                Pill(Badge(preview, it, id = "preview"))
            }
        }
    }
    NameField(name, "Название", 40) { name = it }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Title(if (custom) "Свой цвет" else "Цвет", Modifier.weight(1f))
        FilledTonalButton(onClick = tap {
            if (!custom) {
                color = shade.toArgb()
                hex = color.hex()
            }
            custom = !custom
        }, shapes = ButtonDefaults.shapes()) {
            Icon(if (custom) Icons.Rounded.Palette else Icons.Rounded.Colorize, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (custom) "Палитра" else "Свой цвет")
        }
    }
    if (custom) {
        ColorMixer(color, hex) { next, value -> color = next; hex = value }
        val saved = color in palette
        OutlinedButton(onClick = tap { vm.preset(color, !saved) }, enabled = hex.length == 6 && vm.busy == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shapes = ButtonDefaults.shapes()) {
            Icon(if (saved) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd, null)
            Spacer(Modifier.width(8.dp))
            Text(if (saved) "Убрать из заготовок" else "Сохранить как заготовку")
        }
    } else {
        ColorGrid(hues.indices.toList(), color) { color = it }
        if (palette.isNotEmpty()) {
            Title("Мои цвета")
            ColorGrid(palette, color) { color = it }
        }
    }
    Primary(if (badge == null) "Создать бейдж" else "Сохранить", Icons.Rounded.Check,
        name.isNotBlank() && (!custom || hex.length == 6)) {
        vm.saveBadge(badge?.id, name, color)
    }
}

@Composable
private fun ProfileEditor(sheet: Sheet.Editor, vm: NodeFlowModel, data: Library) {
    val profile = data.profiles.find { it.id == sheet.id }
    var title by remember { mutableStateOf(profile?.name.orEmpty()) }
    var tags by remember { mutableStateOf(profile?.badges ?: setOfNotNull(vm.filter)) }
    var protocol by remember { mutableStateOf(profile?.protocol ?: sheet.protocol) }
    var nodeId by remember { mutableStateOf(profile?.nodeId ?: sheet.node ?: data.nodes.first().id) }
    var login by remember(nodeId, protocol) { mutableStateOf("") }
    val node = data.node(nodeId)
    val haptics = LocalFeedback.current
    Headline(if (profile == null) "Новый конфиг" else "Имя и бейджи")
    NameField(title, "Название конфига") { title = it }
    if (profile == null) {
        if (data.nodes.size > 1) {
            Title("Нода")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                data.nodes.forEach {
                    FilterChip(selected = it.id == nodeId, onClick = tap(HapticFeedbackType.SegmentTick) { nodeId = it.id }, label = { Text(it.name) },
                        shape = CircleShape, leadingIcon = { Icon(Icons.Rounded.Dns, null, Modifier.size(18.dp)) })
                }
            }
        } else Caption("Нода · ${node.name}")
        Title("Протокол")
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Protocol.entries.forEachIndexed { index, item ->
                val selected = protocol == item
                val radius by animateDpAsState(if (selected) 28.dp else 6.dp, MaterialTheme.motionScheme.fastSpatialSpec())
                val first = if (index == 0) 24.dp else radius.coerceAtLeast(0.dp)
                val last = if (index == Protocol.entries.lastIndex) 24.dp else radius.coerceAtLeast(0.dp)
                val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh)
                Surface(
                    selected = selected, onClick = {
                        protocol = item
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    },
                    color = bg,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(first, first, last, last),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 54.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(item.icon, null)
                        Text(item.title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        RadioButton(selected, onClick = null)
                    }
                }
            }
        }
        if (!protocol.vpn) {
            val suggested = remember(nodeId, protocol, data) { data.nextLogin(nodeId, protocol) }
            OutlinedTextField(
                value = login, onValueChange = { login = it.take(64) },
                label = { Text(if (protocol == Protocol.MT) "Имя в MTProxy" else "Логин SOCKS5") },
                placeholder = { Text(suggested) }, singleLine = true,
                supportingText = { Text("Если оставить пустым, будет $suggested") },
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
            )
        }
        val revisions = vm.statuses[nodeId]?.health?.revisions
        if (revisions != null && revisions[protocol.service] != node.revision(protocol)) {
            Caption(if (revisions[protocol.service] == null) "Для выдачи конфигов обновите ядро"
                else "У ноды уже есть другие настройки этого протокола. Запись защищена.", error = true)
        }
    } else Caption("${protocol.title} · ${node.name}")
    Title("Бейджи")
    if (data.badges.isEmpty()) Caption("Создайте их в разделе «Бейджи» и добавьте на карточку в любое время.")
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        data.badges.forEach { badge ->
            TagChoice(badge, badge.id in tags) { tags = if (badge.id in tags) tags - badge.id else tags + badge.id }
        }
    }
    Primary(if (profile == null) "Создать конфиг" else "Сохранить", Icons.Rounded.Check, title.isNotBlank()) {
        vm.saveProfile(profile?.id, nodeId, protocol, title, tags, login)
    }
}

@Composable
private fun NodeSettings(node: Node, vm: NodeFlowModel) {
    var name by remember { mutableStateOf(node.name) }
    val status = vm.statuses[node.id]
    Headline("Настройки ноды")
    NameField(name, "Название") { name = it }
    Caption("${node.host}:${node.apiPort}")
    status?.health?.let { Caption("Ядро · ${it.version}") }
    status?.error?.let { Caption(it, error = true) }
    NodeActions(node, vm)
    FilledTonalButton(onClick = tap { vm.connect(node) }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Rounded.SystemUpdateAlt, null)
        Spacer(Modifier.width(8.dp))
        Text("Обновить ядро")
    }
    Primary("Сохранить", Icons.Rounded.Check, name.isNotBlank()) { vm.rename(node, name) }
}
