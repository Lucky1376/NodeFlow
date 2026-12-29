package com.nodeflow.vpn.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private val headers = listOf("5-100", "101-200", "201-300", "301-400")
private const val padding = "0-64"

fun Node.payload(protocol: Protocol, group: List<Profile>) = buildJsonObject {
    require(group.isNotEmpty() && group.all { it.protocol == protocol && it.nodeId == id && it.pending != Change.REVOKE })
    if (protocol.vpn) {
        val awg = protocol == Protocol.AWG
        put("service", protocol.service)
        put("interface", if (awg) "awg0" else "wg0")
        put("address", "${protocol.subnet}.1/24")
        put("listen_port", if (awg) 51821 else 51820)
        put("private_key", serverKey(protocol))
        if (awg) putJsonObject("awg_params") {
            headers.forEachIndexed { index, range ->
                put("s${index + 1}", 12)
                put("h${index + 1}", range)
            }
            put("header_protection_key", headerKey)
            put("random_trailers", true)
            put("disable_cookies", false)
            put("content_padding", padding)
        }
        putJsonArray("peers") {
            group.forEach { profile ->
                add(buildJsonObject {
                    put("public_key", profile.identity)
                    put("allowed_ips", profile.address)
                })
            }
        }
    } else {
        val socks = protocol == Protocol.SOCKS
        put("port", if (socks) 1080 else 443)
        if (!socks) {
            put("tls_domain", tlsDomain)
            if (adTag.isNotEmpty()) put("ad_tag", adTag)
        }
        putJsonArray("users") {
            group.forEach { profile ->
                add(buildJsonObject {
                    put(if (socks) "username" else "id", profile.identity)
                    put(if (socks) "password" else "secret", profile.secret)
                })
            }
        }
    }
}

fun Profile.export(node: Node) = buildString {
    require(node.id == nodeId && protocol.vpn && pending == null)
    appendLine("[Interface]")
    appendLine("PrivateKey = $secret")
    appendLine("Address = $address")
    appendLine("DNS = 1.1.1.1, 1.0.0.1")
    if (protocol == Protocol.AWG) {
        appendLine("MTU = 1280")
        headers.forEachIndexed { index, range ->
            appendLine("S${index + 1} = 12")
            appendLine("H${index + 1} = $range")
        }
        appendLine("HeaderProtectionKey = ${node.headerKey}")
        appendLine("RandomTrailers = on")
        appendLine("ContentPaddingAddition = $padding")
    }
    appendLine()
    appendLine("[Peer]")
    appendLine("PublicKey = ${publicKey(node.serverKey(protocol))}")
    appendLine("AllowedIPs = 0.0.0.0/0")
    appendLine("Endpoint = ${node.endpoint}:${node.port(protocol)}")
    appendLine("PersistentKeepalive = 25")
}

fun Profile.mtSecret(node: Node): String {
    require(node.id == nodeId && protocol == Protocol.MT && pending == null)
    return "ee$secret${node.tlsDomain.toByteArray().toHexString()}"
}

fun Profile.telegram(node: Node) = "tg://proxy?server=${node.endpoint}&port=${node.mtPort}&secret=${mtSecret(node)}"

fun Profile.qrText(node: Node) = if (protocol == Protocol.MT) {
    telegram(node).replaceFirst("tg://", "https://t.me/")
} else export(node)
