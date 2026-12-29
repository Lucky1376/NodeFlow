package com.nodeflow.vpn

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.nodeflow.vpn.data.*
import com.nodeflow.vpn.data.deploy.*
import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    private val source = parseNode("nodeflow://203.0.113.7|9090|51820|51821|1080|443|${"aa".repeat(32)}|node.example.com",
        "Дом", newToken())
    private val target = source.copy(host = "203.0.113.8", fingerprint = "bb".repeat(32), token = newToken())
    private val state = Library(listOf(source)).saveBadge(null, "Семья", 1)
    private val active = Protocol.entries.fold(state) { library, protocol ->
        val profile = library.create(source.id, protocol, protocol.title, setOf(state.badges.single().id))
        library.copy(profiles = library.profiles + profile).confirmed(profile, "ab".repeat(32))
    }

    @Test fun exportedCodesRoundTripInAReader() {
        for (profile in active.profiles) {
            if (profile.protocol == Protocol.SOCKS) {
                assertThrows(IllegalArgumentException::class.java) { profile.qrText(source) }
                continue
            }
            val text = profile.qrText(source)
            val matrix = qrMatrix(text)
            val width = matrix.width * 6
            val pixels = IntArray(width * width) { if (matrix[it % width / 6, it / width / 6]) 0 else 0xffffff }
            val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, width, pixels))))
            assertEquals(if (profile.protocol.vpn) profile.export(source) else
                "https://t.me/proxy?server=node.example.com&port=443&secret=${profile.mtSecret(source)}", decoded.text)
        }
    }

    @Test fun simpleAndLegacyLoginsKeepDistinctTraffic() {
        val mt = active.group(source.id, Protocol.MT).single()
        val socks = active.group(source.id, Protocol.SOCKS).single()
        assertEquals("mt1", mt.identity)
        assertEquals("socks1", socks.identity)
        val old = socks.copy(login = null)
        assertTrue(source.payload(Protocol.SOCKS, listOf(old)).toString().contains(old.id))
        assertEquals("mt2", active.nextLogin(source.id, Protocol.MT))
        assertEquals("home", active.create(source.id, Protocol.MT, "Дом", emptySet(), "home").identity)
        listOf("MT1", "!!!", "с пробелом", ".name").forEach {
            assertThrows(IllegalArgumentException::class.java) { active.create(source.id, Protocol.MT, "Дом", emptySet(), it) }
        }
        val stats = NodeStatus(services = mapOf(
            "socks5" to Service("running", socks_users = mapOf("socks1" to Traffic(100, 4), old.id to Traffic(29, 0))),
            "mtproxy" to Service("running", mtproxy_users = mapOf("mt1" to Traffic(total_bytes = 999))),
        ))
        assertEquals(29L, stats.traffic(old)?.total)
        assertEquals(Totals(100, 4, 999, 2), active.profiles.mapNotNull(stats::traffic).totals())
        assertNull(stats.traffic(socks.copy(pending = Change.REVOKE)))
        val configured = source.copy(tlsDomain = "www.example.com", adTag = "fc".repeat(16))
        val payload = configured.payload(Protocol.MT, listOf(mt)).toString()
        assertTrue(payload.contains(configured.tlsDomain) && payload.contains(configured.adTag))
        assertTrue(mt.telegram(configured).endsWith(configured.tlsDomain.toByteArray().toHexString()))
    }

    @Test fun savedSecretsAndPendingChangesSurviveEncryptedBackup() {
        val password = "Длинный пароль 123".toCharArray()
        val data = active.copy(enrollmentToken = newToken()).edit(active.profiles.first().copy(pending = Change.REVOKE))
        val bytes = Backup.seal(data, password)
        assertFalse(bytes.decodeToString().contains(source.token))
        assertEquals(data, Backup.open(bytes.inputStream(), password))
        assertThrows(NodeError::class.java) { Backup.open(bytes.inputStream(), "not the same".toCharArray()) }
        bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
        assertThrows(NodeError::class.java) { Backup.open(bytes.inputStream(), password) }
        assertThrows(IllegalArgumentException::class.java) { Backup.seal(active, "bad".toCharArray()) }
        assertThrows(IllegalArgumentException::class.java) { Backup.open(byteArrayOf(1, 2).inputStream(), password) }
    }

    @Test fun mergingRemapsTagsAndPreservesCurrentNodesAndKeys() {
        val different = Library(listOf(target)).saveBadge(null, "СЕМЬЯ", 3)
        val first = different.merge(active)
        assertEquals(2, first.library.nodes.size)
        assertEquals(different.badges, first.library.badges)
        assertTrue(first.library.profiles.all { it.badges == setOf(different.badges.single().id) })
        assertEquals(0, first.skipped)
        val duplicate = first.library.merge(active)
        assertEquals(1, duplicate.skipped)
        assertEquals(first.library, duplicate.library)
        val tokenOnly = Library(listOf(parseNode(source.connectionLine(), "", source.token)))
        assertEquals(active, tokenOnly.merge(active).library)
        assertEquals(active, active.merge(tokenOnly).library)
        val collisions = active.copy(nodes = listOf(target), profiles = active.profiles.map { it.copy(nodeId = target.id) })
        assertEquals(active, active.merge(collisions).library)
    }

    @Test fun deploymentIsPinnedAndPortsNeverReachTheShellUnvalidated() {
        val ports = InstallPorts(30001, 30002, 30003, 30004, 30005)
        val command = deployCommand(source.token, ports = ports, domain = "vpn.example.org")
        assertTrue(command.contains("NODE_DOMAIN=vpn.example.org NODE_STRICT_PORTS=1 API_PORT=30001 WG_PORT=30002 AWG_PORT=30003 SOCKS_PORT=30004 MTPROXY_PORT=30005"))
        assertFalse(command.contains(source.token))
        assertFalse(deployCommand(source.token, source).contains("API_PORT"))
        listOf(-1, 0, 65536, 2).forEach {
            assertThrows(IllegalArgumentException::class.java) { InstallPorts(it, 2, 3, 4, 5) }
        }
        assertThrows(IllegalArgumentException::class.java) { deployCommand(source.token, domain = "foo.com;echo") }
        val health = Health("ok", "run", "0.0.0-c9c1cc7")
        assertTrue(health.updateAvailable)
        assertFalse(health.copy(version = coreVersion).updateAvailable)
        assertFalse(health.copy(version = "3.0.0").updateAvailable)
        assertFalse(health.copy(version = "1.1.0", paused = emptyList()).updateAvailable)
    }

    @Test fun movingKeepsSecretsOnlyForAnEmptyOrMatchingDestination() {
        val current = active.node(source.id)
        val from = Health("ok", "old", coreVersion, revisions = current.revisions, paused = listOf("wireguard"))
        val to = from.copy(instance_id = "new", revisions = current.revisions.mapValues { "empty" }, paused = emptyList())
        val next = active.prepareMove(current, target, from, to)
        assertEquals(active.badges, next.badges)
        assertEquals(target.token, next.nodes.single().token)
        assertEquals(active.profiles.map { it.id }, next.profiles.map { it.id })
        for (profile in next.profiles.filter { it.protocol.vpn }) {
            val old = active.profiles.first { it.id == profile.id }
            assertEquals(old.export(current), profile.export(next.node(target.id)))
        }
        assertEquals(next, active.prepareMove(current, target, from, from))
        assertThrows(IllegalArgumentException::class.java) {
            active.prepareMove(current, target, from, to.copy(revisions = to.revisions + ("mtproxy" to "ef".repeat(32))))
        }
        assertThrows(RevisionConflict::class.java) { active.prepareMove(current, target, to, to) }
        assertThrows(IllegalArgumentException::class.java) { active.prepareMove(current, target.copy(domain = null), from, to) }
    }
}
