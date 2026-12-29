@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nodeflow.vpn.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nodeflow.vpn.NodeFlowModel
import com.nodeflow.vpn.Sheet
import com.nodeflow.vpn.data.*

private val pages = listOf("Конфиги", "Ноды", "Бейджи")
private val icons = listOf(Icons.Rounded.Layers, Icons.Rounded.Dns, Icons.Rounded.Sell)

@Composable
fun NodeFlowApp(vm: NodeFlowModel) {
    val data = vm.data
    if (data == null) {
        Surface(Modifier.fillMaxSize()) {
            Box(contentAlignment = Alignment.Center) {
                val failure = vm.error
                if (failure == null) LoadingIndicator()
                else Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(failure, textAlign = TextAlign.Center)
                    TextButton(onClick = { vm.load() }) { Text("Повторить") }
                }
            }
        }
        return
    }

    val tab = vm.tab
    val snacks = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val lists = List(3) { key(it) { rememberLazyListState() } }
    val hasContent = when (tab) {
        0 -> data.profiles.isNotEmpty()
        1 -> data.nodes.isNotEmpty()
        else -> data.badges.isNotEmpty()
    }
    val extended by remember(tab) {
        derivedStateOf { !lists[tab].canScrollForward && !lists[tab].canScrollBackward }
    }
    val notice = vm.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snacks.showSnackbar(notice)
            vm.notice = null
        }
    }
    BackHandler(enabled = tab != 0 && vm.sheet == null) { vm.tab = 0 }

    Scaffold(
        containerColor = colors.surface,
        snackbarHost = { SnackbarHost(snacks) },
        bottomBar = {
            NavigationBar(containerColor = colors.surfaceContainer) {
                pages.forEachIndexed { index, text ->
                    val selected = index == tab
                    val size by animateFloatAsState(if (selected) 1.09f else .94f, MaterialTheme.motionScheme.fastSpatialSpec())
                    NavigationBarItem(
                        selected = selected,
                        icon = { Icon(icons[index], null, Modifier.graphicsLayer { scaleX = size; scaleY = size }) },
                        label = { Text(text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                        onClick = {
                            if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            vm.tab = index
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(hasContent && (tab != 0 || !vm.searching), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                ExtendedFloatingActionButton(
                    expanded = extended,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        when (tab) {
                            0 -> vm.sheet = Sheet.Editor()
                            1 -> vm.connect()
                            else -> vm.sheet = Sheet.Tag()
                        }
                    },
                    icon = { Icon(Icons.Rounded.Add, listOf("Новый конфиг", "Добавить ноду", "Новый бейдж")[tab]) },
                    text = { Text(listOf("Конфиг", "Нода", "Бейдж")[tab]) },
                )
            }
        },
    ) { insets ->
        AnimatedContent(tab, Modifier.padding(insets).fillMaxSize(), transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            (slideInHorizontally(spring(stiffness = 420f)) { it * direction / 5 } + fadeIn())
                .togetherWith(slideOutHorizontally { -it * direction / 6 } + fadeOut())
        }) { page ->
            Page(page, data, vm, lists[page])
        }
    }
    Sheets(vm, data)
    vm.busy?.let { label ->
        var visible by remember(label) { mutableStateOf(false) }
        LaunchedEffect(label) { kotlinx.coroutines.delay(240); visible = true }
        if (visible) {
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                icon = { LoadingIndicator() },
                title = { Text(label, textAlign = TextAlign.Center) },
            )
        }
    }
    vm.error?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.error = null },
            icon = { Icon(Icons.Rounded.ErrorOutline, null) },
            title = { Text("Не получилось") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.error = null }) { Text("Понятно") } },
        )
    }
}

