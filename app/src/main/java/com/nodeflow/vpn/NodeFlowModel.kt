package com.nodeflow.vpn

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.deploy.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

sealed interface Sheet {
    data class Tag(val id: String? = null) : Sheet
    data class Editor(val id: String? = null, val node: String? = null) : Sheet
    data class Detail(val id: String) : Sheet
    data class Connect(val update: String? = null) : Sheet
    data class Server(val id: String) : Sheet
    data class RemoveTag(val id: String) : Sheet
    data class Revoke(val id: String) : Sheet
    data class Forget(val id: String) : Sheet
}

private fun Exception.description() = when (this) {
    is RevisionConflict -> "Список на ноде отличается от сохранённого. Чужие конфиги не изменены. Продолжите с телефона, на котором они созданы."
    is NodeError -> message!!
    is SSLException -> "Не удалось установить защищённое соединение. Проверьте доступность ноды, отпечаток TLS и время на телефоне."
    is SocketTimeoutException -> "Нода долго не отвечает. Проверьте адрес и порт."
    is IOException -> "Нет связи с нодой. Проверьте адрес, порт и подключение."
    is SerializationException -> "Не удалось прочитать ответ ноды"
    is IllegalArgumentException -> message?.takeIf { it.firstOrNull()?.isLetter() == true && it.first().code > 127 }
        ?: "Проверьте введённые данные"
    else -> "Не удалось выполнить действие. Повторите попытку."
}

class NodeFlowModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    private val checks = mutableMapOf<String, Job>()
    val statuses = mutableStateMapOf<String, NodeStatus>()
    var data by mutableStateOf<Library?>(null)
        private set
    var sheet by mutableStateOf<Sheet?>(null)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
    var hostKey by mutableStateOf<String?>(null)
    var tab by mutableIntStateOf(0)
    var filter by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    private val library get() = checkNotNull(data)

    init { load() }

    fun endSearch() {
        query = ""
        searching = false
    }

    fun load() = viewModelScope.launch {
        error = null
        try {
            data = withContext(Dispatchers.IO) { store.read() }
            refresh()
        } catch (_: Exception) {
            error = "Не удалось открыть хранилище. Данные не перезаписаны."
        }
    }

    private fun runAction(label: String, action: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ConfirmHost) {
                hostKey = e.fingerprint
            } catch (e: Exception) {
                error = e.description()
            } finally {
                busy = null
            }
        }
    }

    private suspend fun save(next: Library) {
        try {
            withContext(Dispatchers.IO) { store.write(next) }
        } catch (_: Exception) {
            throw NodeError("Телефон не сохранил изменения. Проверьте свободное место и повторите.")
        }
        data = next
    }

    fun refresh(only: Node? = null) {
        (only?.let(::listOf) ?: library.nodes).forEach { node ->
            checks[node.id]?.cancel()
            statuses[node.id] = NodeStatus()
            checks[node.id] = viewModelScope.launch {
                val status = try {
                    withContext(Dispatchers.IO) { NodeApi(node).status() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    NodeStatus(error = e.description())
                }
                statuses[node.id] = status
            }
        }
    }

    fun saveBadge(id: String?, name: String, color: Int) = runAction("Сохраняю бейдж") {
        save(library.saveBadge(id, name, color))
        sheet = null
    }

    fun removeBadge(id: String) = runAction("Удаляю бейдж") {
        save(library.removeBadge(id))
        if (filter == id) filter = null
        sheet = null
    }

    fun rename(node: Node, name: String) = runAction("Сохраняю ноду") {
        require(name.trim().length in 1..80)
        save(library.copy(nodes = library.nodes.map { if (node.id == it.id) it.copy(name = name.trim()) else it }))
        sheet = null
    }

    fun forget(node: Node) = runAction("Удаляю ноду") {
        require(library.profiles.none { it.nodeId == node.id }) { "Сначала отзовите конфиги этой ноды" }
        save(library.copy(nodes = library.nodes - node))
        checks.remove(node.id)?.cancel()
        statuses.remove(node.id)
        sheet = null
    }

    fun connect(update: Node? = null) = runAction("Готовлю подключение") {
        if (update == null && library.enrollmentToken == null) save(library.copy(enrollmentToken = newToken()))
        hostKey = null
        sheet = Sheet.Connect(update?.id)
    }

    private suspend fun register(node: Node, enrolled: Boolean) {
        require(library.nodes.none { it.id == node.id }) { "Эта нода уже добавлена" }
        val health = withContext(Dispatchers.IO) { NodeApi(node).health() }
        save(library.copy(nodes = library.nodes + node, enrollmentToken = if (enrolled) null else library.enrollmentToken))
        statuses[node.id] = NodeStatus(health)
        sheet = null
        tab = 1
        notice = "Нода добавлена"
        refresh(node)
    }

    fun addNode(line: String, name: String, token: String?) = runAction("Проверяю соединение") {
        val secret = token ?: checkNotNull(library.enrollmentToken)
        register(parseNode(line, name, secret), enrolled = token == null)
    }

    fun deploy(name: String, target: SshTarget, update: Node?, trusted: String? = null) =
        runAction(if (trusted == null && update?.sshKey == null) "Проверяю ключ SSH" else "Устанавливаю ядро. Сборка может занять несколько минут") {
            val token = update?.token ?: checkNotNull(library.enrollmentToken)
            val result = withContext(Dispatchers.IO) {
                install(target, update?.sshKey ?: trusted, deployCommand(token, update, target.host))
            }
            val node = parseNode(result.line, name, token, result.key)
            if (update == null) {
                register(node, enrolled = true)
            } else {
                if (node.id != update.id) throw NodeError("Отпечаток ноды изменился. Настройки не сохранены.")
                save(library.copy(nodes = library.nodes.map { if (it.id == update.id) it.copy(sshKey = result.key) else it }))
                checkUpdate(library.node(node.id))
            }
        }

    fun verifyUpdate(node: Node) = runAction("Проверяю обновление") { checkUpdate(node) }

    private suspend fun checkUpdate(node: Node) {
        val status = withContext(Dispatchers.IO) { NodeApi(node).status() }
        checks.remove(node.id)?.cancel()
        statuses[node.id] = status
        checkNotNull(status.health).verifyDeployment(node)
        sheet = null
        notice = "На ноде установлено ядро $coreVersion"
    }

    fun saveProfile(id: String?, nodeId: String, protocol: Protocol, name: String, badges: Set<String>) =
        runAction(if (id == null) "Создаю конфиг" else "Сохраняю конфиг") {
            require(name.trim().length in 1..80)
            if (id == null) {
                val profile = library.create(nodeId, protocol, name, badges)
                sync(profile)
                tab = 0
                filter = null
                endSearch()
                sheet = Sheet.Detail(profile.id)
            } else {
                val profile = library.profiles.first { it.id == id }
                save(library.edit(profile.copy(name = name.trim(), badges = badges)))
                sheet = null
            }
        }

    fun revoke(profile: Profile) = runAction("Отзываю конфиг") {
        require(library.group(profile.nodeId, profile.protocol).none { it.pending != null }) {
            "Сначала завершите прошлую синхронизацию"
        }
        sync(profile.copy(pending = Change.REVOKE))
        if (library.profiles.isEmpty()) {
            endSearch()
            filter = null
        }
        notice = "Доступ отозван"
    }

    fun retry(profile: Profile) = runAction("Синхронизирую") {
        sync(profile, retry = true)
        if (profile.pending == Change.ADD) sheet = Sheet.Detail(profile.id)
    }

    private suspend fun sync(profile: Profile, retry: Boolean = false) {
        val node = library.node(profile.nodeId)
        val api = NodeApi(node)
        withContext(Dispatchers.IO) { api.checkWrite(profile.protocol, retry) }
        // Keep the key and exact intended change across process death or a lost HTTP response.
        if (!retry) {
            save(if (profile.pending == Change.ADD) library.copy(profiles = library.profiles + profile)
                else library.edit(profile))
        }
        sheet = null
        val snapshot = library
        try {
            val revision = withContext(Dispatchers.IO) { api.sync(snapshot, profile) }
            save(library.confirmed(profile, revision))
        } catch (e: RevisionConflict) {
            if (!retry) {
                save(if (profile.pending == Change.ADD) library.copy(profiles = library.profiles - profile)
                    else library.edit(profile.copy(pending = null)))
            }
            throw e
        } finally {
            refresh(library.node(node.id))
        }
    }
}
