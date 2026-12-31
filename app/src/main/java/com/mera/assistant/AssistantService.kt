package com.mera.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.util.Locale
import java.util.concurrent.Executors

/** Dil: wake word -> sunna -> samajhna -> karna -> bolna -> phir wake word */
class AssistantService : Service() {
    companion object {
        var me: AssistantService? = null
        const val LISTEN = "listen"
        const val WAKE = "wake"
        const val STOP = "stop"
        const val CHANNEL = "assistant"
        fun send(c: Context, action: String) {
            c.startForegroundService(Intent(c, AssistantService::class.java).setAction(action))
        }
        fun channel(c: Context) = c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Assistant", NotificationManager.IMPORTANCE_LOW))
    }

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    private lateinit var prefs: Prefs
    private lateinit var ai: Ai
    private lateinit var actions: Actions

    private var model: Model? = null
    private var loading = false
    private var wakeRec: Recognizer? = null
    private var wakeMic: SpeechService? = null
    private var stt: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var panel: TextView? = null

    private var busy = false      // user se baat chal rahi hai
    private var dead = false
    private var turn = 0          // purane callbacks ko pehchanne ke liye
    private var afterSpeech: (() -> Unit)? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this); ai = Ai(prefs); actions = Actions(this) { if (busy) Bus.log("Piu: $it") else { busy = true; stopWake(); speak(it) } }; me = this
        channel(this)
        tts = TextToSpeech(this) { s -> ttsReady = s == TextToSpeech.SUCCESS }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finished(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = finished(id)
        })
    }

    private fun finished(id: String?) { main.post { if (id == turn.toString()) speechOver() } }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        try {
            var type = 0
            if (Build.VERSION.SDK_INT >= 30) {
                type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            if (Build.VERSION.SDK_INT >= 30) try { startForeground(1, note(), type) }
            catch (e: Exception) { startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }
            else startForeground(1, note())
        } catch (e: Exception) {
            Bus.status("Mic ki permission dein, phir app se chalu karein"); stopSelf(); return START_NOT_STICKY
        }
        when (i?.action) {
            LISTEN -> { stopFind(); turn++; tts?.stop(); actions.clearPending(); listen() }
            STOP -> { prefs.wake = false; stopSelf() }
            else -> if (!busy) startWake()
        }
        return START_NOT_STICKY
    }

    private fun first() = prefs.phrase.substringBefore(",").split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private fun note(): Notification {
        fun svc(a: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, AssistantService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(getString(R.string.app_name))
            .setContentText(if (prefs.wake) "\"${first()}\" boliye" else "Taiyaar").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Bolein", svc(LISTEN, 1)).build())
            .addAction(Notification.Action.Builder(null, "Band karein", svc(STOP, 2)).build())
            .build()
    }

    // ---------- Wake word (offline, Vosk) ----------

    private fun startWake() {
        stopWake()
        if (!prefs.wake) { Bus.status("Taiyaar"); stopSelf(); return }
        val m = model
        if (m == null) {
            if (loading) return
            loading = true; Bus.status("Wake word taiyaar ho raha hai...")
            StorageService.unpack(this, "model", "model",
                { loaded -> loading = false; if (dead) loaded.close() else { model = loaded; if (!busy) startWake() } },
                { e -> loading = false; Bus.status("Wake word model nahi mila: ${e.message}") })
            return
        }
        try {
            val phrases = Wake.expand(prefs.phrase)
            val words = JSONArray(); (phrases + Wake.morning.drop(1)).forEach { words.put(it) }; words.put("[unk]")
            val r = Recognizer(m, 16000f, words.toString())
            wakeRec = r
            val mic = SpeechService(r, 16000f)
            wakeMic = mic
            mic.startListening(object : org.vosk.android.RecognitionListener {
                private fun check(json: String?, k: String) {
                    if (wakeMic !== mic || busy || json == null) return
                    val said = JSONObject(json).optString(k)
                    if (Wake.hit(said, Wake.morning.drop(1))) { turn++; busy = true; stopWake(); quiet(); heard("good morning") }
                    else if (Wake.hit(said, phrases)) { turn++; listen() }
                }
                override fun onPartialResult(h: String?) = check(h, "partial")
                override fun onResult(h: String?) = check(h, "text")
                override fun onFinalResult(h: String?) {}
                override fun onError(e: Exception?) { if (wakeMic === mic) retryWake() }
                override fun onTimeout() {}
            })
            Bus.status("\"${first()}\" boliye")
        } catch (e: Exception) { stopWake(); retryWake() }
    }

    /** Mic kisi aur app ke paas ho to thodi der mein phir koshish */
    private fun retryWake() {
        Bus.status("Mic busy hai, phir koshish hogi")
        main.postDelayed({ if (!busy && prefs.wake) startWake() }, 5000)
    }

    private fun stopWake() {
        wakeMic?.let { it.stop(); it.shutdown() }; wakeMic = null
        wakeRec?.close(); wakeRec = null
    }

    // ---------- Sunna ----------

    /** Koi message aaya. Baat chal rahi ho to beech mein nahi tokte; "message padho" se sun sakte hain. */
    fun incoming(m: Incoming) {
        if (busy) return
        busy = true; stopWake(); quiet(); speak(actions.announce(m))
    }

    fun remind(text: String) {
        val s = if (prefs.lang == "hi-IN") "याद दिला दूं: $text।" else "Reminder: $text."
        if (busy) { Bus.log("Piu: $s"); return }
        val am = getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_NORMAL || am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        busy = true; stopWake(); quiet(); speak(s)
    }

    // ---------- Call aane par naam ----------

    private var oldRing = -1
    fun ringing(who: String) {
        val am = getSystemService(AudioManager::class.java)
        if (busy || am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        busy = true; stopWake()
        // Ghanti dheemi, taaki aapki awaaz suni ja sake
        try { oldRing = am.getStreamVolume(AudioManager.STREAM_RING); if (oldRing > 1) am.setStreamVolume(AudioManager.STREAM_RING, 1, 0) } catch (e: SecurityException) { oldRing = -1 }
        speak(actions.callIn(who))
    }
    private fun ringBack() {
        if (oldRing > 1) try { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_RING, oldRing, 0) } catch (e: SecurityException) { }
        oldRing = -1
    }

    // ---------- Emergency: 12 second ruk kar, taaki galti se na jaye ----------

    private var sos = false
    private val sosGo = Runnable {
        sos = false; turn++; tts?.stop(); stt?.destroy(); stt = null
        show("Madad bulayi ja rahi hai..."); val my = turn
        pool.execute {
            val r = try { actions.emergency() } catch (e: Exception) { "Madad nahi bulayi ja saki. 112 par call karein." }
            main.post { if (my == turn) speak(r) else Bus.log("Piu: $r") }
        }
    }
    private fun startSos() {
        sos = true; main.removeCallbacks(sosGo); main.postDelayed(sosGo, 12_000)
        speak(if (prefs.lang == "hi-IN") "कुछ सेकंड में मदद बुलाई जाएगी। रोकने के लिए नहीं बोलिए। रोकना है?" else "Calling for help in a few seconds. Say cancel to stop. Stop?")
    }
    private fun stopSos() { sos = false; main.removeCallbacks(sosGo) }

    // ---------- Phone dhoondhna ----------

    private var tone: android.media.MediaPlayer? = null
    private var oldAlarm = -1
    private fun findPhone() {
        show("Main yahan hoon! Band karne ke liye tap karein")
        val my = turn
        val am = getSystemService(AudioManager::class.java)
        oldAlarm = am.getStreamVolume(AudioManager.STREAM_ALARM)
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            val p = android.media.MediaPlayer(); tone = p
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            p.setDataSource(this, uri); p.isLooping = true; p.prepare(); p.start()
        } catch (e: Exception) { Bus.log("Awaaz nahi chali: ${e.message}") }
        fun blink(n: Int) {
            if (my != turn) return
            if (n >= 40) { idle(); return }
            actions.run(Act("torch", if (n % 2 == 0) "on" else "off")); main.postDelayed({ blink(n + 1) }, 500)
        }
        blink(0)
    }
    private fun stopFind() {
        if (oldAlarm < 0) return
        tone?.release(); tone = null
        try { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, oldAlarm, 0) } catch (e: SecurityException) { }
        oldAlarm = -1; actions.run(Act("torch", "off"))
    }

    /** Baat karte waqt gaana ruk jaye */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build()).build()
    private fun quiet() { getSystemService(AudioManager::class.java).requestAudioFocus(focus) }
    private fun loud() { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus) }

    private var retried = -1
    private fun listen() {
        busy = true
        stopWake(); quiet()
        stt?.destroy(); stt = null
        val my = turn
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Is phone mein Google speech service nahi mili. Google app install ya enable karein."); return
        }
        show("Boliye...")
        val s = SpeechRecognizer.createSpeechRecognizer(this)
        stt = s
        s.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(b: Bundle?) {
                if (my != turn) return
                val t = first(b)
                if (t.isNullOrBlank()) idle() else heard(t)
            }
            override fun onPartialResults(b: Bundle?) { if (my == turn) first(b)?.ifBlank { null }?.let { show(it) } }
            override fun onError(code: Int) {
                if (my != turn) return
                when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> idle()
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> speak("Internet nahi chal raha.")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> speak("Google app ko mic ki permission dein.")
                    // Google ne abhi mic chhoda na ho to ek baar aur
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_CLIENT ->
                        if (retried != my) { retried = my; main.postDelayed({ if (my == turn) listen() }, 800) }
                        else { Bus.log("Mic kisi aur app ke paas hai"); idle() }
                    else -> { Bus.log("Speech error $code"); idle() }
                }
            }
            override fun onReadyForSpeech(b: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        s.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.lang)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }

    private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    // ---------- Samajhna aur karna ----------

    private fun heard(text: String) {
        Bus.log("Aap: $text"); show(text)
        val local = Commands.parse(text)
        if (sos) {
            // "haan" (rokna hai), "nahi", "cancel", "ruko": sab ka matlab rokna
            if (Commands.yes(text) != null || local?.name == "stop") { stopSos(); speak(if (prefs.lang == "hi-IN") "ठीक है, रोक दिया।" else "Okay, stopped.") } else idle()
            return
        }
        if (local?.name == "stop") { actions.clearPending(); idle(); return }
        if (actions.hasPending()) actions.resolvePending(text)?.let { speak(it); return }
        when (local?.name) {
            "emergency" -> { startSos(); return }
            "find_phone" -> { findPhone(); return }
            "screen" -> { screen(local.a == "explain"); return }
            "morning", "weather" -> { slow { actions.run(local) }; return }
        }
        if (local != null) { speak(actions.run(local)); return }
        (actions.routine(text) ?: actions.recall(text))?.let { speak(it); return }
        if (prefs.key.isEmpty()) { speak("Iske liye app mein AI key daalein."); return }
        show("Ek second...")
        val my = turn
        pool.execute {
            val r = try { Result.success(ai.ask(text)) } catch (e: Exception) { Result.failure(e) }
            main.post {
                if (my == turn) r.fold({ if (it.name in SLOW) slow { actions.run(it) } else speak(actions.run(it)) }, {
                    Bus.log(it.message ?: "AI error"); speak("AI se jawab nahi mila.")
                })
            }
        }
    }

    private val SLOW = setOf("morning", "weather")

    private fun slow(f: () -> String) {
        show("Ek second..."); val my = turn
        pool.execute { val r = f(); main.post { if (my == turn) speak(r) } }
    }

    private fun screen(explain: Boolean) {
        val hi = prefs.lang == "hi-IN"
        val ts = TouchService.me ?: return speak(actions.noTouch())
        val s = ts.read() ?: return speak(if (hi) "पैसे वाले ऐप और पासवर्ड वाली स्क्रीन नहीं पढ़ी जाती।" else "I do not read payment or password screens.")
        if (s.isBlank()) return speak(if (hi) "स्क्रीन पर कुछ पढ़ने लायक नहीं मिला।" else "I found nothing to read on screen.")
        if (!explain) return speak(s.take(700))
        if (prefs.key.isEmpty()) return speak("Iske liye app mein AI key daalein.")
        slow { try { ai.explain(s.take(6000)) } catch (e: Exception) { Bus.log(e.message ?: "AI error"); "AI se jawab nahi mila." } }
    }

    // ---------- Bolna ----------

    private fun speak(s: String) {
        if (s.isBlank()) { idle(); return }
        Bus.log("Piu: $s"); show(s)
        turn++
        val ask = s.trimEnd().endsWith("?")
        afterSpeech = { if (ask) { turn++; listen() } else idle() }
        val e = tts
        if (e == null || !ttsReady) { val my = turn; main.postDelayed({ if (my == turn) speechOver() }, 2500); return }
        val hindi = prefs.lang == "hi-IN" || s.any { it in '\u0900'..'\u097F' }
        e.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        e.setSpeechRate(prefs.speed / 10f); e.setPitch(prefs.pitch / 10f)
        if (e.speak(s, TextToSpeech.QUEUE_FLUSH, null, turn.toString()) != TextToSpeech.SUCCESS) speechOver()
    }

    private fun speechOver() { val f = afterSpeech; afterSpeech = null; f?.invoke() }

    private fun idle() {
        if (sos) { turn++; stt?.destroy(); stt = null; show("Madad bulayi ja rahi hai. Rokne ke liye tap karein"); return }
        turn++; busy = false; stopFind(); ringBack()
        stt?.destroy(); stt = null
        hide(); loud(); startWake()
    }

    // ---------- Neeche dikhne wala panel ----------

    private fun show(s: String) {
        Bus.status(s)
        if (!Settings.canDrawOverlays(this)) return
        panel?.let { it.text = s; return }
        val d = resources.displayMetrics.density
        val v = TextView(this)
        v.text = s; v.textSize = 18f; v.setTextColor(getColor(R.color.text)); v.setBackgroundResource(R.drawable.card)
        val p = (20 * d).toInt(); v.setPadding(p, p, p, p); v.maxLines = 8
        v.setOnClickListener { stopSos(); turn++; tts?.stop(); actions.clearPending(); idle() }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.BOTTOM; lp.y = (24 * d).toInt(); lp.horizontalMargin = 0.03f
        try { getSystemService(WindowManager::class.java).addView(v, lp); panel = v } catch (e: Exception) { }
    }

    private fun hide() { panel?.let { getSystemService(WindowManager::class.java).removeView(it) }; panel = null }

    override fun onDestroy() {
        dead = true; me = null; loud(); turn++; stopFind(); ringBack()
        main.removeCallbacksAndMessages(null)
        stopWake(); stt?.destroy(); tts?.shutdown(); hide(); pool.shutdownNow(); model?.close()
        Bus.status("Taiyaar")
        super.onDestroy()
    }
}
