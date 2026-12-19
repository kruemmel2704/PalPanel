package de.kruemmelmz.palpanel.data

import android.content.Context

/** App-Einstellungen im privaten App-Speicher (andere Apps haben keinen Zugriff). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("palpanel", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString("server_url", DEFAULT_URL) ?: DEFAULT_URL
        set(v) = prefs.edit().putString("server_url", v.trim()).apply()

    var useToken: Boolean
        get() = prefs.getBoolean("use_token", false)
        set(v) = prefs.edit().putBoolean("use_token", v).apply()

    var apiToken: String
        get() = prefs.getString("api_token", "") ?: ""
        set(v) = prefs.edit().putString("api_token", v.trim()).apply()

    var sessionCookie: String
        get() = prefs.getString("session_cookie", "") ?: ""
        set(v) = prefs.edit().putString("session_cookie", v).apply()

    var refreshSeconds: Int
        get() = prefs.getInt("refresh_seconds", 5)
        set(v) = prefs.edit().putInt("refresh_seconds", v.coerceIn(2, 60)).apply()

    val isLoggedIn: Boolean
        get() = if (useToken) apiToken.isNotBlank() else sessionCookie.isNotBlank()

    companion object {
        const val DEFAULT_URL = "https://palpanel.kruemmelmz.de"
    }
}
