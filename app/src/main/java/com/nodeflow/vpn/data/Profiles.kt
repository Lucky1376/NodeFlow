package com.nodeflow.vpn.data

import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private val random = SecureRandom()
internal fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
fun newToken() = randomBytes(32).toHexString()
fun ByteArray.sha256() = MessageDigest.getInstance("SHA-256").digest(this)
private fun ByteArray.base64() = Base64.getEncoder().encodeToString(this)
private fun privateKey() = X25519PrivateKeyParameters(random).encoded.base64()
fun publicKey(key: String) = X25519PrivateKeyParameters(Base64.getDecoder().decode(key), 0)
    .generatePublicKey().encoded.base64()

enum class Protocol(val service: String, val title: String) {
    WG("wireguard", "WireGuard"),
    AWG("amnezia_wg", "AmneziaWG"),
    MT("mtproxy", "MTProxy"),
    SOCKS("socks5", "SOCKS5");

    val vpn get() = this == WG || this == AWG
    val subnet get() = if (this == WG) "10.10.0" else "10.11.0"
}

enum class Change { ADD, REVOKE }

@Serializable
data class Badge(val name: String, val color: Int, val id: String = randomBytes(12).toHexString())

// Keep the original palette indices stable. Custom colors are opaque ARGB values.
internal const val PALETTE_SIZE = 18
fun Int.customColor() = this ushr 24 == 255
fun Int.badgeColor() = this in 0 until PALETTE_SIZE || customColor()

enum class AppTheme { SYSTEM, LIGHT, DARK }

@Serializable
data class Preferences(
    val theme: AppTheme = AppTheme.SYSTEM,
    val dynamic: Boolean = true,
    val haptics: Boolean = true,
)

@Serializable
data class MtChange(val domain: String, val adTag: String)

@Serializable
data class Node(
    val name: String,
    val host: String,
    val apiPort: Int,
    val wgPort: Int,
    val awgPort: Int,
    val socksPort: Int,
    val mtPort: Int,
    val fingerprint: String,
    val token: String,
    val domain: String? = null,
    val sshKey: String? = null,
    val wgKey: String = privateKey(),
    val awgKey: String = privateKey(),
    val headerKey: String = randomBytes(32).base64(),
    val revisions: Map<String, String> = emptyMap(),
    val tlsDomain: String = "www.google.com",
    val adTag: String = "",
    val pendingMt: MtChange? = null,
) {
    val endpoint get() = domain ?: host
    val id get() = fingerprint
    fun revision(protocol: Protocol) = revisions[protocol.service] ?: "empty"

    fun port(protocol: Protocol) = when (protocol) {
        Protocol.WG -> wgPort
        Protocol.AWG -> awgPort
        Protocol.SOCKS -> socksPort
        Protocol.MT -> mtPort
    }

    fun serverKey(protocol: Protocol) = if (protocol == Protocol.WG) wgKey else awgKey

    fun connectionLine() = "nodeflow://$host|$apiPort|$wgPort|$awgPort|$socksPort|$mtPort|$fingerprint" +
        domain?.let { "|$it" }.orEmpty()
}

@Serializable
data class Profile(
    val name: String,
    val nodeId: String,
    val protocol: Protocol,
    val badges: Set<String>,
    val slot: Int,
    val id: String = "nf" + randomBytes(12).toHexString(),
    val secret: String = if (protocol.vpn) privateKey() else randomBytes(16).toHexString(),
    val pending: Change? = Change.ADD,
    val login: String? = null,
) {
    val address get() = "${protocol.subnet}.$slot/32"
    val identity get() = if (protocol.vpn) publicKey(secret) else login ?: id
    val filename get() = "nf-${id.takeLast(10)}.conf"
}

