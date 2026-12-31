package com.mera.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import java.util.Locale
import java.util.concurrent.Executors

/** Dil: wake word -> sunna -> samajhna -> karna -> bolna -> phir wake word */
class AssistantService : Service() {
    companion object {
        var me: AssistantService? = null
        const val LISTEN = "listen"
        const val TEXT = "text"
        const val WAKE = "wake"
        const val STOP = "stop"
        const val CHANNEL = "assistant"
        /** Awaaz ka engine app ke saath zinda rahta hai, har baar shuru karne ka intezaar nahi */
        private var tts: TextToSpeech? = null
        private var ttsReady = false
        private var spoken = ""
        /** Inke baad khud phir nahi sunna: doosri app khul gayi ya gaana chal raha hai */
        private val DONE = setOf("open_app", "youtube", "call", "sms", "whatsapp", "message_app", "navigate", "search", "media", "volume", "key", "tap", "type", "scroll", "settings", "event", "answer_call", "reject_call", "torch", "alarm", "timer")
        fun send(c: Context, action: String) {
            c.startForegroundService(Intent(c, AssistantService::class.java).setAction(action))
        }
        fun text(c: Context, s: String) { c.startForegroundService(Intent(c, AssistantService::class.java).setAction(TEXT).putExtra("text", s)) }
        fun channel(c: Context) = c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Assistant", NotificationManager.IMPORTANCE_LOW))
    }

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(3)
    private lateinit var prefs: Prefs
    private lateinit var ai: Ai
    private lateinit var actions: Actions

    private var model: Model? = null
    private var loading = false
    private var wakeRec: Recognizer? = null
    private var wakeMic: Ear? = null
    private var stt: SpeechRecognizer? = null
    private val ui by lazy { Overlay(this, object : OverlayEvents {
        override fun typed(s: String) = said(s)
        override fun typing() { if (!sos) { halt(); live = false } }
        override fun mic() { halt(); listen() }
        override fun live() { halt(); live = true; listen() }
        override fun screen() { halt(); this@AssistantService.screen(true) }
        override fun close() = shut()
        override fun shrink() { prefs.mini = true }
        override val mini get() = prefs.mini
        override fun tap() { if (sos || oldAlarm >= 0) shut() }
    }) }
    private var live = false      // lagatar baat: har jawab ke baad phir suno
    private var parts = 0         // abhi kitne vaakya bolne baaki hain
    private var streaming = false

