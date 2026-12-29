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
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.time.LocalDate

@Composable
internal fun BackupSheet(vm: NodeFlowModel, current: Library) {
    val preview = vm.preview
    Headline("Резервная копия")
    if (preview != null) {
        RestoreSheet(vm, current, preview)
        return
    }
    var mode by remember { mutableIntStateOf(if (current.nodes.isEmpty() && current.badges.isEmpty()) 1 else 0) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var input by remember { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && password.length >= 8 && password == confirmation) {
            vm.backup(uri, password.toCharArray(), importing = false)
            password = ""
            confirmation = ""
        }
    }
    val select = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) input = uri
    }
    Connected(listOf("Экспорт", "Импорт"), mode) {
        mode = it
        password = ""
        confirmation = ""
    }
    if (mode == 0) {
        Inventory(current)
        Caption("Внутри будут ключи, ноды, токены API, конфиги, бейджи, свои цвета и настройки приложения. Пароли SSH не сохраняются.")
        SecretField(password, "Пароль копии") { password = it.take(256) }
        SecretField(confirmation, "Повторите пароль") { confirmation = it.take(256) }
        Caption(if (confirmation.isNotEmpty() && password != confirmation) "Пароли не совпадают"
            else "Минимум 8 символов. Сохраните пароль отдельно. Без него восстановить копию не получится.",
            error = confirmation.isNotEmpty() && password != confirmation)
        Primary("Зашифровать и сохранить", Icons.Rounded.Lock, password.length >= 8 && password == confirmation) {
            try { create.launch("NodeFlow-${LocalDate.now()}.nfbackup") }
            catch (_: ActivityNotFoundException) { vm.error = "На телефоне нет приложения для выбора файла" }
        }
    } else {
        Caption("Выберите .nfbackup и введите его пароль. Перед импортом можно посмотреть содержимое и выбрать, что оставить.")
        OutlinedButton(onClick = tap {
            try { select.launch(arrayOf("*/*")) }
            catch (_: ActivityNotFoundException) { vm.error = "На телефоне нет приложения для выбора файла" }
        }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(if (input == null) Icons.Rounded.FolderOpen else Icons.Rounded.CheckCircle, null)
            Spacer(Modifier.width(10.dp))
            Text(if (input == null) "Выбрать файл" else "Файл выбран · Изменить")
        }
        SecretField(password, "Пароль копии") { password = it.take(256) }
        Primary("Открыть копию", Icons.Rounded.LockOpen, password.isNotEmpty() && input != null) {
            input?.let { vm.backup(it, password.toCharArray(), importing = true) }
            password = ""
        }
    }
}

@Composable
private fun Inventory(library: Library) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Ноды" to library.nodes.size, "Конфиги" to library.profiles.size,
                "Бейджи" to library.badges.size).forEach { (name, count) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$count", style = MaterialTheme.typography.headlineMedium)
                    Text(name, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun RestoreSheet(vm: NodeFlowModel, current: Library, incoming: Library) {
    var replace by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val merge = remember(current, incoming) { current.merge(incoming) }
    Inventory(incoming)
    if (incoming.nodes.isNotEmpty()) Caption(incoming.nodes.joinToString(limit = 6) { it.name })
    Connected(listOf("Объединить", "Заменить всё"), if (replace) 1 else 0) { replace = it == 1 }
    if (replace) {
        Caption("Все текущие данные на телефоне будут заменены содержимым копии. Сервисы на серверах останутся без изменений.", error = true)
    } else {
        Caption("Добавим ноды, бейджи и цвета. Сохраним настройки приложения и местные конфиги. Для нод, добавленных только по токену, восстановим ключи из копии.")
        if (merge.skipped > 0) Caption("Пропущено нод с совпадающими данными · ${merge.skipped}")
        Caption("После импорта · ${merge.library.nodes.size} нод, ${merge.library.profiles.size} конфигов, ${merge.library.badges.size} бейджей")
    }
    Primary(if (replace) "Заменить данные" else "Объединить данные", Icons.Rounded.Restore) {
        if (replace) confirm = true else vm.restore(false)
    }
    TextButton(onClick = tap(action = vm::cancelPreview), modifier = Modifier.fillMaxWidth()) { Text("Другая копия") }
    if (confirm) Confirm("Заменить все данные?", "Удалятся текущие локальные ключи и настройки. Останутся только данные из файла. Отменить замену нельзя.",
        "Заменить", { confirm = false }) {
        confirm = false
        vm.restore(true)
    }
}
