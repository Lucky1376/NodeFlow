package com.nodeflow.vpn.data.deploy

import com.nodeflow.vpn.data.Health
import com.nodeflow.vpn.data.Node
import com.nodeflow.vpn.data.NodeError
import com.nodeflow.vpn.data.sha256
import com.nodeflow.vpn.data.validDomain
import com.nodeflow.vpn.data.validHost

private const val CORE = "726eaaa97124a3d5175134f92b9408dafecfa833"
private const val ARCHIVE = "8e04edffbdb216265d7b98b24bfafe089f2ef05a5ac8e15f5aa1404e9011e5a4"
val coreVersion = "0.0.0-${CORE.take(7)}"

val Health.updateAvailable get() = version == "0.0.0-c9c1cc7" ||
    (paused == null && version in setOf("1.0.0", "dev", "0.0.0"))

data class InstallPorts(val api: Int, val wg: Int, val awg: Int, val socks: Int, val mt: Int) {
    init {
        val values = listOf(api, wg, awg, socks, mt)
        require(values.all { it in 1..65535 }) { "Укажите порты от 1 до 65535" }
        require(values.distinct().size == values.size) { "Каждому сервису нужен отдельный порт" }
    }

    fun matches(node: Node) = node.apiPort == api && node.wgPort == wg && node.awgPort == awg &&
        node.socksPort == socks && node.mtPort == mt
}

fun Node.installPorts() = InstallPorts(apiPort, wgPort, awgPort, socksPort, mtPort)

internal fun Health.verifyDeployment(node: Node) {
    if (version != coreVersion) throw NodeError("Ожидается ядро $coreVersion. Проверьте результат команды на сервере.")
    if (degraded.isNotEmpty() || node.revisions.any { (key, rev) -> revisions[key] != rev }) {
        throw NodeError("Проверьте сервисы и конфигурацию ноды после обновления")
    }
}

fun deployCommand(
    token: String, update: Node? = null, sshHost: String? = null,
    ports: InstallPorts? = null, domain: String? = null,
): String {
    val host = update?.host ?: sshHost
    require(host == null || validHost(host))
    require(domain == null || validDomain(domain))
    require(update == null || (ports == null && domain == null))
    val digest = token.toByteArray().sha256().toHexString()
    val script = if (update == null) "install" else "update"
    return buildString {
        append("bash -c 'set -eu; d=\$(mktemp -d /tmp/nodeflow.XXXXXXXXXX); ")
        append("trap \"rm -rf -- \$d\" EXIT; cd \"\$d\"; ")
        append("curl -fsS --retry 2 https://codeload.github.com/Lucky1376/nodeflow-core/tar.gz/$CORE -o src.tgz; ")
        append("echo \"$ARCHIVE  src.tgz\" | sha256sum -c -; ")
        append("tar -xzf src.tgz --strip-components=1; ")
        if (host != null) append("NODE_HOST=$host ")
        if (domain != null) append("NODE_DOMAIN=$domain ")
        if (ports != null) with(ports) {
            append("NODE_STRICT_PORTS=1 API_PORT=$api WG_PORT=$wg AWG_PORT=$awg ")
            append("SOCKS_PORT=$socks MTPROXY_PORT=$mt ")
        }
        if (update != null) {
            require(update.fingerprint.matches(Regex("[0-9a-f]{64}")))
            append("NODE_FINGERPRINT=${update.fingerprint} ")
        }
        append("AGENT_VERSION=$coreVersion AGENT_TOKEN_SHA256=$digest bash deploy/$script-node.sh'")
    }
}
