package com.letvtor.core

import android.content.Context
import com.letvtor.model.Service
import org.json.JSONObject

data class Credentials(val email: String, val password: String)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("letv_storage", Context.MODE_PRIVATE)

    var hideNews: Boolean
        get() = prefs.getBoolean(KEY_HIDE_NEWS, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_NEWS, value).apply()

    fun credentials(service: Service): Credentials? {
        val raw = prefs.getString(service.storageKey, null) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val email = json.str("email") ?: return null
        val password = json.str("password") ?: return null
        return Credentials(email, password)
    }

    fun saveCredentials(service: Service, credentials: Credentials) {
        val json = JSONObject().put("email", credentials.email).put("password", credentials.password)
        prefs.edit().putString(service.storageKey, json.toString()).apply()
    }

    fun clearCredentials() {
        prefs.edit().apply { Service.entries.forEach { remove(it.storageKey) } }.apply()
    }

    private companion object {
        const val KEY_HIDE_NEWS = "hide_news"
    }
}
