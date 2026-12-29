package com.nodeflow.vpn

import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.deploy.coreVersion
import com.nodeflow.vpn.data.deploy.deployCommand
import com.nodeflow.vpn.data.deploy.verifyDeployment
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    private val token = newToken()
    private val pin = "f1".repeat(32)
    private val line = "nodeflow://203.0.113.7|9021|50201|50202|1024|80|$pin|vpn.example.com"
    private val node = parseNode(line, "Нода", token)
    private val library = Library(listOf(node)).saveBadge(null, "Семья", 0)
    private val tag = library.badges.single().id

    @Test fun connectionLineIsStrictAndUsesExternalPorts() {
        listOf("10.2.3.4", "172.16.0.1", "172.31.0.1", "192.168.1.3", "server.local").forEach { assertTrue(localHost(it)) }
        listOf("10.2.3.net", "172.32.0.1", "203.0.113.7", "vpn.example.org", "").forEach { assertFalse(localHost(it)) }
        assertEquals(9021, node.apiPort)
        assertEquals("vpn.example.com", node.endpoint)
        assertEquals("203.0.113.7", parseNode(line.substringBeforeLast('|'), "", token).endpoint)
        listOf(
            line.replace("9021", "0"), line.replace("1024", "70000"), line.replace("80|", "-1|"),
            line.replace(pin, pin.drop(1)), line.replace("203.", "999."), line.replace("203.", "user@"),
            "$line|extra", "$line/abc", "$line\ncommand", "prefix$line",
        ).forEach { bad -> assertThrows(IllegalArgumentException::class.java) { parseNode(bad, "", token) } }
        assertThrows(IllegalArgumentException::class.java) { parseNode(line, "", "bad\ntoken") }
        assertThrows(IllegalArgumentException::class.java) { deployCommand(token, sshHost = "a;echo") }
        assertFalse(deployCommand(token).contains(token))
        assertTrue(deployCommand(token).contains(token.toByteArray().sha256().toHexString()))
        assertTrue(deployCommand(token, node).contains("NODE_FINGERPRINT=$pin"))
    }

    @Test fun updateCanBeVerifiedAgainButRestartAloneIsNotEnough() {
        val saved = node.copy(revisions = mapOf("wireguard" to pin))
        val current = Health("ok", "running", coreVersion, revisions = saved.revisions)
        current.verifyDeployment(saved)
        current.verifyDeployment(saved)
        listOf(
            current.copy(instance_id = "restarted", version = "old"),
            current.copy(degraded = listOf("wireguard")),
            current.copy(revisions = mapOf("wireguard" to "empty")),
        ).forEach { status -> assertThrows(NodeError::class.java) { status.verifyDeployment(saved) } }
    }

    @Test fun badgeEditsNeverChangeWireData() {
        val edited = library.saveBadge(tag, "Родные", 2).saveBadge(null, "Личные", 4)
        assertThrows(IllegalArgumentException::class.java) { edited.saveBadge(null, " родные ", 1) }
        val tags = edited.badges.map { it.id }.toSet()
        val profiles = Protocol.entries.map { edited.create(node.id, it, "Папа", tags).copy(pending = null) }
        val state = edited.copy(profiles = profiles)
        val changed = state.edit(profiles[0].copy(name = "Телефон", badges = setOf(tag)))
            .removeBadge(tag)
        assertEquals(4, changed.profiles.size)
        assertTrue(changed.profiles.first().badges.isEmpty())
        assertEquals(1, changed.profiles.last().badges.size)
        profiles.forEach { profile ->
            val payload = node.payload(profile.protocol, listOf(profile))
            assertEquals(payload, node.payload(profile.protocol, changed.group(node.id, profile.protocol)))
            listOf(tag, "Родные", "Папа", "Личные", "Телефон", token).forEach {
                assertFalse(payload.toString().contains(it))
            }
        }
        assertEquals(changed, Json.decodeFromString<Library>(Json.encodeToString(changed)))
    }

    @Test fun vpnAddressesStayStableAndClientPrivateKeysStayLocal() {
        for (protocol in listOf(Protocol.WG, Protocol.AWG)) {
            val a = library.create(node.id, protocol, "a", emptySet())
            var state = library.copy(profiles = listOf(a))
            assertThrows(IllegalArgumentException::class.java) { state.create(node.id, protocol, "b", emptySet()) }
            state = state.confirmed(a, pin)
            val b = state.create(node.id, protocol, "b", emptySet()).copy(pending = null)
            assertNotEquals(a.address, b.address)
            val revoked = a.copy(pending = Change.REVOKE)
            val after = state.copy(profiles = listOf(revoked, b)).confirmed(revoked, pin)
            assertEquals(b, after.profiles.single())
            assertEquals(a.slot, after.create(node.id, protocol, "c", emptySet()).slot)
            val payload = node.payload(protocol, after.profiles)
            assertFalse(payload.toString().contains(b.secret))
            assertEquals(b.identity, payload.getValue("peers").jsonArray.single().jsonObject["public_key"]?.jsonPrimitive?.content)
            val profile = b.export(node)
            assertTrue(profile.contains("Endpoint = vpn.example.com:${node.port(protocol)}"))
            assertTrue(profile.contains(b.secret))
            assertFalse(profile.contains(node.serverKey(protocol)))
            assertEquals(protocol == Protocol.AWG, profile.contains("HeaderProtectionKey = ${node.headerKey}"))
            assertEquals(protocol == Protocol.AWG, "awg_params" in payload)
            assertTrue(b.filename.substringBeforeLast('.').length <= 15)
        }
    }

    @Test fun proxyExportsAgreeWithSync() {
        val mt = library.create(node.id, Protocol.MT, "Telegram", emptySet()).copy(pending = null)
        val socks = library.create(node.id, Protocol.SOCKS, "Ноутбук", emptySet()).copy(pending = null)
        assertEquals("tg://proxy?server=vpn.example.com&port=80&secret=ee${mt.secret}7777772e676f6f676c652e636f6d", mt.telegram(node))
        val payload = node.payload(Protocol.SOCKS, listOf(socks))
        assertEquals("1080", payload["port"].toString())
        assertEquals(1024, node.socksPort)
        assertTrue(payload.toString().contains(socks.identity) && payload.toString().contains(socks.secret))
        assertThrows(IllegalArgumentException::class.java) { node.payload(Protocol.SOCKS, listOf(mt)) }
    }
}
