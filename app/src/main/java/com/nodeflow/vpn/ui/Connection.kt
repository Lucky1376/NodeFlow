@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nodeflow.vpn.NodeFlowModel
import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.deploy.*

internal fun NodeFlowModel.copy(context: Context, label: String, value: String, secret: Boolean = true) {
    val clip = ClipData.newPlainText(label, value)
    if (secret) clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (android.os.Build.VERSION.SDK_INT <= 32) notice = "Скопировано"
}

@Composable
internal fun ConnectSheet(update: Node?, move: Node?, vm: NodeFlowModel, data: Library) {
    val context = LocalContext.current
    val token = update?.token ?: data.enrollmentToken ?: return
    var name by remember { mutableStateOf((update ?: move)?.name.orEmpty()) }
    var mode by remember { mutableIntStateOf(0) }
    var line by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(update?.host.orEmpty()) }
    var port by remember { mutableStateOf("22") }
    var user by remember { mutableStateOf("root") }
    var password by remember { mutableStateOf("") }
    var existing by remember { mutableStateOf(false) }
    var apiToken by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    var domain by remember { mutableStateOf(move?.domain.orEmpty()) }
    val values = remember { mutableStateListOf("9090", "51820", "51821", "1080", "443") }
    val servicePorts = values.map { it.toIntOrNull() ?: 0 }
    val options = runCatching {
        when {
            move != null -> move.installPorts()
            custom -> InstallPorts(servicePorts[0], servicePorts[1], servicePorts[2], servicePorts[3], servicePorts[4])
            else -> null
        }
    }
    val ports = options.getOrNull()
    val dns = domain.trim().ifEmpty { null }
    val valid = options.isSuccess && (dns == null || validDomain(dns))
    val command = remember(token, update, ports, dns, valid) {
        if (valid) deployCommand(token, update, ports = ports, domain = dns) else null
    }
    var copied by remember(command) { mutableStateOf(false) }
    val target = SshTarget(host.trim(), port.toIntOrNull() ?: 0, user.trim(), password)
    fun deploy(trusted: String? = null) = vm.deploy(name, target, update, trusted, ports, dns, move)
    Headline(when {
        update != null -> "Обновить ядро"
        move != null -> "Перенести ноду"
        else -> "Добавить ноду"
    })
    when {
        update != null -> Caption("${update.name} · версия $coreVersion. Порты и конфиги сохранятся.")
        move != null -> {
            Title(move.name)
            Caption("Нужен чистый сервер и доступ к старой ноде. Перенесём ключи, конфиги, паузы и порты. Старая нода продолжит работать.")
            Caption(if (move.domain == null) "Адрес в профилях изменится. Заново раздайте их после переноса."
                else "После переноса направьте A-запись ${move.domain} на новый сервер. Проверьте подключение и только потом выключите старый.")
            options.exceptionOrNull()?.let { Caption(it.message.orEmpty(), error = true) }
        }
        else -> NameField(name, "Название ноды") { name = it }
    }
    Connected(listOf("Вручную", "По SSH"), mode) { mode = it }
    val address = if (mode == 0) line.trim().removePrefix("nodeflow://").substringBefore('|') else target.host
    if (localHost(address) || localHost((update ?: move)?.host.orEmpty())) LocalNetworkAccess(vm)
    if (update == null && move == null && (mode != 0 || !existing)) {
        OutlinedButton(onClick = tap { advanced = !advanced }, modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Tune, null)
            Spacer(Modifier.width(8.dp))
            Text(if (custom) "Свои порты и домен" else "Порты и домен")
            Spacer(Modifier.weight(1f))
            Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        AnimatedVisibility(advanced) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NameField(domain, "Домен для конфигов · необязательно", 253) { domain = it }
                Connected(listOf("Авто", "Свои порты"), if (custom) 1 else 0) { custom = it == 1 }
                if (custom) {
                    val labels = listOf("API · TCP", "WG · UDP", "AWG · UDP", "SOCKS5 · TCP", "MTProxy · TCP")
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        labels.forEachIndexed { index, label ->
                            OutlinedTextField(
                                value = values[index],
                                onValueChange = { values[index] = it.filter { ch -> ch in '0'..'9' }.take(5) },
                                label = { Text(label) }, singleLine = true,
                                isError = servicePorts[index] !in 1..65535 || servicePorts.count { it == servicePorts[index] } > 1,
                                modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                    Caption("Если порт занят, установка остановится. Откройте выбранные порты в панели хостинга.")
                } else Caption("Установщик подберёт свободные порты. При обновлении они сохранятся.")
            }
        }
        if (dns != null && !validDomain(dns)) Caption("Укажите домен без протокола и порта", error = true)
        options.exceptionOrNull()?.let { Caption(it.message.orEmpty(), error = true) }
    }
    AnimatedContent(mode, transitionSpec = { fadeIn() togetherWith fadeOut() }) { page ->
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (page == 0) {
                if (!existing) {
                    Caption("Выполните команду на VPS от root. Скрипт установит Docker, если его нет, и соберёт ядро. Это займёт несколько минут.")
                    FilledTonalButton(
                        enabled = command != null,
                        onClick = tap { command?.let { vm.copy(context, "NodeFlow", it); copied = true } },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Icon(if (copied) Icons.Rounded.Done else Icons.Rounded.ContentCopy, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(if (copied) "Команда скопирована" else "Скопировать команду")
                    }
                }
                if (update != null) {
                    Caption("Дождитесь строки nodeflow:// и проверьте соединение.")
                    Primary("Проверить обновление", Icons.Rounded.Refresh) { vm.verifyUpdate(update) }
                } else {
                    if (!existing) Caption("Когда сборка закончится, вставьте последнюю строку с сервера.")
                    OutlinedTextField(
                        value = line, onValueChange = { line = it.take(1024) },
                        label = { Text("Строка подключения") }, placeholder = { Text("nodeflow://…") },
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                        minLines = 2, maxLines = 4,
                    )
                    if (existing) {
                        SecretField(apiToken, "Токен API") { apiToken = it }
                        Caption("Старые ключи конфигов не восстанавливаются по токену. Существующие настройки защищены от перезаписи.")
                    }
                    Primary(if (move == null) "Подключить" else "Перенести конфиги", Icons.Rounded.Link,
                        line.isNotBlank() && (if (existing) apiToken.isNotBlank() else valid)) {
                        vm.addNode(line, name, if (existing) apiToken else null, move)
                    }
                    if (move == null) TextButton(onClick = tap { existing = !existing }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (existing) "Новая установка" else "Уже есть нода и токен")
                    }
                }
            } else {
                Caption("Сверьте отпечаток ключа перед подключением. Пароль не сохраняется. Нужен root или sudo без запроса пароля.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host, onValueChange = { host = it.take(253) }, singleLine = true,
                        label = { Text("Сервер") }, enabled = update == null, modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.large, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Порт") }, singleLine = true, modifier = Modifier.width(92.dp),
                        shape = MaterialTheme.shapes.large, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                NameField(user, "Пользователь SSH") { user = it }
                SecretField(password, "Пароль SSH") { password = it }
                Primary(when {
                    update != null -> "Обновить по SSH"
                    move != null -> "Установить и перенести"
                    else -> "Установить по SSH"
                }, Icons.Rounded.Terminal,
                    valid && host.isNotBlank() && target.port in 1..65535 && user.isNotBlank() && password.isNotEmpty()) {
                    deploy()
                }
            }
        }
    }
    vm.hostKey?.let { key ->
        AlertDialog(
            onDismissRequest = { vm.hostKey = null },
            icon = { Icon(Icons.Rounded.Fingerprint, null) },
            title = { Text("Проверьте ключ SSH") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Сверьте отпечаток ${target.host}:${target.port} с данными хостинга. Пароль будет отправлен после подтверждения.")
                    SelectionContainer { Text(key, fontWeight = FontWeight.SemiBold) }
                }
            },
            confirmButton = {
                Button(onClick = tap { vm.hostKey = null; deploy(key) }, enabled = valid && password.isNotEmpty()) { Text("Совпадает") }
            },
            dismissButton = { TextButton(onClick = tap { vm.hostKey = null }) { Text("Отмена") } },
        )
    }
}

@Composable
internal fun LocalNetworkAccess(vm: NodeFlowModel) {
    if (Build.VERSION.SDK_INT < 37) return
    val context = LocalContext.current
    val permission = android.Manifest.permission.ACCESS_LOCAL_NETWORK
    var granted by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        if (allowed) vm.refresh()
        else vm.error = "Для домашней ноды нужен доступ к локальной сети. Его можно включить в разрешениях NodeFlow. Подключение к публичным серверам доступно без него."
    }
    if (!granted) {
        OutlinedButton(onClick = tap { request.launch(permission) }, shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Lan, null)
            Spacer(Modifier.width(8.dp))
            Text("Разрешить доступ к локальной сети")
        }
    }
}

@Composable
internal fun SecretField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        shape = MaterialTheme.shapes.large,
    )
}
