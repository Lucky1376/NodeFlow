@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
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
internal fun ConnectSheet(update: Node?, vm: NodeFlowModel, data: Library) {
    val context = LocalContext.current
    val token = update?.token ?: data.enrollmentToken ?: return
    var name by remember { mutableStateOf(update?.name.orEmpty()) }
    var mode by remember { mutableIntStateOf(0) }
    var line by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(update?.host.orEmpty()) }
    var port by remember { mutableStateOf("22") }
    var user by remember { mutableStateOf("root") }
    var password by remember { mutableStateOf("") }
    var existing by remember { mutableStateOf(false) }
    var apiToken by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val command = remember(token, update) { deployCommand(token, update) }
    val target = SshTarget(host.trim(), port.toIntOrNull() ?: 0, user.trim(), password)
    Headline(if (update == null) "Добавить ноду" else "Обновить ядро")
    if (update == null) NameField(name, "Название ноды") { name = it }
    else Caption("${update.name} · версия $coreVersion. Порты и конфиги сохранятся.")
    Connected(listOf("Вручную", "По SSH"), mode) { mode = it }
    AnimatedContent(mode, transitionSpec = { fadeIn() togetherWith fadeOut() }) { page ->
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (page == 0) {
                if (!existing) {
                    Caption("Выполните команду на VPS от root. Скрипт установит Docker, если его нет, и соберёт ядро. Это займёт несколько минут.")
                    FilledTonalButton(
                        onClick = { vm.copy(context, "NodeFlow", command); copied = true },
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
                    Primary("Подключить", Icons.Rounded.Link, line.isNotBlank() && (!existing || apiToken.isNotBlank())) {
                        vm.addNode(line, name, if (existing) apiToken else null)
                    }
                    TextButton(onClick = { existing = !existing }, modifier = Modifier.fillMaxWidth()) {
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
                Primary(if (update == null) "Установить по SSH" else "Обновить по SSH", Icons.Rounded.Terminal,
                    host.isNotBlank() && port.isNotEmpty() && user.isNotBlank() && password.isNotEmpty()) {
                    vm.deploy(name, target, update)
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
                Button(onClick = { vm.hostKey = null; vm.deploy(name, target, update, key) }) { Text("Совпадает") }
            },
            dismissButton = { TextButton(onClick = { vm.hostKey = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun SecretField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        shape = MaterialTheme.shapes.large,
    )
}
