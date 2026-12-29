package com.nodeflow.vpn.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

class NodeError(message: String) : IOException(message)
class RevisionConflict : IOException()

@Serializable
data class Health(
    val status: String,
    val instance_id: String,
    val version: String,
    val degraded: List<String> = emptyList(),
    val revisions: Map<String, String> = emptyMap(),
    val paused: List<String>? = null,
)

@Serializable
data class Traffic(
    val rx_bytes: Long = 0, val tx_bytes: Long = 0,
    val total_bytes: Long? = null, val is_online: Boolean = false,
) {
    val total get() = total_bytes ?: (rx_bytes + tx_bytes)
}

@Serializable
data class Service(
    val status: String,
    val wg_peers: Map<String, Traffic> = emptyMap(),
    val socks_users: Map<String, Traffic> = emptyMap(),
    val mtproxy_users: Map<String, Traffic> = emptyMap(),
    val active_connections: Int = 0,
) {
    val users get() = wg_peers.ifEmpty { mtproxy_users.ifEmpty { socks_users } }
}

@Serializable
private data class Metrics(val services: Map<String, Service>)

@Serializable
data class Memory(val total_mb: Long, val used_mb: Long, val percent: Float)
@Serializable
data class Disk(val total_gb: Long, val used_gb: Long, val percent: Float)
@Serializable
data class SystemInfo(val uptime_sec: Long, val cpu_load_percent: Float, val memory: Memory, val disk: Disk)
@Serializable
data class Diagnostic(val id: String, val status: String, val detail: String = "", val latency_ms: Long? = null)
@Serializable
private data class Diagnosis(val service: String, val checks: List<Diagnostic>)

data class NodeStatus(
    val health: Health? = null,
    val services: Map<String, Service>? = null,
    val error: String? = null,
    val system: SystemInfo? = null,
) {
    fun traffic(profile: Profile): Traffic? {
        val service = services?.get(profile.protocol.service) ?: return null
        if (profile.pending != null) return null
        // 3proxy starts a counter only after the first connection is logged.
        return service.users[profile.identity] ?: if (profile.protocol == Protocol.SOCKS &&
            service.status == "running") Traffic() else null
    }
}

data class Totals(val received: Long, val sent: Long, val combined: Long, val count: Int) {
    val total get() = received + sent + combined
}

fun Collection<Traffic>.totals() = Totals(sumOf { it.rx_bytes }, sumOf { it.tx_bytes },
    sumOf { it.total_bytes ?: 0L }, size)

internal val networkJson = Json { ignoreUnknownKeys = true }
internal val revision = Regex("empty|[a-f0-9]{64}")

internal fun InputStream.readResponse(): String = bufferedReader().use { reader ->
    val buffer = CharArray(8192)
    buildString {
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            if (length + count > 2_000_000) throw NodeError("Слишком большой ответ сервера")
            append(buffer, 0, count)
        }
    }
}

private class PinnedTrust(private val pin: String) : X509TrustManager {
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        throw CertificateException()
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val cert = chain.firstOrNull() ?: throw CertificateException()
        cert.checkValidity()
        if (cert.encoded.sha256().toHexString() != pin) throw CertificateException("TLS fingerprint")
    }
}

class NodeApi(private val node: Node) {
    private val sockets = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(PinnedTrust(node.fingerprint)), null)
    }.socketFactory

    private fun request(path: String, expected: String? = null, data: String? = null): String {
        val connection = URL("https", node.host, node.apiPort, path).openConnection() as HttpsURLConnection
        try {
            connection.sslSocketFactory = sockets
            // The node issues its own certificate without DNS names. Enrollment binds this exact leaf to this host.
            connection.setHostnameVerifier { host, session ->
                host.equals(node.host, ignoreCase = true) &&
                    session.peerCertificates.first().encoded.sha256().toHexString() == node.fingerprint
            }
            connection.connectTimeout = 8_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer ${node.token}")
            if (expected != null) {
                require(revision.matches(expected))
                val body = data.orEmpty().toByteArray()
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("If-Match", "\"$expected\"")
                connection.outputStream.use { it.write(body) }
            }
            when (val code = connection.responseCode) {
                200 -> Unit
                401, 403 -> throw NodeError("Нода отклонила токен API")
                412 -> throw RevisionConflict()
                409 -> throw NodeError("Настройки интерфейса изменились. Проверьте ноду")
                else -> throw NodeError("Нода вернула ошибку HTTP $code")
            }
            if (expected != null) {
                val tag = connection.getHeaderField("ETag")?.removeSurrounding("\"")
                if (tag == null || !revision.matches(tag) ||
                    (if (data == null) tag != expected else (tag == "empty") != data.isEmpty())) {
                    throw NodeError("Не удалось подтвердить запись на ноде")
                }
                return tag
            }
            return connection.inputStream.readResponse()
        } finally {
            connection.disconnect()
        }
    }

    fun health(): Health {
        val info = networkJson.decodeFromString<Health>(request("/health"))
        if (info.status != "ok" || info.instance_id.isBlank()) throw NodeError("Нода не готова")
        return info
    }

    fun status(): NodeStatus {
        val health = health()
        val metrics = runCatching { networkJson.decodeFromString<Metrics>(request("/api/v1/metrics")) }.getOrNull()
        val info = runCatching { networkJson.decodeFromString<SystemInfo>(request("/api/v1/system/info")) }.getOrNull()
        return NodeStatus(health, metrics?.services, system = info)
    }

    fun diagnose(protocol: Protocol): List<Diagnostic> {
        val result = networkJson.decodeFromString<Diagnosis>(request("/api/v1/diagnose?service=${protocol.service}"))
        if (result.service != protocol.service || result.checks.isEmpty()) throw NodeError("Нет результатов диагностики")
        val external = if (protocol.vpn) {
            Diagnostic("external", "skip", "Туннель использует UDP. Для проверки подключитесь через ${protocol.title}.")
        } else try {
            val start = System.nanoTime()
            Socket().use { it.connect(InetSocketAddress(node.host, node.port(protocol)), 4_000) }
            Diagnostic("external", "ok", "${node.host}:${node.port(protocol)}", (System.nanoTime() - start) / 1_000_000)
        } catch (_: IOException) {
            Diagnostic("external", "fail", "Телефон не смог подключиться к ${node.host}:${node.port(protocol)}")
        }
        return result.checks + external
    }

    fun pause(protocol: Protocol, paused: Boolean) {
        val action = if (paused) "pause" else "resume"
        request("/api/v1/services/$action?name=${protocol.service}", node.revision(protocol))
    }

    fun checkWrite(protocol: Protocol, retry: Boolean) {
        val current = health().revisions[protocol.service]
        if (current == null || !revision.matches(current)) {
            throw NodeError("Обновите ядро ноды для безопасной синхронизации")
        }
        if (!retry && current != node.revision(protocol)) throw RevisionConflict()
    }

    fun sync(library: Library, profile: Profile): String {
        val protocol = profile.protocol
        val expected = node.revision(protocol)
        val group = library.group(node.id, protocol).filterNot { it.pending == Change.REVOKE }
        if (group.isEmpty()) return request("/api/v1/services/disable?name=${protocol.service}", expected, "")
        val route = if (protocol.vpn) "wireguard" else protocol.service
        return request("/api/v1/$route/sync", expected, node.payload(protocol, group).toString())
    }
}
