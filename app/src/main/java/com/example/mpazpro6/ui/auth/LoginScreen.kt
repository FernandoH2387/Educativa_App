package com.example.mpazpro6.ui.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.mpazpro6.network.RetrofitClient
import com.example.educativa_app.util.SessionManager
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(
    sessionManager: SessionManager,
    onLoginSuccess: (String) -> Unit,
    onNavigateToRegister: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var correo by remember { mutableStateOf("utp@colegio.cl") }
    var password by remember { mutableStateOf("123") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(value = false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Plataforma Educativa",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Inicia sesión con tu cuenta institucional",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = correo,
            onValueChange = { correo = it },
            label = { Text("Correo electrónico") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Contraseña") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                scope.launch {
                    cargando = true
                    errorMsg = null
                    try {
                        val response = RetrofitClient.apiService.login(
                            mapOf("correo" to correo.trim(), "password" to password.trim())
                        )
                        if (response.isSuccessful && (response.body() != null)) {
                            val body = response.body()!!
                            val token = body["token"]?.toString() ?: ""
                            val rol = body["rol"]?.toString() ?: ""
                            val userId = (body["idPerfil"] as? Number)?.toInt()
                                ?: (body["idUsuario"] as? Number)?.toInt()
                                ?: (body["id"] as? Number)?.toInt()
                                ?: 1

                            sessionManager.saveSession(token, rol, userId, correo.trim())

                            val rutaDestino = when (rol.uppercase()) {
                                "UTP" -> "utp"
                                "PROFESOR" -> "profesor"
                                "ALUMNO" -> "alumno"
                                else -> "alumno"
                            }
                            onLoginSuccess(rutaDestino)
                        } else {
                            errorMsg = "Credenciales inválidas (${response.code()})"
                        }
                    } catch (e: Exception) {
                        errorMsg = "Error de conexión con el servidor: ${e.message}"
                    } finally {
                        cargando = false
                    }
                }
            },
            enabled = !cargando,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (cargando) "Ingresando..." else "Iniciar Sesión")
        }

        errorMsg?.let {
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }

        TextButton(onClick = onNavigateToRegister) {
            Text("¿No tienes cuenta? Regístrate")
        }
    }
}