@Serializable
data class Library(
    val nodes: List<Node> = emptyList(),
    val profiles: List<Profile> = emptyList(),
    val badges: List<Badge> = emptyList(),
    val enrollmentToken: String? = null,
    val palette: List<Int> = emptyList(),
    val preferences: Preferences = Preferences(),
) {
    fun node(id: String) = nodes.first { it.id == id }

    fun edit(node: Node) = copy(nodes = nodes.map { if (node.id == it.id) node else it })

    fun preset(color: Int, add: Boolean): Library {
        require(color.customColor())
        return copy(palette = if (add) (palette + color).distinct() else palette - color)
    }

    fun saveBadge(id: String?, name: String, color: Int): Library {
        val label = name.trim()
        require(label.length in 1..40 && color.badgeColor())
        require(badges.none { it.id != id && it.name.equals(label, ignoreCase = true) }) {
            "Такой бейдж уже есть"
        }
        val updated = if (id == null) badges + Badge(label, color)
        else badges.map { if (it.id == id) it.copy(name = label, color = color) else it }
        return copy(badges = updated)
    }

    fun removeBadge(id: String) = copy(
        badges = badges.filterNot { it.id == id },
        profiles = profiles.map { it.copy(badges = it.badges - id) },
    )

    fun group(nodeId: String, protocol: Protocol) =
        profiles.filter { it.nodeId == nodeId && it.protocol == protocol }

    fun edit(profile: Profile) = copy(profiles = profiles.map { if (it.id == profile.id) profile else it })

    fun nextLogin(nodeId: String, protocol: Protocol): String {
        val used = group(nodeId, protocol).map { it.identity.lowercase() }.toSet()
        val prefix = if (protocol == Protocol.SOCKS) "socks" else "mt"
        return (1..used.size + 1).firstNotNullOf { n -> "$prefix$n".takeUnless { it in used } }
    }

    fun create(nodeId: String, protocol: Protocol, name: String, tags: Set<String>, login: String = ""): Profile {
        require(nodes.any { it.id == nodeId } && name.trim().length in 1..80)
        require(tags.all { id -> badges.any { it.id == id } })
        val others = group(nodeId, protocol)
        require(others.none { it.pending != null }) { "Сначала завершите прошлую синхронизацию" }
        val slot = if (protocol.vpn) {
            (2..254).firstOrNull { n -> others.none { it.slot == n } }
                ?: throw IllegalArgumentException("Для этого протокола закончились адреса")
        } else 0
        val user = if (protocol.vpn) null else login.trim().ifEmpty { nextLogin(nodeId, protocol) }.also { user ->
            require(loginPattern.matches(user)) { "Для логина подойдут латинские буквы, цифры, точка, дефис и подчёркивание" }
            require(others.none { it.identity.equals(user, true) }) { "Этот логин уже используется на ноде" }
        }
        return Profile(name.trim(), nodeId, protocol, tags, slot, login = user)
    }

    fun confirmed(profile: Profile, revision: String): Library {
        val node = node(profile.nodeId)
        val revisions = node.revisions + (profile.protocol.service to revision)
        return copy(
            nodes = nodes.map { if (it.id == node.id) it.copy(revisions = revisions) else it },
            profiles = profiles.mapNotNull {
                when {
                    it.id != profile.id -> it
                    it.pending == Change.REVOKE -> null
                    else -> it.copy(pending = null)
                }
            },
        )
    }
}

internal val loginPattern = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}")
fun validAdTag(value: String) = value.isEmpty() || value.matches(Regex("[0-9a-fA-F]{32}"))
private val hostLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
fun validDomain(value: String) = validHost(value) && '.' in value &&
    value.substringAfterLast('.').matches(Regex("[a-zA-Z]{2,63}"))

fun localHost(host: String): Boolean {
    if (!validHost(host)) return false
    if ('.' !in host || host.endsWith(".local", true)) return true
    val parts = host.split('.')
    if (parts.size != 4 || parts.any { it.toIntOrNull() == null }) return false
    return when (parts[0]) {
        "10" -> true
        "172" -> parts[1].toInt() in 16..31
        "192" -> parts[1] == "168"
        "169" -> parts[1] == "254"
        else -> false
    }
}

fun validHost(host: String): Boolean {
    if (host.length !in 1..253) return false
    val parts = host.split('.')
    if (host.all { it in '0'..'9' || it == '.' }) {
        return parts.size == 4 && parts.all {
            it.toIntOrNull() in 0..255 && (it.length == 1 || !it.startsWith('0'))
        }
    }
    return parts.all(hostLabel::matches) && parts.last().any { it.isLetter() }
}

fun parseNode(line: String, name: String, token: String, sshKey: String? = null): Node {
    val value = line.trim()
    require(value.length <= 1024 && value.startsWith("nodeflow://")) { "Вставьте строку nodeflow:// целиком" }
    val parts = value.removePrefix("nodeflow://").split('|')
    require(parts.size in 7..8 && validHost(parts.first())) { "Проверьте адрес ноды" }
    val domain = parts.getOrNull(7)
    require(domain == null || (validHost(domain) && '.' in domain && domain.last().isLetter())) { "Проверьте домен" }
    val ports = parts.subList(1, 6).map {
        require(it.matches(Regex("[1-9][0-9]{0,4}")) && it.toInt() in 1..65535) { "Неверный порт" }
        it.toInt()
    }
    val fingerprint = parts[6].lowercase()
    require(fingerprint.matches(Regex("[a-f0-9]{64}"))) { "Неверный отпечаток TLS" }
    require(token.length in 1..512 && token.all { it in '!'..'~' }) { "Проверьте токен API" }
    return Node(
        name.trim().ifEmpty { domain ?: parts.first() }, parts.first(), ports[0], ports[1], ports[2],
        ports[3], ports[4], fingerprint, token, domain, sshKey,
    )
}
