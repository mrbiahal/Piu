package com.mera.assistant

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.provider.CalendarContract
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class Reminder(val id: Int, val at: Long, val text: String)

object Reminders {
    fun list(c: Context): List<Reminder> {
        val a = JSONArray(Prefs(c).reminders)
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getInt("id"), it.getLong("at"), it.getString("text")) }
    }
    private fun save(c: Context, l: List<Reminder>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("at", it.at).put("text", it.text)) }
        Prefs(c).reminders = a.toString()
    }
    private fun intent(c: Context, id: Int, text: String) = PendingIntent.getBroadcast(c, id,
        Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun set(c: Context, r: Reminder) {
        val pi = intent(c, r.id, r.text)
        c.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(r.at, pi), pi)
    }
    fun add(c: Context, at: LocalDateTime, text: String) {
        val l = list(c)
        val r = Reminder((l.maxOfOrNull { it.id } ?: 100) + 1, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), text)
        set(c, r); save(c, l + r)
    }
    fun done(c: Context, id: Int) = save(c, list(c).filter { it.id != id })
    fun clear(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        list(c).forEach { am.cancel(intent(c, it.id, it.text)) }; save(c, emptyList())
    }
    /** Phone restart ya update ke baad. Jo beech mein nikal gaye wo turant bataye jate hain. */
    fun restore(c: Context) = list(c).forEach { set(c, if (it.at > System.currentTimeMillis()) it else Reminder(it.id, System.currentTimeMillis() + 5000, it.text)) }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", 0); val text = i.getStringExtra("text") ?: return
        Reminders.done(c, id)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminder", "Reminder", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(id, Notification.Builder(c, "reminder").setSmallIcon(R.drawable.ic_mic).setContentTitle("Yaad dila rahi hai Piu")
            .setContentText(text).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(c, 9, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
        AssistantService.me?.remind(text)
    }
}

/** Jagah, mausam, calendar. Background thread par chalayein. */
class Daily(private val c: Context) {
    private fun ok(p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun place(waitSec: Long): Location? {
        if (!ok(Manifest.permission.ACCESS_COARSE_LOCATION) && !ok(Manifest.permission.ACCESS_FINE_LOCATION)) return null
        val lm = c.getSystemService(LocationManager::class.java)
        val on = lm.getProviders(true)
        var best = on.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: SecurityException) { null } }.maxByOrNull { it.time }
        if (best != null && System.currentTimeMillis() - best.time < 120_000) return best
        if (Build.VERSION.SDK_INT >= 30) {
            val use = on.filter { it != LocationManager.PASSIVE_PROVIDER }
            val got = CountDownLatch(1); val stop = CancellationSignal()
            for (p in use) try {
                lm.getCurrentLocation(p, stop, c.mainExecutor) { l -> if (l != null) { best = l; got.countDown() } }
            } catch (e: SecurityException) { }
            if (use.isNotEmpty()) got.await(waitSec, TimeUnit.SECONDS)
            stop.cancel()
        }
        return best
    }

    fun weather(hi: Boolean): String? = try {
        place(6)?.let { l ->
            // Mausam ke liye mota-mota pata kaafi hai (~10 km)
            val u = "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f".format(Locale.US, l.latitude, l.longitude) +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,precipitation_probability_max&timezone=auto&forecast_days=1"
            val h = URL(u).openConnection() as HttpURLConnection
            h.connectTimeout = 8000; h.readTimeout = 8000
            val o = JSONObject(h.inputStream.bufferedReader().use { it.readText() })
            val now = o.getJSONObject("current"); val day = o.getJSONObject("daily")
            val temp = Math.round(now.getDouble("temperature_2m")); val max = Math.round(day.getJSONArray("temperature_2m_max").getDouble(0))
            val rain = day.getJSONArray("precipitation_probability_max").optInt(0)
            val sky = when (now.getInt("weather_code")) {
                0, 1 -> if (hi) "आसमान साफ है" else "clear sky"; 2, 3 -> if (hi) "बादल हैं" else "cloudy"
                45, 48 -> if (hi) "कोहरा है" else "foggy"; in 95..99 -> if (hi) "आंधी-तूफान है" else "thunderstorm"
                in 71..77, 85, 86 -> if (hi) "बर्फ गिर रही है" else "snowing"; else -> if (hi) "बारिश हो रही है" else "rainy"
            }
            if (hi) "अभी $temp डिग्री है, $sky। आज सबसे ज्यादा $max डिग्री, बारिश की संभावना $rain प्रतिशत।"
            else "It is $temp degrees, $sky. High of $max today, $rain percent chance of rain."
        }
    } catch (e: Exception) { null }

    fun today(): List<String> {
        val z = ZoneId.systemDefault(); val now = System.currentTimeMillis()
        val end = LocalDate.now().plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val out = Reminders.list(c).filter { it.at in now until end }.map { it.at to it.text }.toMutableList()
        if (ok(Manifest.permission.READ_CALENDAR)) {
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, now); ContentUris.appendId(b, end)
            c.contentResolver.query(b.build(), arrayOf("title", "begin"), null, null, "begin ASC")?.use { q ->
                while (q.moveToNext() && out.size < 6) out.add(q.getLong(1) to (q.getString(0) ?: continue))
            }
        }
        return out.sortedBy { it.first }.map { it.second }
    }
}
