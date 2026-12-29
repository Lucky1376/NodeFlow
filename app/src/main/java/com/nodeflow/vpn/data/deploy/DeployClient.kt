package com.nodeflow.vpn.data.deploy

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.SecureRandom

fun generateDeployToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
}

class DeployClient {

    fun deploy(
        ip: String,
        port: String,
        user: String,
        password: String,
    ): Flow<String> = flow {

        emit("connect $ip:$port")

        val jsch = JSch()
        val session = jsch.getSession(user, ip, port.toIntOrNull() ?: 22)

        session.setPassword(password)
        session.setConfig("StrictHostKeyChecking", "no")

        try {
            session.connect(10_000)
            emit("connected")

            val token = generateDeployToken()

            val cmd = """
                bash -c 'SUDO=$([ "$(id -u)" -eq 0 ] && echo "" || echo "sudo ");
                curl -sL https://raw.githubusercontent.com/PahaKush/scripts/main/install-node.sh |
                ${'$'}SUDO bash -s -- $token'
            """.trimIndent()

            val channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(cmd)

            channel.setInputStream(null)

            val stdout = BufferedReader(InputStreamReader(channel.inputStream))
            val stderr = BufferedReader(InputStreamReader(channel.errStream))

            channel.connect()

            while (true) {
                val out = stdout.readLine()
                val err = stderr.readLine()

                if (out == null && err == null) break

                if (out != null) emit(out)
                if (err != null) emit(err)
            }

            channel.disconnect()
            session.disconnect()

            emit("done")

        } catch (e: Exception) {
            emit("error: ${e.message}")
        } finally {
            if (session.isConnected) session.disconnect()
        }
    }.flowOn(Dispatchers.IO)
}