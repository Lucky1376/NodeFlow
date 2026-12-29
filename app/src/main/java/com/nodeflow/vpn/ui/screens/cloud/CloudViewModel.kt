package com.nodeflow.vpn.ui.screens.cloud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nodeflow.vpn.data.deploy.DeployClient
import kotlinx.coroutines.launch

class CloudViewModel : ViewModel() {

    private val deployClient = DeployClient()

    var state by mutableStateOf(CloudState())
        private set

    fun onIpChange(value: String) {
        state = state.copy(
            ip = value,
            ipError = ""
        )
    }

    fun onPortChange(value: String) {
        state = state.copy(
            port = value,
            portError = ""
        )
    }

    fun onUserChange(value: String) {
        state = state.copy(
            user = value,
            userError = ""
        )
    }

    fun onPasswordChange(value: String) {
        state = state.copy(
            password = value,
            passwordError = ""
        )
    }

    fun deploy() {

        val ipError =
            if (state.ip.isBlank()) "Введите адрес сервера" else ""

        val portError =
            if (state.port.isBlank()) "Введите порт сервера" else ""

        val userError =
            if (state.user.isBlank()) "Введите пользователя" else ""

        val passwordError =
            if (state.password.isBlank()) "Введите пароль" else ""

        state = state.copy(
            ipError = ipError,
            portError = portError,
            userError = userError,
            passwordError = passwordError
        )

        if (
            ipError.isNotEmpty() ||
            portError.isNotEmpty() ||
            userError.isNotEmpty() ||
            passwordError.isNotEmpty()
        ) {
            return
        }

        state = state.copy(
            isDeploying = true,
            sshDeployInfo = emptyList()
        )

        viewModelScope.launch {

            deployClient.deploy(
                ip = state.ip,
                port = state.port,
                user = state.user,
                password = state.password
            ).collect { line ->

                state = state.copy(
                    sshDeployInfo = state.sshDeployInfo + line
                )
            }
            state = state.copy(
                isDeploying = false
            )
        }
    }
}