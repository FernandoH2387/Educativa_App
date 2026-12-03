package com.example.mpazpro6.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.mpazpro6.ui.auth.LoginScreen
import com.example.mpazpro6.ui.auth.RegisterScreen
import com.example.mpazpro6.ui.student.StudentDashboard
import com.example.mpazpro6.ui.teacher.TeacherDashboard
import com.example.mpazpro6.ui.utp.UtpDashboard
import com.example.educativa_app.util.SessionManager

@Composable
fun AppNavGraph(
    navController: NavHostController,
    sessionManager: SessionManager
) {
    val startDestination = if (sessionManager.isLoggedIn()) {
        when (sessionManager.getRol().uppercase()) {
            "UTP" -> "utp"
            "PROFESOR" -> "profesor"
            "ALUMNO" -> "alumno"
            else -> "login"
        }
    } else {
        "login"
    }

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable("login") {
            LoginScreen(
                sessionManager = sessionManager,
                onLoginSuccess = { ruta ->
                    navController.navigate(ruta) {
                        popUpTo("login") { inclusive = true }
                    }
                },
                onNavigateToRegister = { navController.navigate("register") }
            )
        }

        composable("register") {
            RegisterScreen(
                onRegisterSuccess = {
                    navController.navigate("login") {
                        popUpTo("register") { inclusive = true }
                    }
                },
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable("utp") {
            UtpDashboard(
                sessionManager = sessionManager,
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable("profesor") {
            TeacherDashboard(
                sessionManager = sessionManager,
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable("alumno") {
            StudentDashboard(
                sessionManager = sessionManager,
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    }
}