    private var busy = false      // user se baat chal rahi hai
    private var dead = false
    private var turn = 0          // purane callbacks ko pehchanne ke liye
    private var afterSpeech: (() -> Unit)? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this); ai = Ai(prefs); actions = Actions(this) { if (busy) Bus.log("Piu: $it") else { busy = true; stopWake(); speak(it) } }; me = this
        channel(this)
        if (tts == null || !ttsReady) { spoken = ""; tts = TextToSpeech(applicationContext) { s -> ttsReady = s == TextToSpeech.SUCCESS; if (!ttsReady) tts = null } }
        pool.execute { warmApps(applicationContext) }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finished(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = finished(id)
        })
    }

    private fun finished(id: String?) { main.post { if (id?.substringBefore(":") == turn.toString() && --parts <= 0 && !streaming) speechOver() } }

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
            LISTEN -> { stopFind(); halt(); live = false; chatting = false; mute = 0; actions.clearPending(); listen() }
            TEXT -> { stopFind(); actions.clearPending(); said(i.getStringExtra("text") ?: "") }
            STOP -> { prefs.wake = false; stopSelf() }
            else -> if (!busy) startWake()
        }
        return START_NOT_STICKY
    }

    /** Jo bhi chal raha hai (sunna, sochna, bolna) roko */
    private fun halt() { turn++; streaming = false; parts = 0; afterSpeech = null; tts?.stop(); stt?.destroy(); stt = null; stopWake(); busy = true }
    private fun said(s: String) { halt(); if (s.isBlank()) idle() else { quiet(); heard(s) } }
    private fun shut() { stopSos(); halt(); live = false; actions.clearPending(); idle() }

    private fun first() = prefs.phrase.substringBefore(",").split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private fun note(): Notification {
        fun svc(a: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, AssistantService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(getString(R.string.app_name))
            .setContentText(if (prefs.wake) "\"${first()}\" boliye" else "Taiyaar").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Bolein", svc(LISTEN, 1)).build())
            .addAction(Notification.Action.Builder(null, "Band karein", svc(STOP, 2)).build())
            .build()
    }

    // ---------- Wake word (offline, Vosk) ----------

    private fun startWake() {
        stopWake()
        if (!prefs.wake) { Bus.status(Bus.HELLO); stopSelf(); return }
        if (model == null) { Bus.status("Wake word taiyaar ho raha hai..."); load(); return }
        val phrases = Wake.expand(prefs.phrase)
        val ok = hear(phrases + Wake.morning.drop(1)) { said ->
            if (busy) false
            else if (Wake.hit(said, Wake.morning.drop(1))) { turn++; busy = true; stopWake(); quiet(); heard("good morning"); true }
            else if (Wake.hit(said, phrases)) { turn++; live = false; listen(); true } else false
        }
        if (ok) Bus.status("\"${first()}\" boliye") else retryWake()
    }

    private fun load() {
        if (loading || model != null) return
        loading = true
        StorageService.unpack(this, "model", "model",
            { m -> loading = false; if (dead) m.close() else { model = m; if (!busy) startWake() } },
            { e -> loading = false; Bus.status("Wake word model nahi mila: ${e.message}") })
    }

    /** Piu bol rahi ho tab bhi "stop" ya "Hello Piu" sune (barge-in) */
    private fun barge() {
        val my = turn; if (model == null) return
        val phrases = Wake.expand(prefs.phrase)
        hear(phrases + listOf("stop", "okay stop")) { said ->
            if (my != turn) false else if (Wake.hit(said, phrases)) { halt(); listen(); true } else if (Wake.hit(said, listOf("stop"))) { shut(); true } else false
        }
    }

    private fun hear(list: List<String>, hit: (String) -> Boolean): Boolean {
        stopWake()
        val m = model ?: return false
        try {
            val words = JSONArray(); list.forEach { words.put(it) }; words.put("[unk]")
            val r = Recognizer(m, 16000f, words.toString()); wakeRec = r
            var ear: Ear? = null
            ear = Ear(r, getSystemService(AudioManager::class.java),
                { json -> main.post { if (wakeMic === ear) JSONObject(json).let { hit(it.optString("partial") + " " + it.optString("text")) } } },
                { main.post { if (wakeMic === ear) { stopWake(); if (!busy) retryWake() } } })
            wakeMic = ear
            if (ear.start()) return true
        } catch (e: Exception) { }
        stopWake(); return false
    }

    /** Mic kisi aur app ke paas ho to thodi der mein phir koshish */
    private fun retryWake() {
        Bus.status("Mic busy hai, phir koshish hogi")
        main.postDelayed({ if (!busy && prefs.wake) startWake() }, 5000)
    }

    private fun stopWake() {
        val w = wakeMic; wakeMic = null; w?.stop()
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
        ui.big(); sos = true; main.removeCallbacks(sosGo); main.postDelayed(sosGo, 12_000)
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
    private var oldMusic = -1
    /** Player focus maane ya na maane, sunte waqt gaana dheema ho */
    private fun hush() {
        val am = getSystemService(AudioManager::class.java)
        if (oldMusic >= 0 || !am.isMusicActive) return
        try { val v = am.getStreamVolume(AudioManager.STREAM_MUSIC); if (v > 1) { am.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0); oldMusic = v } } catch (e: SecurityException) { }
    }
    private fun unhush() {
        if (oldMusic < 0) return
        try { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, oldMusic, 0) } catch (e: SecurityException) { }
        oldMusic = -1
    }
    private fun quiet() { getSystemService(AudioManager::class.java).requestAudioFocus(focus) }
    private fun loud() { unhush(); getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus) }

    private var retried = -1
    private fun listen() {
        busy = true
        stopWake(); quiet()
        stt?.destroy(); stt = null
        val my = turn
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Is phone mein Google speech service nahi mili. Google app install ya enable karein."); return
        }
        if (prefs.wake) load(); pool.execute { ai.warm() }; Bus.status("Boliye..."); ui.listening(live)
        val s = SpeechRecognizer.createSpeechRecognizer(this)
        stt = s
        s.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(b: Bundle?) {
                if (my != turn) return
                val t = first(b)
                if (t.isNullOrBlank()) again() else heard(t)
            }
            override fun onPartialResults(b: Bundle?) { if (my == turn) first(b)?.ifBlank { null }?.let { Bus.status(it); ui.user(it); early(it, my) } }
            override fun onError(code: Int) {
                if (my != turn) return
                when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> again()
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
            override fun onRmsChanged(v: Float) { if (my == turn) ui.level(v) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        // Gaana rukne ka chhota sa mauka, phir suno
        main.postDelayed({ if (my == turn) hush() }, 350)
        s.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.lang)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L))
    }

    // Google "ho gaya" bole uska intezaar nahi: baat ruk gayi aur kaam saaf hai to turant karo
    private var lastPart = ""
    private fun early(s: String, my: Int) {
        if (s == lastPart) return
        lastPart = s
        val a = Commands.parse(s)
        val wait = when {
            a == null -> 1300L
            a.name in FAST -> 450L
            a.name in setOf("sms", "whatsapp", "message_app", "reply", "remember", "remind", "type", "emergency") -> 1900L
            else -> 800L
        }
        main.postDelayed({ if (my == turn && lastPart == s && stt != null) { turn++; stt?.destroy(); stt = null; heard(s) } }, wait)
    }
    private val FAST = setOf("open_app", "torch", "volume", "media", "key", "time", "date", "battery", "scroll", "stop", "answer_call", "reject_call")

    /** Baat chal rahi thi aur aap chup rahe: ek mauka aur, phir band */
    private var mute = 0
    private fun again() { if (chatting && mute < 1) { mute++; turn++; listen() } else { live = false; chatting = false; idle() } }
    private var chatting = false

    private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    // ---------- Samajhna aur karna ----------

    private fun heard(text: String) {
        lastPart = ""; mute = 0; unhush(); Bus.log("Aap: $text"); Bus.status(text); ui.user(text)
        val local = Commands.parse(text)
        if (sos) {
            // "haan" (rokna hai), "nahi", "cancel", "ruko": sab ka matlab rokna
            if (Commands.yes(text) != null || local?.name == "stop") { stopSos(); speak(if (prefs.lang == "hi-IN") "ठीक है, रोक दिया।" else "Okay, stopped.") } else idle()
            return
        }
        if (local?.name == "stop") { shut(); return }
        if (actions.hasPending()) actions.resolvePending(text)?.let { speak(it); return }
        when (local?.name) {
            "emergency" -> { startSos(); return }
            "find_phone" -> { findPhone(); return }
            "screen" -> { screen(local.a == "explain"); return }
            "morning", "weather" -> { slow { actions.run(local) }; return }
        }
        if (local != null) { val r = actions.run(local); speak(r, prefs.flow && local.name !in DONE); return }
        (actions.routine(text) ?: actions.recall(text))?.let { speak(it); return }
        if (prefs.key.isEmpty()) { speak(noKey()); return }
        think()
        stream({ alive, on -> ai.ask(text, alive, on) }) { a ->
            if (a.name in SLOW) slow { actions.run(a) } else speak(actions.run(a))
        }
    }

    private fun noKey() = if (prefs.lang == "hi-IN") "ये मुझे समझ नहीं आया। ऐसे बोलिए: राजू को कॉल करो। खुले सवालों के लिए सेटिंग में AI key डालिए।" else "I did not get that. Try: call Raju. For open questions, add an AI key in settings."
    private fun think() { Bus.status("Ek second..."); ui.thinking() }

    /** AI ka jawab aate-aate dikhao aur bolo. Phone ka kaam nikle to act() ko do. */
    private fun stream(call: (() -> Boolean, (String) -> Unit) -> Act, act: (Act) -> Unit) {
        val my = ++turn; val cut = Splitter(); parts = 0; streaming = true
        val got = { s: String -> main.post { if (my == turn) {
            val ready = cut.add(s)
            if (cut.action == false) { ui.answer(cut.all.toString().trim()); ready.forEach { say(it) } }
        } }; Unit }
        pool.execute {
            val r = try { Result.success(call({ my == turn }, got)) } catch (e: Exception) { Result.failure(e) }
            main.post { if (my == turn) {
                streaming = false
                val a = r.getOrNull()
                if (a != null && a.name != "none") { parts = 0; act(a) }
                else if (a != null && cut.action == false) {
                    val full = cut.all.toString().trim(); mute = 0; Bus.log("Piu: $full"); Bus.status(full); ui.answer(full)
                    cut.end().forEach { say(it) }; after(full, prefs.flow); if (parts <= 0) wait(full)
                } else if (a != null) speak(actions.run(a))
                else if (cut.action == false && cut.all.isNotBlank()) { after(""); if (parts <= 0) speechOver() }
                else { val e = r.exceptionOrNull(); Bus.log(e?.message ?: "AI error"); speak(why(e)) }
            } }
        }
    }

    private fun why(e: Throwable?): String {
        val hi = prefs.lang == "hi-IN"
        return when ((e as? AiError)?.code) {
            400, 401, 403 -> if (hi) "AI key सही नहीं लग रही। सेटिंग में जांच लीजिए।" else "The AI key does not look right. Check it in settings."
            404 -> if (hi) "ये AI मॉडल नहीं मिला। सेटिंग में मॉडल का नाम खाली कर दीजिए।" else "That AI model was not found. Clear the model name in settings."
            429 -> if (hi) "AI की फ्री लिमिट अभी पूरी हो गई है। थोड़ी देर बाद कोशिश कीजिए।" else "The AI limit is used up for now. Try again later."
            null -> if (hi) "AI तक पहुंच नहीं हो पाई। इंटरनेट देख लीजिए।" else "I could not reach the AI. Check the internet."
            else -> if (hi) "AI अभी व्यस्त है। फिर से कोशिश कीजिए।" else "The AI is busy. Please try again."
        }
    }

    private val SLOW = setOf("morning", "weather")

    private fun slow(f: () -> String) {
        think(); val my = turn
        pool.execute { val r = f(); main.post { if (my == turn) speak(r) } }
    }

    private fun screen(explain: Boolean) {
        val hi = prefs.lang == "hi-IN"
        val ts = TouchService.me ?: return speak(actions.noTouch())
        val s = ts.read() ?: return speak(if (hi) "पैसे वाले ऐप और पासवर्ड वाली स्क्रीन नहीं पढ़ी जाती।" else "I do not read payment or password screens.")
        if (s.isBlank() && !explain) return speak(if (hi) "स्क्रीन पर कुछ पढ़ने लायक नहीं मिला।" else "I found nothing to read on screen.")
        if (!explain) return speak(s.take(700))
        if (prefs.key.isEmpty()) return speak(if (hi) "स्क्रीन समझाने के लिए सेटिंग में AI key डालनी होगी।" else "Add an AI key in settings so I can explain the screen.")
        // Panel hataakar screenshot, taaki Piu khud beech mein na aaye
        ui.vanish(true); val my = turn
        main.postDelayed({ if (my == turn) ts.shot { jpg -> if (my == turn) {
            ui.vanish(false); think()
            stream({ alive, on -> Act("none", say = ai.explain(s.take(6000), jpg, alive, on)) }) { idle() }
        } else ui.vanish(false) } else ui.vanish(false) }, 250)
    }

    // ---------- Bolna ----------

    private fun speak(s: String, chat: Boolean = false) {
        if (s.isBlank()) { idle(); return }
        Bus.log("Piu: $s"); Bus.status(s); ui.answer(s)
        turn++; streaming = false; parts = 0; tts?.stop()
        after(s, chat); say(s); if (parts <= 0) wait(s)
    }

    /** Bolne ke baad: sawaal ho ya lagatar baat ho to suno, warna thodi der dikhakar band */
    private fun after(s: String, chat: Boolean = false) {
        val ask = s.trimEnd().endsWith("?")
        afterSpeech = {
            chatting = ask || ((live || chat) && s.isNotEmpty())
            if (chatting) { turn++; listen() }
            else { ui.quiet(); if (!sos) loud(); val my = turn; main.postDelayed({ if (my == turn) idle() }, if (ui.small) 900 else if (s.length > 120) 6000 else 3000) }
        }
        val my = turn
        if (s.length > 60) main.postDelayed({ if (my == turn && afterSpeech != null) barge() }, 400)
    }

    /** Awaaz na ho to padhne ka samay do */
    private fun wait(s: String) { val my = turn; main.postDelayed({ if (my == turn) speechOver() }, (1500L + s.length * 40).coerceAtMost(8000)) }

    private fun say(s: String) {
        val e = tts; if (e == null || !ttsReady) { ui.big(); return }   // bol na paye to likhkar dikhao
        val hindi = prefs.lang == "hi-IN" || s.any { it in '\u0900'..'\u097F' }
        val how = "$hindi ${prefs.speed} ${prefs.pitch}"
        if (how != spoken) {
            e.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
            e.setSpeechRate(prefs.speed / 10f); e.setPitch(prefs.pitch / 10f); spoken = how
        }
        if (e.speak(s, TextToSpeech.QUEUE_ADD, null, "$turn:${s.hashCode()}") == TextToSpeech.SUCCESS) parts++
    }

    private fun speechOver() { val f = afterSpeech; afterSpeech = null; f?.invoke() }

    private fun idle() {
        if (sos) { turn++; stt?.destroy(); stt = null; show("Madad bulayi ja rahi hai. Rokne ke liye tap karein"); return }
        turn++; busy = false; stopFind(); ringBack()
        stt?.destroy(); stt = null
        hide(); loud(); startWake()
    }

    // ---------- Neeche dikhne wala panel ----------

    private fun show(s: String) { Bus.status(s); ui.big(); ui.answer(s, false) }
    private fun hide() = ui.hide()

    override fun onDestroy() {
        dead = true; me = null; loud(); turn++; stopFind(); ringBack()
        main.removeCallbacksAndMessages(null)
        stopWake(); stt?.destroy(); tts?.stop(); hide(); pool.shutdownNow(); model?.close()
        Bus.status(Bus.HELLO)
        super.onDestroy()
    }
}
