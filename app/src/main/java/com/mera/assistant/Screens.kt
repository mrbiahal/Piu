package com.mera.assistant

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private val langs = listOf("hi-IN", "en-IN")

    private fun ok(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this)
        setContentView(R.layout.main)
        findViewById<View>(R.id.mic).setOnClickListener { withMic { AssistantService.send(this, AssistantService.LISTEN) } }
        findViewById<View>(R.id.gear).setOnClickListener { page(true) }
        findViewById<View>(R.id.back).setOnClickListener { page(false) }
        findViewById<View>(R.id.todo).setOnClickListener { page(true) }
        val chips = findViewById<android.widget.LinearLayout>(R.id.chips); val dp = resources.displayMetrics.density
        for (s in listOf("Good morning", "Kesariya gaana chalao", "Aaj mausam kaisa hai", "10 minute ka timer lagao", "Torch jalao", "Mujhe ek chutkula sunao")) {
            val v = TextView(this); v.text = s; v.textSize = 15f; v.setTextColor(Look.TEXT); v.setBackgroundResource(R.drawable.chip)
            v.setPadding((18 * dp).toInt(), (14 * dp).toInt(), (18 * dp).toInt(), (14 * dp).toInt())
            v.setOnClickListener { withMic { AssistantService.text(this, s) } }
            chips.addView(v, android.widget.LinearLayout.LayoutParams(-2, -2).also { it.marginEnd = (10 * dp).toInt() })
        }
        fonts(findViewById(android.R.id.content))
        findViewById<Switch>(R.id.wake).setOnClickListener {
            if (prefs.wake) AssistantService.send(this, AssistantService.STOP)
            else withMic { prefs.wake = true; AssistantService.send(this, AssistantService.WAKE) }
            it.postDelayed({ refresh() }, 300)
        }
        findViewById<View>(R.id.perm).setOnClickListener {
            val p = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_CALENDAR,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(p.toTypedArray(), 1)
        }
        val me = Uri.parse("package:$packageName")
        findViewById<View>(R.id.overlay).setOnClickListener { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, me)) }
        findViewById<View>(R.id.assist).setOnClickListener { open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
        findViewById<View>(R.id.battery).setOnClickListener { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me)) }

        findViewById<View>(R.id.touch).setOnClickListener { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        findViewById<View>(R.id.notif).setOnClickListener { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        val mini = findViewById<Switch>(R.id.mini); mini.isChecked = prefs.mini; mini.setOnClickListener { prefs.mini = mini.isChecked }
        val flow = findViewById<Switch>(R.id.flow); flow.isChecked = prefs.flow; flow.setOnClickListener { prefs.flow = flow.isChecked }
        val read = findViewById<Switch>(R.id.read); read.isChecked = prefs.read
        read.setOnClickListener { prefs.read = read.isChecked }

        if (!resources.getBoolean(R.bool.full)) {
            for (id in listOf(R.id.touch, R.id.notif, R.id.read)) findViewById<View>(id).visibility = View.GONE
            for (id in listOf(R.id.busyNames, R.id.busyText)) findViewById<View>(id).let { v ->
                val p = v.parent as android.view.ViewGroup
                v.visibility = View.GONE; p.getChildAt(p.indexOfChild(v) - 1).visibility = View.GONE
            }
        }

        val phrase = findViewById<EditText>(R.id.phrase); phrase.setText(prefs.phrase)
        val key = findViewById<EditText>(R.id.key); key.setText(prefs.key)
        val model = findViewById<EditText>(R.id.model); model.setText(prefs.model)
        val lang = findViewById<Spinner>(R.id.lang)
        lang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Hindi", "English (India)"))
        lang.setSelection(langs.indexOf(prefs.lang).coerceAtLeast(0))
        fun box(id: Int, s: String) = findViewById<EditText>(id).also { it.setText(s) }
        val sos = box(R.id.sos, prefs.sos); val names = box(R.id.busyNames, prefs.busyNames)
        val busyText = box(R.id.busyText, prefs.busyText); val routines = box(R.id.routines, prefs.routines)
        val speed = findViewById<SeekBar>(R.id.speed); speed.progress = prefs.speed - 5
        val pitch = findViewById<SeekBar>(R.id.pitch); pitch.progress = prefs.pitch - 5
        val mood = findViewById<Spinner>(R.id.mood)
        mood.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Seedhi baat", "Mazakiya", "Pyaar se", "Best friend", "Girlfriend jaisa (flirty)"))
        mood.setSelection(prefs.mood)
        findViewById<View>(R.id.save).setOnClickListener {
            prefs.phrase = phrase.text.toString(); prefs.key = key.text.toString(); prefs.model = model.text.toString()
            prefs.sos = sos.text.toString(); prefs.busyNames = names.text.toString(); prefs.busyText = busyText.text.toString()
            prefs.routines = routines.text.toString(); if (prefs.mood != mood.selectedItemPosition) Ai.forget(); prefs.mood = mood.selectedItemPosition
            prefs.speed = speed.progress + 5; prefs.pitch = pitch.progress + 5
            prefs.lang = langs[lang.selectedItemPosition]
            phrase.setText(prefs.phrase)
            if (prefs.wake) withMic { AssistantService.send(this, AssistantService.WAKE) }
            toast("Save ho gaya"); page(false); refresh()
        }
    }

    private fun fonts(v: View) {
        if (v is TextView) v.typeface = Look.font(this)
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fonts(v.getChildAt(i))
    }

    private fun page(settings: Boolean) {
        val a = findViewById<View>(if (settings) R.id.settings else R.id.home); val b = findViewById<View>(if (settings) R.id.home else R.id.settings)
        b.visibility = View.GONE; a.visibility = View.VISIBLE; a.alpha = 0f; a.translationY = 40f
        a.animate().alpha(1f).translationY(0f).setDuration(300).start(); refresh()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (findViewById<View>(R.id.settings).visibility == View.VISIBLE) page(false) else @Suppress("DEPRECATION") super.onBackPressed() }

    private fun withMic(f: () -> Unit) {
        if (ok(Manifest.permission.RECORD_AUDIO)) f() else toast("Pehle Setting mein button 1 dabakar permission dein")
    }

    private fun open(i: Intent) = try { startActivity(i) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }

    override fun onResume() {
        super.onResume()
        Bus.listener = { refresh() }
        refresh()
        if (prefs.wake && ok(Manifest.permission.RECORD_AUDIO)) AssistantService.send(this, AssistantService.WAKE)
    }

    override fun onPause() { Bus.listener = null; super.onPause() }

    private fun refresh() {
        findViewById<TextView>(R.id.status).text = Bus.status
        val log = findViewById<TextView>(R.id.log)
        val left = ArrayList<String>()
        if (!ok(Manifest.permission.RECORD_AUDIO)) left.add("mic permission")
        if (!Settings.canDrawOverlays(this)) left.add("upar dikhne ki permission")
        if (prefs.key.isEmpty()) left.add("AI key")
        if (resources.getBoolean(R.bool.full) && TouchService.me == null) left.add("screen control")
        findViewById<TextView>(R.id.todo).let { it.text = "Setup baaki hai: " + left.joinToString(", ") + "  ›"; it.visibility = if (left.isEmpty()) View.GONE else View.VISIBLE }
        log.text = Bus.log.joinToString("\n"); log.visibility = if (Bus.log.isEmpty()) View.GONE else View.VISIBLE
        findViewById<Switch>(R.id.wake).isChecked = prefs.wake; findViewById<Switch>(R.id.mini).isChecked = prefs.mini
        fun mark(id: Int, s: String, done: Boolean) { findViewById<Button>(id).text = if (done) "$s ✓" else s }
        mark(R.id.perm, "1. Mic, contacts aur call, SMS, location, calendar",
            ok(Manifest.permission.RECORD_AUDIO) && ok(Manifest.permission.READ_CONTACTS) && ok(Manifest.permission.CALL_PHONE) &&
                ok(Manifest.permission.SEND_SMS) && ok(Manifest.permission.ANSWER_PHONE_CALLS) &&
                ok(Manifest.permission.ACCESS_COARSE_LOCATION) && ok(Manifest.permission.READ_CALENDAR))
        mark(R.id.overlay, "2. Doosri apps ke upar dikhne dein", Settings.canDrawOverlays(this))
        mark(R.id.touch, "5. Screen control (Accessibility)", TouchService.me != null)
        mark(R.id.notif, "6. Message padhna aur jawab dena",
            Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true)
        mark(R.id.battery, "4. Battery limit hatayein", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) = refresh()
}

/** Home/power button dabane par: khulo, sunna shuru karo, hat jao */
class AssistActivity : Activity() {
    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            AssistantService.send(this, AssistantService.LISTEN)
        else startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

/** Android restart ke baad mic khud chalu nahi karne deta, isliye notification dikhate hain */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Reminders.restore(c)
        if (!Prefs(c).wake) return
        AssistantService.channel(c)
        val open = PendingIntent.getActivity(c, 9, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(NotificationManager::class.java).notify(2,
            Notification.Builder(c, AssistantService.CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle("Piu ko chalu karein")
                .setContentText("Wake word ke liye yahan tap karein").setContentIntent(open).setAutoCancel(true).build())
    }
}
