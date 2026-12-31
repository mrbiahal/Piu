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
    private fun s(k: String, d: String) = p.getString(k, d) ?: d
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()
    var reminders: String get() = s("reminders", "[]"); set(v) = put("reminders", v)
    var notes: List<String> get() = s("notes", "").lines().filter { it.isNotBlank() }; set(v) = put("notes", v.joinToString("\n") { it.replace("\n", " ") })
    var routines: String get() = s("routines", Routine.DEFAULT); set(v) = put("routines", v)
    var busy: Boolean get() = p.getBoolean("busy", false); set(v) = p.edit().putBoolean("busy", v).apply()
    var busyNames: String get() = s("busyNames", ""); set(v) = put("busyNames", v)
    var busyText: String get() = s("busyText", "Main abhi busy hoon, thodi der mein baat karta/karti hoon."); set(v) = put("busyText", v)
    var sos: String get() = s("sos", ""); set(v) = put("sos", v)
    val sosNumbers get() = sos.split(",").map { n -> n.filter { it.isDigit() || it == '+' } }.filter { it.length >= 3 }.take(5)
    /** Baat karte waqt panel ki jagah chhota gola */
    var mini: Boolean get() = p.getBoolean("mini", true); set(v) = p.edit().putBoolean("mini", v).apply()
    /** AI ke jawab ke baad khud phir sune */
    var flow: Boolean get() = p.getBoolean("flow", true); set(v) = p.edit().putBoolean("flow", v).apply()
    var mood: Int get() = p.getInt("mood", 0); set(v) = p.edit().putInt("mood", v).apply()
    /** 5..20 = 0.5x..2x */
    var speed: Int get() = p.getInt("speed", 10); set(v) = p.edit().putInt("speed", v.coerceIn(5, 20)).apply()
    var pitch: Int get() = p.getInt("pitch", 10); set(v) = p.edit().putInt("pitch", v.coerceIn(5, 20)).apply()
    var read: Boolean get() = p.getBoolean("read", true); set(v) = p.edit().putBoolean("read", v).apply()
    var wake: Boolean get() = p.getBoolean("wake", false); set(v) = p.edit().putBoolean("wake", v).apply()
}

/** Service se screen tak khabar pahunchata hai (sirf main thread) */
object Bus {
    const val HELLO = "Namaste! Kya karna hai?"
    var status = HELLO
    val log = ArrayDeque<String>()
    var listener: (() -> Unit)? = null
    fun status(s: String) { status = s; listener?.invoke() }
    fun log(s: String) { log.addLast(s); while (log.size > 8) log.removeFirst(); listener?.invoke() }
}
