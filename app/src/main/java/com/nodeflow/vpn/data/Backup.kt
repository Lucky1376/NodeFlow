package com.nodeflow.vpn.data

import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object Backup {
    private val format = "NodeFlow\u0001".toByteArray()
    private const val limit = 8 * 1024 * 1024
    private val json = Json { encodeDefaults = true }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, 600_000, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        try {
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                updateAAD(format)
            }
        } finally {
            key.fill(0)
        }
    }

    fun seal(library: Library, password: CharArray): ByteArray {
        require(password.size >= 8) { "Нужно не менее 8 символов" }
        library.validate()
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        val clear = json.encodeToString(library).toByteArray()
        try {
            require(clear.size + format.size + 44 <= limit) { "Копия больше 8 МБ" }
            return format + salt + iv + cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(clear)
        } finally {
            clear.fill(0)
        }
    }

    fun open(input: InputStream, password: CharArray): Library {
        val buffer = ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val count = input.read(block)
            if (count < 0) break
            require(buffer.size() + count <= limit) { "Копия больше 8 МБ" }
            buffer.write(block, 0, count)
        }
        val bytes = buffer.toByteArray()
        val start = format.size
        require(bytes.size > start + 44 && bytes.copyOf(start).contentEquals(format)) {
            "Выберите файл .nfbackup поддерживаемой версии"
        }
        try {
            val salt = bytes.copyOfRange(start, start + 16)
            val iv = bytes.copyOfRange(start + 16, start + 28)
            val clear = cipher(Cipher.DECRYPT_MODE, password, salt, iv)
                .doFinal(bytes, start + 28, bytes.size - start - 28)
            try {
                val text = clear.decodeToString(throwOnInvalidSequence = true)
                val library = json.decodeFromString<Library>(text)
                // Missing key fields would otherwise be regenerated silently by constructor defaults.
                require(json.encodeToString(library) == text)
                library.validate()
                return library
            } finally {
                clear.fill(0)
            }
        } catch (_: Exception) {
            throw NodeError("Неверный пароль или копия повреждена. Данные не изменены.")
        }
    }

    private fun Library.validate() {
        val badgeIds = badges.map { it.id }.toSet()
        val nodeIds = nodes.map { it.id }.toSet()
        require(badgeIds.size == badges.size && badges.distinctBy { it.name.lowercase() }.size == badges.size)
        require(nodeIds.size == nodes.size && profiles.distinctBy { it.id }.size == profiles.size)
        require(palette.all { it.customColor() } && palette.distinct().size == palette.size)
        require(enrollmentToken == null || enrollmentToken.matches(Regex("[0-9a-f]{64}")))
        for (badge in badges) {
            require(badge.id.matches(Regex("[0-9a-f]{24}")) && badge.color.badgeColor() && badge.name.trim().length in 1..40)
        }
        for (node in nodes) {
            require(node.name.trim().length in 1..253)
            val parsed = parseNode(node.connectionLine(), node.name, node.token)
            require(parsed.host == node.host && parsed.domain == node.domain && parsed.id == node.id)
            require(node.sshKey == null || node.sshKey.matches(Regex("SHA256:[a-zA-Z0-9+/]{43}")))
            require(validDomain(node.tlsDomain) && validAdTag(node.adTag))
            node.pendingMt?.let { require(validDomain(it.domain) && validAdTag(it.adTag)) }
            require(node.revisions.all { (key, value) ->
                Protocol.entries.any { it.service == key } && revision.matches(value)
            })
            listOf(node.wgKey, node.awgKey, node.headerKey).forEach { require(keyValid(it)) }
        }
        for (profile in profiles) {
            require(profile.id.matches(Regex("nf[0-9a-f]{24}")) && profile.name.trim().length in 1..80)
            require(profile.nodeId in nodeIds && badgeIds.containsAll(profile.badges))
            if (profile.protocol.vpn) {
                require(profile.slot in 2..254 && profile.login == null && keyValid(profile.secret))
            } else {
                require(profile.slot == 0 && loginPattern.matches(profile.identity))
                require(profile.secret.matches(Regex("[0-9a-f]{32}")))
            }
        }
        for (group in profiles.groupBy { it.nodeId to it.protocol }.values) {
            require(group.count { it.pending != null } <= 1)
            require(group.distinctBy { if (it.protocol.vpn) it.slot else it.identity.lowercase() }.size == group.size)
            require(group.distinctBy { it.secret }.size == group.size)
        }
    }

    private fun keyValid(value: String) = Base64.getDecoder().decode(value).let { bytes ->
        bytes.size == 32 && bytes.any { it.toInt() != 0 } && Base64.getEncoder().encodeToString(bytes) == value
    }
}

data class Merge(val library: Library, val skipped: Int)

fun Library.merge(incoming: Library): Merge {
    val current = nodes.associateBy { it.id }
    val localProfiles = profiles.map { it.id }.toSet()
    val occupied = profiles.map { it.nodeId }.toSet()
    val conflicts = incoming.profiles.filter { it.id in localProfiles }.map { it.nodeId }.toSet()
    // A manually enrolled, empty record can receive its own keys from a backup.
    val accepted = incoming.nodes.filter { node ->
        val old = current[node.id]
        node.id !in conflicts && (old == null || (node.id !in occupied && old.revisions.isEmpty() &&
            old.token == node.token && incoming.profiles.any { it.nodeId == node.id }))
    }.associateBy { it.id }
    val tags = badges.toMutableList()
    val ids = incoming.badges.associate { badge ->
        val existing = tags.firstOrNull { it.id == badge.id } ?: tags.firstOrNull { it.name.equals(badge.name, true) }
        if (existing == null) tags.add(badge)
        badge.id to (existing ?: badge).id
    }
    val added = incoming.profiles.filter { it.nodeId in accepted }.map { profile ->
        profile.copy(badges = profile.badges.mapTo(mutableSetOf()) { ids.getValue(it) })
    }
    val merged = copy(
        nodes = nodes.map { accepted[it.id] ?: it } + accepted.values.filter { it.id !in current },
        profiles = profiles + added,
        badges = tags,
        palette = (palette + incoming.palette).distinct(),
        enrollmentToken = enrollmentToken ?: incoming.enrollmentToken,
    )
    return Merge(merged, incoming.nodes.size - accepted.size)
}
