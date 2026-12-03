package com.example.educativa_app.util

import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("educativa_prefs", Context.MODE_PRIVATE)

    fun saveSession(token: String, rol: String, userId: Int, correo: String) {
        prefs.edit()
            .putString("JWT_TOKEN", token)
            .putString("USER_ROL", rol)
            .putInt("USER_ID", userId)
            .putString("USER_CORREO", correo)
            .apply()
    }

    fun getToken(): String = prefs.getString("JWT_TOKEN", "") ?: ""

    fun getRol(): String = prefs.getString("USER_ROL", "") ?: ""

    fun getUserId(): Int = prefs.getInt("USER_ID", 1)

    fun isLoggedIn(): Boolean = getToken().isNotEmpty()

    fun clearSession() {
        prefs.edit().clear().apply()
    }
}