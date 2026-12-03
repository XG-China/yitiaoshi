package com.yitiaoshi.app.data

import android.content.Context
import com.yitiaoshi.core.model.Device

/**
 * 设备相关的本地数据：登录凭据（加密）、备注、收藏、默认账号。
 *
 * 凭据同时按 MAC 和 IP 存一份，设备接入后拿到 MAC 也能命中之前按 IP 保存的密码。
 */
class DeviceStore(context: Context) {

    private val secure = SecureStore(context)
    private val plain = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()

    private var loaded = false
    private val credentials = HashMap<String, Credentials>()
    private val notes = HashMap<String, String>()
    private val favorites = HashSet<String>()

    /** 在 IO 线程预加载，避免首次进入详情时读盘。 */
    fun preload() {
        synchronized(lock) { ensureLoaded() }
    }

    fun credentialsFor(device: Device): Credentials? = synchronized(lock) {
        ensureLoaded()
        keysFor(device).firstNotNullOfOrNull { credentials[it] }
    }

    fun saveCredentials(device: Device, username: String, password: String): Boolean = synchronized(lock) {
        ensureLoaded()
        var ok = true
        for (key in keysFor(device)) {
            val userSaved = secure.put(CRED_USER_PREFIX + key, username)
            val passSaved = secure.put(CRED_PASS_PREFIX + key, password)
            if (userSaved && passSaved) {
                credentials[key] = Credentials(username, password)
            } else {
                ok = false
            }
        }
        ok
    }

    fun noteFor(device: Device): String = synchronized(lock) {
        ensureLoaded()
        keysFor(device).firstNotNullOfOrNull { notes[it] }.orEmpty()
    }

    fun setNote(device: Device, note: String) = synchronized(lock) {
        ensureLoaded()
        val value = note.trim()
        val key = device.id
        if (value.isBlank()) {
            notes.remove(key)
            plain.edit().remove(NOTE_PREFIX + key).apply()
        } else {
            notes[key] = value
            plain.edit().putString(NOTE_PREFIX + key, value).apply()
        }
    }

    fun isFavorite(device: Device): Boolean = synchronized(lock) {
        ensureLoaded()
        keysFor(device).any { favorites.contains(it) }
    }

    fun setFavorite(device: Device, favorite: Boolean) = synchronized(lock) {
        ensureLoaded()
        val keys = keysFor(device)
        keys.forEach { key ->
            if (favorite) {
                favorites.add(key)
                plain.edit().putBoolean(FAV_PREFIX + key, true).apply()
            } else {
                favorites.remove(key)
                plain.edit().remove(FAV_PREFIX + key).apply()
            }
        }
    }

    fun defaultUsername(): String =
        plain.getString(KEY_DEFAULT_USERNAME, "admin").orEmpty().ifBlank { "admin" }

    fun setDefaultUsername(username: String) {
        plain.edit().putString(KEY_DEFAULT_USERNAME, username.trim().ifBlank { "admin" }).apply()
    }

    fun clearAll() = synchronized(lock) {
        secure.clear()
        plain.edit().clear().apply()
        credentials.clear()
        notes.clear()
        favorites.clear()
    }

    private fun keysFor(device: Device): List<String> =
        listOf(device.id, device.ip).filter { it.isNotBlank() }.distinct()

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true

        runCatching {
            for (key in secure.keys()) {
                if (!key.startsWith(CRED_USER_PREFIX)) continue
                val id = key.removePrefix(CRED_USER_PREFIX)
                val username = secure.get(key) ?: continue
                val password = secure.get(CRED_PASS_PREFIX + id).orEmpty()
                credentials[id] = Credentials(username, password)
            }
        }

        for ((key, value) in plain.all) {
            when {
                key.startsWith(NOTE_PREFIX) && value is String -> notes[key.removePrefix(NOTE_PREFIX)] = value
                key.startsWith(FAV_PREFIX) && value == true -> favorites.add(key.removePrefix(FAV_PREFIX))
            }
        }
    }

    companion object {
        private const val PREFS = "yitiaoshi_devices"
        private const val KEY_DEFAULT_USERNAME = "default_username"
        private const val CRED_USER_PREFIX = "cred_user_"
        private const val CRED_PASS_PREFIX = "cred_pass_"
        private const val NOTE_PREFIX = "note_"
        private const val FAV_PREFIX = "fav_"
    }
}
