package com.nodeflow.vpn.ui.screens.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeploySection(
    state: CloudState,
    onIpChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onDeploy: () -> Unit
) {

    var passwordVisible by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    LaunchedEffect(state.sshDeployInfo.size) {
        if (state.sshDeployInfo.isNotEmpty()) {
            listState.animateScrollToItem(state.sshDeployInfo.lastIndex)
        }
    }

    Text(
        "Данные сервера",
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 10.dp)
    )
    Spacer(Modifier.height(10.dp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {

        Column(
            modifier = Modifier.padding(16.dp)
        ) {

            OutlinedTextField(
                value = state.ip,
                onValueChange = onIpChange,
                label = { Text("Адрес сервера") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = state.ipError.isNotEmpty(),
                supportingText = {
                    if (state.ipError.isNotEmpty()) {
                        Text(state.ipError)
                    }
                }
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.5.dp)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = state.port,
                onValueChange = onPortChange,
                label = { Text("Порт") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                ),
                isError = state.portError.isNotEmpty(),
                supportingText = {
                    if (state.portError.isNotEmpty()) {
                        Text(state.portError)
                    }
                }
            )
        }
    }

    Spacer(Modifier.height(10.dp))

    Text(
        "Аутентификация",
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 10.dp)
    )
    Spacer(Modifier.height(10.dp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {

        Column(
            modifier = Modifier.padding(16.dp)
        ) {

            OutlinedTextField(
                value = state.user,
                onValueChange = onUserChange,
                label = { Text("Пользователь") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = state.userError.isNotEmpty(),
                supportingText = {
                    if (state.userError.isNotEmpty()) {
                        Text(state.userError)
                    }
                }
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.5.dp)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = { Text("Пароль") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password
                ),
                visualTransformation =
                    if (passwordVisible)
                        VisualTransformation.None
                    else
                        PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector =
                                if (passwordVisible)
                                    Icons.Default.Visibility
                                else
                                    Icons.Default.VisibilityOff,
                            contentDescription = null
                        )
                    }
                },
                isError = state.passwordError.isNotEmpty(),
                supportingText = {
                    if (state.passwordError.isNotEmpty()) {
                        Text(state.passwordError)
                    }
                }
            )
        }
    }

    Spacer(Modifier.height(10.dp))

    Text(
        "Старт & Лог SSH",
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 10.dp)
    )
    Spacer(Modifier.height(10.dp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(140.dp)
        ) {

            DeployAction(state.isDeploying, onDeploy)

            Spacer(Modifier.width(16.dp))

            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                MaterialTheme.colorScheme.inverseSurface
            ) {

                if (state.sshDeployInfo.isEmpty()) {
                    Text("Установка по SSH временно отключена до перехода на новое ядро.",
                        modifier = Modifier
                            .padding(all = 6.dp)
                    )
                } else {
                    LazyColumn (
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp)
                    ) {
                        items(state.sshDeployInfo.size) { index ->
                            Text(state.sshDeployInfo[index], fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeployAction(isLoading: Boolean, onClick: () -> Unit) {

    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .clickable(
                enabled = false,
                onClick = onClick
            ),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier.size(50.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                LoadingIndicator(
                    modifier = Modifier.size(50.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Установка по SSH",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(50.dp)
                )
            }
        }
    }
}
