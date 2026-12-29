@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nodeflow.vpn.NodeFlowModel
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
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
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
        IconButton(onClick = { vm.sheet = Sheet.Editor(profile.id) }, shapes = IconButtonDefaults.shapes()) {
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
    if (status?.health?.revisions?.get(profile.protocol.service)?.let { it != node.revision(profile.protocol) } == true) {
        Caption("Настройки на ноде изменились. Этот конфиг может быть неактуален.", error = true)
    }
    when (profile.protocol) {
        Protocol.WG, Protocol.AWG -> {
            Caption("Сохраните .conf и выберите импорт из файла в ${profile.protocol.title}${if (profile.protocol == Protocol.AWG) " 3.1" else ""}. В файле есть приватный ключ.")
            Caption("${node.endpoint}:${node.port(profile.protocol)} · ${profile.address}")
            Caption("Туннель обслуживает IPv4. DNS · 1.1.1.1 и 1.0.0.1")
            Primary("Сохранить .conf", Icons.Rounded.FileDownload) {
                try { export.launch(profile.filename) }
                catch (_: ActivityNotFoundException) { vm.error = "На телефоне нет приложения для выбора файла" }
            }
        }
        Protocol.MT -> {
            Caption("${node.endpoint}:${node.mtPort}")
            Primary("Открыть в Telegram", Icons.AutoMirrored.Rounded.Send) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, profile.telegram(node).toUri()))
                } catch (_: ActivityNotFoundException) {
                    vm.error = "Установите Telegram или скопируйте ссылку на другое устройство."
                }
            }
            FilledTonalButton(
                onClick = { vm.copy(context, "MTProxy", profile.telegram(node)) },
                modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes(),
            ) { Text("Скопировать ссылку") }
        }
        Protocol.SOCKS -> {
            Credential("Сервер", node.endpoint, vm)
            Credential("Порт", node.socksPort.toString(), vm)
            Credential("Логин", profile.id, vm)
            Credential("Пароль", profile.secret, vm, sensitive = true)
        }
    }
    TextButton(onClick = { vm.sheet = Sheet.Revoke(profile.id) }, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Icon(Icons.Rounded.LinkOff, null)
        Spacer(Modifier.width(8.dp))
        Text("Отозвать доступ")
    }
}

@Composable
private fun Credential(label: String, value: String, vm: NodeFlowModel, sensitive: Boolean = false) {
    val context = LocalContext.current
    var hidden by remember { mutableStateOf(sensitive) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Caption(label)
            Text(if (hidden) "••••••••" else value)
        }
        if (sensitive) IconButton(onClick = { hidden = !hidden }) {
            Icon(if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (hidden) "Показать пароль" else "Скрыть пароль")
        }
        IconButton(onClick = { vm.copy(context, label, value) }) {
            Icon(Icons.Rounded.ContentCopy, "Скопировать · $label")
        }
    }
}
