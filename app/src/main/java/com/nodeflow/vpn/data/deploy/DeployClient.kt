package com.nodeflow.vpn.data.deploy

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.nodeflow.vpn.data.NodeError
import com.nodeflow.vpn.data.sha256
import com.nodeflow.vpn.data.validHost
import java.io.OutputStream
import java.util.Base64
import java.util.concurrent.TimeUnit

class SshTarget(val host: String, val port: Int, val user: String, val password: String)
class ConfirmHost(val fingerprint: String) : Exception()
class Installation(val line: String, val key: String)

private class OutputTail : OutputStream() {
    private val buffer = ByteArray(4096)
    private var size = 0

    @Synchronized
    override fun write(b: Int) {
        buffer[size++ % buffer.size] = b.toByte()
    }

    @Synchronized
    fun lastLine(): String {
        val n = minOf(size, buffer.size)
        return ByteArray(n) { buffer[(size - n + it) % buffer.size] }
            .decodeToString().trim().substringAfterLast('\n')
    }
}

fun install(target: SshTarget, trusted: String?, command: String): Installation {
    require(validHost(target.host) && target.port in 1..65535) { "Проверьте адрес и порт SSH" }
    require(target.user.matches(Regex("[A-Za-z0-9._-]{1,64}")) && target.password.isNotEmpty()) {
        "Проверьте имя и пароль SSH"
    }
    val ssh = JSch()
    var observed: String? = null
    ssh.hostKeyRepository = object : HostKeyRepository by ssh.hostKeyRepository {
        override fun check(host: String, key: ByteArray): Int {
            observed = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(key.sha256())
            return when {
                trusted == null -> HostKeyRepository.NOT_INCLUDED
                trusted == observed -> HostKeyRepository.OK
                else -> HostKeyRepository.CHANGED
            }
        }
    }
    val session = ssh.getSession(target.user, target.host, target.port)
    try {
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "password")
        if (trusted != null) session.setPassword(target.password.toByteArray())
        session.serverAliveInterval = 15_000
        session.connect(15_000)
        if (trusted == null || trusted != observed) throw NodeError("Ключ SSH не подтверждён")
        val channel = session.openChannel("exec") as ChannelExec
        try {
            val stdout = OutputTail()
            channel.setOutputStream(stdout)
            channel.setErrStream(object : OutputStream() {
                override fun write(b: Int) = Unit
                override fun write(b: ByteArray, off: Int, len: Int) = Unit
            })
            channel.setCommand(if (target.user == "root") command else "sudo -n $command")
            channel.connect(15_000)
            val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(20)
            while (!channel.isClosed && System.nanoTime() < deadline) Thread.sleep(150)
            if (!channel.isClosed) throw NodeError("Время ожидания истекло. Проверьте ноду перед повтором")
            if (channel.exitStatus != 0) throw NodeError("Установка не завершена. Проверьте права root и запустите ручную команду для подробностей")
            val line = stdout.lastLine()
            if (!line.startsWith("nodeflow://")) throw NodeError("Сервер не вернул строку подключения")
            return Installation(line, trusted)
        } finally {
            channel.disconnect()
        }
    } catch (e: JSchException) {
        val key = observed
        if (key != null && trusted == null) throw ConfirmHost(key)
        if (key != null && key != trusted) throw NodeError("Ключ SSH изменился. Подключение остановлено")
        if (e.message?.contains("Auth fail") == true) throw NodeError("Проверьте имя пользователя и пароль SSH")
        throw NodeError("Не удалось подключиться по SSH. Проверьте адрес и порт")
    } finally {
        session.disconnect()
    }
}
