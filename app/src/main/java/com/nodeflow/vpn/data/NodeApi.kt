package com.nodeflow.vpn.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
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
)

@Serializable
data class Traffic(val rx_bytes: Long = 0, val tx_bytes: Long = 0, val total_bytes: Long? = null, val is_online: Boolean = false) {
    val total get() = total_bytes ?: (rx_bytes + tx_bytes)
}

@Serializable
data class Service(
    val status: String,
    val wg_peers: Map<String, Traffic> = emptyMap(),
    val socks_users: Map<String, Traffic> = emptyMap(),
    val mtproxy_users: Map<String, Traffic> = emptyMap(),
)

@Serializable
private data class Metrics(val services: Map<String, Service>)

data class NodeStatus(
    val health: Health? = null,
    val services: Map<String, Service>? = null,
    val error: String? = null,
) {
    fun traffic(profile: Profile): Traffic? = services?.get(profile.protocol.service)?.run {
        when (profile.protocol) {
            Protocol.MT -> mtproxy_users[profile.id]
            Protocol.SOCKS -> socks_users[profile.id]
            else -> wg_peers[profile.identity]
        }
    }
}

private val json = Json { ignoreUnknownKeys = true }
private val revision = Regex("empty|[a-f0-9]{64}")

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

    private fun request(path: String, expected: String? = null, data: String = ""): String {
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
                val body = data.toByteArray()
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
                if (tag == null || !revision.matches(tag) || (tag == "empty") != data.isEmpty()) {
                    throw NodeError("Не удалось подтвердить запись на ноде")
                }
                return tag
            }
            return connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        if (length + count > 2_000_000) throw NodeError("Слишком большой ответ ноды")
                        append(buffer, 0, count)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    fun health(): Health {
        val info = json.decodeFromString<Health>(request("/health"))
        if (info.status != "ok" || info.instance_id.isBlank()) throw NodeError("Нода не готова")
        return info
    }

    fun status(): NodeStatus {
        val health = health()
        val metrics = runCatching { json.decodeFromString<Metrics>(request("/api/v1/metrics")) }.getOrNull()
        return NodeStatus(health, metrics?.services)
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
        if (group.isEmpty()) return request("/api/v1/services/disable?name=${protocol.service}", expected)
        val route = if (protocol.vpn) "wireguard" else protocol.service
        return request("/api/v1/$route/sync", expected, node.payload(protocol, group).toString())
    }
}
