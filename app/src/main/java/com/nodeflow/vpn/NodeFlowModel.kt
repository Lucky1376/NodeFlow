package com.nodeflow.vpn

import android.app.Application
import android.net.Uri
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
    data class Editor(val id: String? = null, val node: String? = null, val protocol: Protocol = Protocol.WG) : Sheet
    data class Detail(val id: String) : Sheet
    data class Qr(val id: String) : Sheet
    data class Connect(val update: String? = null, val move: String? = null) : Sheet
    data class Server(val id: String) : Sheet
    data class Dashboard(val id: String) : Sheet
    data class Service(val id: String, val protocol: Protocol) : Sheet
    data class Access(val id: String) : Sheet
    data object Backups : Sheet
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
    var preview by mutableStateOf<Library?>(null)
        private set
    internal var checkingUpdate by mutableStateOf(false)
        private set
    internal var updateResult by mutableStateOf<String?>(null)
        private set
    internal var release by mutableStateOf<Release?>(null)
        private set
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

    fun cancelPreview() { preview = null }

    fun backup(uri: Uri, password: CharArray, importing: Boolean) =
        runAction(if (importing) "Открываю копию" else "Шифрую копию") {
            val resolver = getApplication<Application>().contentResolver
            val current = library
            try {
                val result = withContext(Dispatchers.IO) {
                    if (importing) {
                        checkNotNull(resolver.openInputStream(uri)).use { Backup.open(it, password) }
                    } else {
                        val bytes = Backup.seal(current, password)
                        checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        null
                    }
                }
                if (result != null) preview = result else {
                    sheet = null
                    notice = "Зашифрованная копия сохранена"
                }
            } catch (e: NodeError) {
                throw e
            } catch (_: IOException) {
                throw NodeError("Нет доступа к файлу. Проверьте папку и свободное место.")
            } finally {
                password.fill('\u0000')
            }
        }

    fun restore(replace: Boolean) = runAction("Восстанавливаю данные") {
        val restored = checkNotNull(preview)
        val next = if (replace) restored else library.merge(restored).library
        save(next)
        ProfileDocuments.clear(getApplication())
        checks.values.forEach { it.cancel() }
        checks.clear()
        statuses.clear()
        preview = null
        sheet = null
        filter = null
        endSearch()
        tab = 1
        notice = "Копия восстановлена. Нод · ${next.nodes.size}, конфигов · ${next.profiles.size}"
        refresh()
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

    fun preset(color: Int, add: Boolean) = runAction("Сохраняю палитру") {
        save(library.preset(color, add))
    }

    fun preferences(next: Preferences) = runAction("Сохраняю настройки") {
        save(library.copy(preferences = next))
    }

    fun checkUpdates() {
        if (checkingUpdate) return
        checkingUpdate = true
        updateResult = null
        release = null
        viewModelScope.launch {
            try {
                val latest = withContext(Dispatchers.IO) { checkRelease(BuildConfig.VERSION_NAME) }
                updateResult = when {
                    latest == null -> "В GitHub пока нет опубликованных версий клиента"
                    !latest.newerThan(BuildConfig.VERSION_NAME) -> "Установлена актуальная версия"
                    else -> {
                        release = latest
                        "Доступна версия ${latest.tag_name}" + if (latest.hasApk) "" else " · APK пока не опубликован"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateResult = (e as? NodeError)?.message ?: "Не удалось связаться с GitHub. Проверьте подключение и повторите."
            } finally {
                checkingUpdate = false
            }
        }
    }

    fun removeBadge(id: String) = runAction("Удаляю бейдж") {
        save(library.removeBadge(id))
        if (filter == id) filter = null
        sheet = null
    }

    fun rename(node: Node, name: String) = runAction("Сохраняю ноду") {
        require(name.trim().length in 1..80)
        save(library.edit(node.copy(name = name.trim())))
        sheet = null
    }

    fun forget(node: Node) = runAction("Удаляю ноду") {
        require(library.profiles.none { it.nodeId == node.id }) { "Сначала отзовите конфиги этой ноды" }
        save(library.copy(nodes = library.nodes - node))
        checks.remove(node.id)?.cancel()
        statuses.remove(node.id)
        sheet = null
    }

    fun connect(update: Node? = null, move: Node? = null) = runAction("Готовлю подключение") {
        if (update == null && library.enrollmentToken == null) save(library.copy(enrollmentToken = newToken()))
        hostKey = null
        sheet = Sheet.Connect(update?.id, move?.id)
    }

    private suspend fun register(node: Node, enrolled: Boolean, move: Node?) {
        require(library.nodes.none { it.id == node.id }) { "Эта нода уже добавлена" }
        if (move != null) {
            val current = library
            val next = withContext(Dispatchers.IO) { current.moveNode(move, node) }
            save(next)
            ProfileDocuments.clear(getApplication())
            checks.remove(move.id)?.cancel()
            statuses.remove(move.id)
            refresh(next.node(node.id))
            sheet = Sheet.Dashboard(node.id)
            notice = if (move.domain != null) "Конфиги перенесены. Направьте домен на новый адрес." else
                "Конфиги перенесены. Отправьте новые адреса клиентам."
            return
        }
        val health = withContext(Dispatchers.IO) { NodeApi(node).health() }
        save(library.copy(nodes = library.nodes + node, enrollmentToken = if (enrolled) null else library.enrollmentToken))
        statuses[node.id] = NodeStatus(health)
        sheet = null
        tab = 1
        notice = "Нода добавлена"
        refresh(node)
    }

    fun addNode(line: String, name: String, token: String?, move: Node? = null) =
        runAction(if (move == null) "Проверяю соединение" else "Переношу конфиги") {
        val secret = token ?: checkNotNull(library.enrollmentToken)
        register(parseNode(line, name, secret), enrolled = token == null, move = move)
    }

    fun deploy(
        name: String, target: SshTarget, update: Node?, trusted: String? = null,
        ports: InstallPorts? = null, domain: String? = null, move: Node? = null,
    ) =
        runAction(if (trusted == null && update?.sshKey == null) "Проверяю ключ SSH" else "Устанавливаю ядро. Сборка может занять несколько минут") {
            val token = update?.token ?: checkNotNull(library.enrollmentToken)
            val result = withContext(Dispatchers.IO) {
                install(target, update?.sshKey ?: trusted, deployCommand(token, update, target.host, ports, domain))
            }
            val node = parseNode(result.line, name, token, result.key)
            if (update == null) {
                require(ports == null || ports.matches(node)) { "Порты установленной ноды отличаются от выбранных" }
                require(domain == null || node.domain == domain) { "Домен установленной ноды отличается от выбранного" }
                register(node, enrolled = true, move = move)
            } else {
                if (node.id != update.id) throw NodeError("Отпечаток ноды изменился. Настройки не сохранены.")
                save(library.edit(update.copy(sshKey = result.key)))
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

    fun setPaused(node: Node, protocol: Protocol, paused: Boolean) =
        runAction(if (paused) "Выключаю сервис" else "Включаю сервис") {
            try {
                withContext(Dispatchers.IO) { NodeApi(node).pause(protocol, paused) }
            } finally {
                refresh(node)
            }
        }

    fun configureMt(node: Node, domain: String, tag: String) = runAction("Сохраняю MTProxy") {
        require(validDomain(domain) && validAdTag(tag)) { "Проверьте домен и рекламную метку" }
        val group = library.group(node.id, Protocol.MT)
        require(group.none { it.pending != null }) { "Сначала завершите синхронизацию" }
        val change = MtChange(domain, tag)
        require(node.pendingMt == null || node.pendingMt == change)
        val candidate = node.copy(tlsDomain = domain, adTag = tag, pendingMt = null)
        val api = NodeApi(candidate)
        withContext(Dispatchers.IO) { api.checkWrite(Protocol.MT, retry = node.pendingMt != null) }
        val current = library
        val updated = if (group.isEmpty()) {
            candidate
        } else {
            if (node.pendingMt == null) save(current.edit(node.copy(pendingMt = change)))
            val rev = try {
                withContext(Dispatchers.IO) { api.sync(current, group.first()) }
            } catch (e: RevisionConflict) {
                save(current.edit(node.copy(pendingMt = null)))
                throw e
            }
            candidate.copy(revisions = node.revisions + (Protocol.MT.service to rev))
        }
        save(library.edit(updated))
        refresh(updated)
        notice = "Настройки MTProxy сохранены"
    }

    fun saveProfile(id: String?, nodeId: String, protocol: Protocol, name: String, badges: Set<String>, login: String = "") =
        runAction(if (id == null) "Создаю конфиг" else "Сохраняю конфиг") {
            require(name.trim().length in 1..80)
            if (id == null) {
                val profile = library.create(nodeId, protocol, name, badges, login)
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
        require(profile.protocol != Protocol.MT || node.pendingMt == null) {
            "Сначала повторите сохранение настроек MTProxy на ноде"
        }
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
            if (profile.pending == Change.REVOKE) ProfileDocuments.clear(getApplication())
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
