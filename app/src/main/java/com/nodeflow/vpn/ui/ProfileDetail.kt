@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nodeflow.vpn.NodeFlowModel
import com.nodeflow.vpn.CONFIG_MIME
import com.nodeflow.vpn.ProfileDocuments
import com.nodeflow.vpn.Sheet
import com.nodeflow.vpn.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileDetail(profile: Profile, data: Library, vm: NodeFlowModel) {
    val node = data.node(profile.nodeId)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(CONFIG_MIME)) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        it.write(profile.export(node).toByteArray())
                    }
                }
                vm.sheet = null
                vm.notice = "Профиль сохранён для ${profile.protocol.title}"
            } catch (_: Exception) {
                vm.error = "Не удалось записать профиль. Выберите другую папку."
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileIcon(profile.protocol)
        Column(Modifier.weight(1f)) {
            Headline(profile.name)
            Caption("${profile.protocol.title} · ${node.name}")
        }
        IconButton(onClick = tap { vm.sheet = Sheet.Editor(profile.id) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Edit, "Имя и бейджи")
        }
    }
    TagList(data.badges.filter { it.id in profile.badges })
    val status = vm.statuses[node.id]
    if (profile.pending != null) {
        Caption(if (profile.pending == Change.ADD) "Нода пока не подтвердила создание. Ключ уже сохранён на телефоне."
            else "Отзыв пока не подтверждён. Доступ может оставаться активным.", error = true)
        Primary("Повторить", Icons.Rounded.Refresh) { vm.retry(profile) }
        return
    }
    if (status?.error != null) Caption(status.error, error = true)
    if (profile.protocol == Protocol.MT && node.pendingMt != null) {
        Caption("Сначала подтвердите смену параметров MTProxy на ноде.", error = true)
        Primary("К настройкам MTProxy", Icons.Rounded.Tune) { vm.sheet = Sheet.Service(node.id, Protocol.MT) }
        return
    }
    if (profile.protocol.service in status?.health?.paused.orEmpty()) Caption("Сервис выключен. Конфиг сохранён.")
    if (status?.health?.revisions?.get(profile.protocol.service)?.let { it != node.revision(profile.protocol) } == true) {
        Caption("Настройки на ноде изменились. Этот конфиг может быть неактуален.", error = true)
    }
    val stats = remember(profile, status) { status?.traffic(profile) }
    if (stats != null) TrafficRow(listOf(stats).totals(), stats.is_online, profile.protocol == Protocol.MT)
    else if (status?.error == null) Caption("Трафик пока недоступен")
    if (profile.protocol != Protocol.SOCKS) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(
                onClick = tap { vm.sheet = Sheet.Qr(profile.id) }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).heightIn(min = 50.dp), contentPadding = PaddingValues(8.dp),
            ) {
                Icon(Icons.Rounded.QrCode2, null)
                Spacer(Modifier.width(6.dp))
                Text("QR-код")
            }
            FilledTonalButton(
                onClick = tap {
                    if (profile.protocol == Protocol.MT) vm.copy(context, "MTProxy", profile.telegram(node))
                    else try {
                        val uri = ProfileDocuments.offer(context, profile, node, browsable = false)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = CONFIG_MIME
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newRawUri(profile.filename, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, "Поделиться конфигом"))
                    } catch (_: ActivityNotFoundException) {
                        vm.error = "Нет приложения для отправки файла"
                    }
                }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1.3f).heightIn(min = 50.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                val mt = profile.protocol == Protocol.MT
                Icon(if (mt) Icons.Rounded.ContentCopy else Icons.Rounded.Share, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (mt) "Скопировать ссылку" else "Поделиться")
            }
        }
    }
    when (profile.protocol) {
        Protocol.WG, Protocol.AWG -> {
            ImportButton(profile, node, vm)
            Caption("Файл и QR-код содержат приватный ключ. Передавайте их только владельцу конфига.")
            Caption("${node.endpoint}:${node.port(profile.protocol)} · ${profile.address}")
            Caption("Туннель обслуживает IPv4. DNS · 1.1.1.1 и 1.0.0.1")
            OutlinedButton(onClick = tap {
                try { export.launch(profile.filename) }
                catch (_: ActivityNotFoundException) { vm.error = "На телефоне нет приложения для выбора файла" }
            }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.FileDownload, null)
                Spacer(Modifier.width(8.dp))
                Text("Сохранить .conf")
            }
        }
        Protocol.MT -> {
            Primary("Открыть в Telegram", Icons.AutoMirrored.Rounded.Send) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, profile.telegram(node).toUri()))
                } catch (_: ActivityNotFoundException) {
                    vm.error = "Установите Telegram или скопируйте ссылку на другое устройство."
                }
            }
            Credential("Сервер", node.endpoint, vm)
            Credential("Порт", node.mtPort.toString(), vm)
            Credential("Имя в MTProxy", profile.identity, vm)
            Credential("Секрет для Telegram", profile.mtSecret(node), vm, sensitive = true)
            Credential("Домен маскировки", node.tlsDomain, vm)
        }
        Protocol.SOCKS -> {
            Credential("Сервер", node.endpoint, vm)
            Credential("Порт", node.socksPort.toString(), vm)
            Credential("Логин", profile.identity, vm)
            Credential("Пароль", profile.secret, vm, sensitive = true)
        }
    }
    TextButton(onClick = tap { vm.sheet = Sheet.Revoke(profile.id) }, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Icon(Icons.Rounded.LinkOff, null)
        Spacer(Modifier.width(8.dp))
        Text("Отозвать доступ")
    }
}

