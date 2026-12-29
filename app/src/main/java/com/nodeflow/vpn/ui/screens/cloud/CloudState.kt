package com.nodeflow.vpn.ui.screens.cloud

data class CloudState(
    val ip: String = "",
    val ipError: String = "",

    val port: String = "22",
    val portError: String = "",

    val user: String = "",
    val userError: String = "",

    val password: String = "",
    val passwordError: String = "",

    val sshDeployInfo: List<String> = emptyList(),
    val isDeploying: Boolean = false
)