@Composable
private fun Page(page: Int, data: Library, vm: NodeFlowModel, state: LazyListState) {
    val colors = MaterialTheme.colorScheme
    val configs = page == 0
    val active = vm.filter
    val query = vm.query.trim()
    val shown = remember(data, query, active) {
        data.profiles.asReversed().filter {
            (active == null || active in it.badges) &&
                (query.isBlank() || it.name.contains(query, true) ||
                    it.protocol.title.contains(query, true) || data.node(it.nodeId).name.contains(query, true))
        }
    }
    val count = when (page) {
        0 -> shown.size
        1 -> data.nodes.size
        else -> data.badges.size
    }
    val checking = data.nodes.any { vm.statuses[it.id]?.let { s -> s.health == null && s.error == null } == true }
    BackHandler(configs && (vm.searching || active != null) && vm.sheet == null) {
        if (vm.searching) vm.endSearch() else vm.filter = null
    }
    LazyColumn(
        state = state, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 106.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("header") {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(pages[page], Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
                    if (count > 0) Surface(Modifier.padding(start = 10.dp), shape = CircleShape,
                        color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                        Text(count.toString(), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
                if (configs && data.profiles.isNotEmpty()) {
                    IconButton(onClick = { if (vm.searching) vm.endSearch() else vm.searching = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(if (vm.searching) Icons.Rounded.SearchOff else Icons.Rounded.Search, "Поиск")
                    }
                }
                if (page < 2 && data.nodes.isNotEmpty()) {
                    FilledTonalIconButton(enabled = !checking, onClick = { vm.refresh() }, shapes = IconButtonDefaults.shapes()) {
                        if (checking) LoadingIndicator(Modifier.size(24.dp)) else Icon(Icons.Rounded.Refresh, "Обновить статус")
                    }
                }
            }
        }
        if (configs && data.profiles.isNotEmpty()) {
            if (vm.searching) item("search") {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(
                    value = vm.query, onValueChange = { vm.query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus), shape = CircleShape,
                    placeholder = { Text("Имя, нода или протокол") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    trailingIcon = {
                        IconButton(onClick = vm::endSearch) { Icon(Icons.Rounded.Close, "Сбросить поиск") }
                    },
                )
            }
            if (data.badges.isNotEmpty()) item("tags") {
                BadgeFilters(data.badges, active) { vm.filter = it }
            }
        }
        when (page) {
            0 -> {
                if (data.profiles.isEmpty()) item {
                    if (data.nodes.isEmpty()) Empty(
                        Icons.Rounded.Hub, "Подключите ноду",
                        "Добавьте свой сервер, чтобы создавать конфиги и делиться доступом.",
                        "Добавить ноду",
                    ) { vm.connect() }
                    else Empty(
                        Icons.Rounded.Layers, "Первый конфиг",
                        "Выберите протокол, дайте конфигу имя и добавьте бейджи.",
                        "Создать конфиг",
                    ) { vm.sheet = Sheet.Editor() }
                } else if (shown.isEmpty()) item {
                    Empty(Icons.Rounded.SearchOff, "Ничего не найдено", "Попробуйте другое имя или снимите фильтр.", "Сбросить") {
                        vm.endSearch(); vm.filter = null
                    }
                }
                items(shown, key = { it.id }) { profile ->
                    ProfileCard(profile, data, vm, Modifier.animateItem())
                }
            }
            1 -> {
                if (data.nodes.isEmpty()) item {
                    Empty(Icons.Rounded.Dns, "Ваши серверы", "Установите ядро через SSH или вставьте строку подключения.", "Добавить ноду") {
                        vm.connect()
                    }
                }
                items(data.nodes, key = { it.id }) { node -> ServerCard(node, data, vm, Modifier.animateItem()) }
            }
            2 -> {
                if (data.badges.isEmpty()) item {
                    Empty(Icons.Rounded.Sell, "Бейджи для конфигов", "Создайте «Семью» или «Работу». Один бейдж можно добавить на несколько карточек.", "Создать бейдж") {
                        vm.sheet = Sheet.Tag()
                    }
                } else item { Caption("Нажмите на бейдж, чтобы увидеть его конфиги.") }
                items(data.badges, key = { it.id }) { badge ->
                    Card(onClick = { vm.endSearch(); vm.filter = badge.id; vm.tab = 0 },
                        modifier = Modifier.animateItem().fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill(badge)
                                Caption("Конфигов · ${data.profiles.count { badge.id in it.badges }}")
                            }
                            Actions(badge.name,
                                Action("Изменить", Icons.Rounded.Edit) { vm.sheet = Sheet.Tag(badge.id) },
                                Action("Удалить", Icons.Rounded.DeleteOutline) { vm.sheet = Sheet.RemoveTag(badge.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: Profile, data: Library, vm: NodeFlowModel, modifier: Modifier) {
    val node = data.node(profile.nodeId)
    val status = vm.statuses[node.id]
    val stats = remember(status, profile) { status?.traffic(profile) }
    val error = profile.pending != null || status?.error != null ||
        status?.health?.degraded?.contains(profile.protocol.service) == true
    val colors = MaterialTheme.colorScheme
    Card(onClick = { vm.sheet = Sheet.Detail(profile.id) }, modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileIcon(profile.protocol)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Title(profile.name)
                    Caption("${profile.protocol.title} · ${node.name}")
                }
                Actions(profile.name,
                    Action("Открыть", Icons.AutoMirrored.Rounded.OpenInNew) { vm.sheet = Sheet.Detail(profile.id) },
                    Action("Имя и бейджи", Icons.Rounded.Sell) { vm.sheet = Sheet.Editor(profile.id) },
                    if (profile.pending == null) Action("Отозвать", Icons.Rounded.LinkOff) { vm.sheet = Sheet.Revoke(profile.id) }
                    else Action("Повторить", Icons.Rounded.Refresh) { vm.retry(profile) },
                )
            }
            TagList(data.badges.filter { it.id in profile.badges })
            if (error || (stats != null && (stats.is_online || stats.total > 0))) Row(verticalAlignment = Alignment.CenterVertically) {
                if (error) Caption(when (profile.pending) {
                    Change.ADD -> "Создание не подтверждено"
                    Change.REVOKE -> "Отзыв не подтверждён"
                    else -> if (status?.error != null) "Нода недоступна" else "Ошибка сервиса"
                }, error = true)
                else if (stats != null) {
                    Icon(Icons.Rounded.DataUsage, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Caption(Formatter.formatShortFileSize(LocalContext.current, stats.total))
                    if (stats.is_online) {
                        Spacer(Modifier.weight(1f))
                        Text("В сети", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerCard(node: Node, data: Library, vm: NodeFlowModel, modifier: Modifier) {
    val status = vm.statuses[node.id]
    val health = status?.health
    Card(onClick = { vm.sheet = Sheet.Server(node.id) }, modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(Icons.Rounded.Dns)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Title(node.name)
                    Caption("${node.host}:${node.apiPort}")
                }
                Actions(node.name,
                    Action("Новый конфиг", Icons.Rounded.Add) { vm.sheet = Sheet.Editor(node = node.id) },
                    Action("Настройки", Icons.Rounded.Tune) { vm.sheet = Sheet.Server(node.id) },
                    Action("Обновить ядро", Icons.Rounded.SystemUpdateAlt) { vm.connect(node) },
                    Action("Забыть ноду", Icons.Rounded.DeleteOutline) { vm.sheet = Sheet.Forget(node.id) },
                )
            }
            when {
                status?.error != null -> Caption(status.error, error = true)
                health == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                health.degraded.isNotEmpty() -> Caption("Проверьте ${health.degraded.joinToString()}", error = true)
                else -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(7.dp))
                    Caption("На связи", Modifier.weight(1f))
                    Caption("Конфигов · ${data.profiles.count { it.nodeId == node.id }}")
                }
            }
        }
    }
}