@Composable
internal fun Credential(label: String, value: String, vm: NodeFlowModel, sensitive: Boolean = false) {
    val context = LocalContext.current
    var hidden by remember(value) { mutableStateOf(sensitive) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Caption(label)
            Text(if (hidden) "••••••••" else value)
        }
        if (sensitive) IconButton(onClick = tap { hidden = !hidden }) {
            Icon(if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (hidden) "Показать · $label" else "Скрыть · $label")
        }
        IconButton(onClick = tap { vm.copy(context, label, value) }) {
            Icon(Icons.Rounded.ContentCopy, "Скопировать · $label")
        }
    }
}

@Composable
private fun ImportButton(profile: Profile, node: Node, vm: NodeFlowModel) {
    val context = LocalContext.current
    val title = profile.protocol.title
    var show by remember { mutableStateOf(false) }
    Primary("Импорт в $title", Icons.Rounded.FileOpen) { show = true }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        icon = { Icon(Icons.Rounded.FolderOpen, null) },
        title = { Text("Импорт в $title") },
        text = { Text("1. Нажмите «+» и выберите импорт из файла.\n\n2. В меню выбора файлов откройте NodeFlow.\n\n3. Выберите ${profile.filename}.\n\nФайл будет доступен 5 минут.") },
        confirmButton = {
            Button(onClick = tap {
                show = false
                val target = if (profile.protocol == Protocol.WG) "com.wireguard.android" else "org.amnezia.awg"
                try {
                    val intent = context.packageManager.getLaunchIntentForPackage(target) ?: throw ActivityNotFoundException()
                    ProfileDocuments.offer(context, profile, node, browsable = true)
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    vm.error = "Установите $title или сохраните файл .conf для другого устройства."
                }
            }) { Text("Открыть $title") }
        },
        dismissButton = { TextButton(onClick = tap { show = false }) { Text("Отмена") } },
    )
}

@Composable
internal fun QrSheet(profile: Profile, node: Node, vm: NodeFlowModel) {
    val code by produceState<com.google.zxing.common.BitMatrix?>(null, profile, node) {
        value = withContext(Dispatchers.Default) { qrMatrix(profile.qrText(node)) }
    }
    Headline(profile.name)
    val app = if (profile.protocol == Protocol.MT) "Telegram" else profile.protocol.title
    Caption("$app · ${node.name}")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.White) {
            val matrix = code
            if (matrix == null) Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else Canvas(Modifier.widthIn(max = 400.dp).fillMaxWidth().aspectRatio(1f).semantics {
                contentDescription = "QR-код для $app"
            }) {
                val unit = (size.minDimension / matrix.width).toInt().toFloat()
                val inset = ((size.minDimension - unit * matrix.width) / 2).toInt()
                for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                    if (matrix[x, y]) drawRect(Color.Black, Offset(inset + x * unit, inset + y * unit), Size(unit, unit))
                }
            }
        }
    }
    Caption("Отсканируйте в $app на другом устройстве. Код даёт доступ к конфигу.")
    Primary("К конфигу", Icons.Rounded.Check) { vm.sheet = Sheet.Detail(profile.id) }
}
