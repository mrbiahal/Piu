package com.mera.assistant

import android.content.Context

class Prefs(c: Context) {
    private val p = c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var key: String get() = p.getString("key", "") ?: ""; set(v) = p.edit().putString("key", v.trim()).apply()
    var model: String get() = p.getString("model", "") ?: ""; set(v) = p.edit().putString("model", v.trim()).apply()
    var phrase: String
        get() = p.getString("phrase", null)?.ifBlank { null } ?: Wake.DEFAULT
        set(v) = p.edit().putString("phrase", Wake.clean(v)).apply()
    var lang: String get() = p.getString("lang", "hi-IN") ?: "hi-IN"; set(v) = p.edit().putString("lang", v).apply()
    var read: Boolean get() = p.getBoolean("read", true); set(v) = p.edit().putBoolean("read", v).apply()
    var wake: Boolean get() = p.getBoolean("wake", false); set(v) = p.edit().putBoolean("wake", v).apply()
}

/** Service se screen tak khabar pahunchata hai (sirf main thread) */
object Bus {
    var status = "Taiyaar"
    val log = ArrayDeque<String>()
    var listener: (() -> Unit)? = null
    fun status(s: String) { status = s; listener?.invoke() }
    fun log(s: String) { log.addLast(s); while (log.size > 8) log.removeFirst(); listener?.invoke() }
}
