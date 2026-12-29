package com.nodeflow.vpn.data.deploy

import com.nodeflow.vpn.data.Health
import com.nodeflow.vpn.data.Node
import com.nodeflow.vpn.data.NodeError
import com.nodeflow.vpn.data.sha256
import com.nodeflow.vpn.data.validHost

private const val CORE = "c9c1cc7732f06e6c37c138393d79e6a6a02ec610"
private const val ARCHIVE = "d0da560b3989010fd6c7a4504dd6fda07c126cc9397441e3b99323c50f1ecf27"
val coreVersion = "0.0.0-${CORE.take(7)}"

internal fun Health.verifyDeployment(node: Node) {
    if (version != coreVersion) throw NodeError("Ожидается ядро $coreVersion. Проверьте результат команды на сервере.")
    if (degraded.isNotEmpty() || node.revisions.any { (key, rev) -> revisions[key] != rev }) {
        throw NodeError("Проверьте сервисы и конфигурацию ноды после обновления")
    }
}

fun deployCommand(token: String, update: Node? = null, sshHost: String? = null): String {
    val host = update?.host ?: sshHost
    require(host == null || validHost(host))
    val digest = token.toByteArray().sha256().toHexString()
    val script = if (update == null) "install" else "update"
    return buildString {
        append("bash -c 'set -eu; d=\$(mktemp -d /tmp/nodeflow.XXXXXXXXXX); ")
        append("trap \"rm -rf -- \$d\" EXIT; cd \"\$d\"; ")
        append("curl -fsS --retry 2 https://codeload.github.com/Lucky1376/nodeflow-core/tar.gz/$CORE -o src.tgz; ")
        append("echo \"$ARCHIVE  src.tgz\" | sha256sum -c -; ")
        append("tar -xzf src.tgz --strip-components=1; ")
        if (host != null) append("NODE_HOST=$host ")
        if (update != null) {
            require(update.fingerprint.matches(Regex("[0-9a-f]{64}")))
            append("NODE_FINGERPRINT=${update.fingerprint} ")
        }
        append("AGENT_VERSION=$coreVersion AGENT_TOKEN_SHA256=$digest bash deploy/$script-node.sh'")
    }
}
