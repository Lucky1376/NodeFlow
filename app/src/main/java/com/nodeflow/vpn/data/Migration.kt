package com.nodeflow.vpn.data

import com.nodeflow.vpn.data.deploy.verifyDeployment

internal fun Library.prepareMove(source: Node, target: Node, from: Health, to: Health): Library {
    require(nodes.none { it.id == target.id } && (source.host != target.host || source.apiPort != target.apiPort)) {
        "Для переноса нужен новый сервер с другим адресом"
    }
    require(source.domain == target.domain && Protocol.entries.all { source.port(it) == target.port(it) }) {
        "У нового сервера должны совпадать домен и порты сервисов"
    }
    require(source.pendingMt == null && profiles.none { it.nodeId == source.id && it.pending != null }) {
        "Завершите синхронизацию конфигов перед переносом"
    }
    to.verifyDeployment(target)
    val paused = from.paused.orEmpty()
    require(to.paused != null && paused.containsAll(to.paused)) { "Проверьте состояния сервисов на новом сервере" }
    for (protocol in Protocol.entries) {
        val name = protocol.service
        val expected = source.revision(protocol)
        if (from.revisions[name] != expected || (expected == "empty") != group(source.id, protocol).isEmpty()) {
            throw RevisionConflict()
        }
        // An identical revision can be left by an interrupted transfer to this server.
        require(to.revisions[name] == "empty" || to.revisions[name] == expected) {
            "На новом сервере уже есть другие конфиги. Выберите пустую ноду"
        }
    }
    val replacement = target.copy(
        name = source.name, wgKey = source.wgKey, awgKey = source.awgKey, headerKey = source.headerKey,
        adTag = source.adTag, tlsDomain = source.tlsDomain,
    )
    return copy(
        nodes = nodes.map { if (it.id == source.id) replacement else it },
        profiles = profiles.map { if (it.nodeId == source.id) it.copy(nodeId = target.id) else it },
        enrollmentToken = null,
    )
}

fun Library.moveNode(source: Node, target: Node): Library {
    val oldApi = NodeApi(source)
    val from = oldApi.health()
    val to = NodeApi(target).health()
    val next = prepareMove(source, target, from, to)
    val replacement = next.node(target.id)
    val api = NodeApi(replacement)
    val revisions = mutableMapOf<String, String>()
    for (protocol in Protocol.entries) {
        val name = protocol.service
        if (name in from.paused.orEmpty() && name !in to.paused.orEmpty()) api.pause(protocol, true)
        val first = next.group(target.id, protocol).firstOrNull() ?: continue
        revisions[name] = api.sync(next, first)
    }
    val installed = replacement.copy(revisions = revisions)
    val result = api.health()
    result.verifyDeployment(installed)
    val latest = oldApi.health()
    if (result.paused.orEmpty().toSet() != from.paused.orEmpty().toSet() ||
        Protocol.entries.any { result.revisions[it.service] != installed.revision(it) } ||
        from.revisions != latest.revisions || from.paused != latest.paused) throw RevisionConflict()
    return next.copy(nodes = next.nodes.map { if (it.id == installed.id) installed else it })
}
