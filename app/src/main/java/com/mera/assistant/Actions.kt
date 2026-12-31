package com.mera.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.icu.text.Transliterator
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App ke naam ek baar padhkar yaad; har baar padhne mein ek-do second lagte the */
@Volatile private var apps: Map<String, String>? = null
fun readApps(c: Context): Map<String, String> {
    val pm = c.packageManager; val tr = Transliterator.getInstance("Any-Latin; Latin-ASCII")
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .associate { tr.transliterate(it.loadLabel(pm).toString()) to it.activityInfo.packageName }.also { apps = it }
}
fun warmApps(c: Context) { if (apps == null) readApps(c) }

/** Phone par asli kaam. do() bolne wala jawab lautata hai. */
class Actions(private val c: Context, private val later: (String) -> Unit) {
    /** Piu ne kuch poocha ho to agla jawab yahan aata hai. null = jawab samajh nahi aaya */
    private var pending: ((String) -> String?)? = null
    private val latin = Transliterator.getInstance("Any-Latin; Latin-ASCII")
    private val hi get() = Prefs(c).lang == "hi-IN"

    private fun t(h: String, e: String) = if (hi) h else e

    private val full = c.resources.getBoolean(R.bool.full)
    private fun lite() = t("ये काम लाइट वर्जन में नहीं है।", "This is not in the Lite version.")
    fun noTouch() = if (full) t("पहले ऐप में बटन 5 से स्क्रीन कंट्रोल चालू कीजिए।", "Turn on screen control with button 5 first.") else lite()

    fun hasPending() = pending != null

    fun resolvePending(text: String): String? {
        val p = pending ?: return null
        pending = null
        return try { p(text) } catch (e: Exception) { t("ये काम नहीं हो पाया।", "That did not work.") }
    }

    private fun confirm(q: String, f: () -> String): String {
        pending = { when (Commands.yes(it)) { true -> f(); false -> t("ठीक है, नहीं भेजा।", "Okay, not sent."); null -> null } }
        return q
    }

    /** Naya message padhkar sunao aur jawab poocho */
    fun announce(m: Incoming): String {
        pending = { s ->
            when (Commands.yes(s)) {
                true -> reply(m, "")
                false -> t("ठीक है।", "Okay.")
                null -> if (Commands.parse(s) == null) reply(m, s) else null
            }
        }
        return t("${m.who} का मैसेज: ${m.text}. क्या जवाब दूं?", "Message from ${m.who}: ${m.text}. What should I reply?")
    }

    private fun reply(m: Incoming, s: String): String {
        if (s.isBlank()) { pending = { reply(m, it) }; return t("क्या लिखूं?", "What should I say?") }
        return confirm(t("${m.who} को भेजूं: $s?", "Send to ${m.who}: $s?")) { m.reply(c, s); t("भेज दिया।", "Sent.") }
    }

    private fun touch(f: (TouchService) -> String): String =
        TouchService.me?.let(f) ?: noTouch()

    private fun why(r: String?) = when (r) {
        null -> ""
        "money" -> t("पैसे वाले ऐप और पासवर्ड में टच बंद है।", "I do not touch payment apps or passwords.")
        else -> t("स्क्रीन पर वो नहीं मिला।", "I could not find that on screen.")
    }

    fun recall(text: String): String? = Recall.find(text, Prefs(c).notes)

    fun routine(text: String): String? {
        val steps = Routine.find(text, Prefs(c).routines) { latin.transliterate(it) } ?: return null
        // Message bhejna poochkar hota hai, isliye wo yahan nahi chalta
        val skip = setOf("sms", "whatsapp", "message_app", "reply", "read_message", "emergency", "find_phone", "stop", "screen")
        val bad = ArrayList<String>()
        for (s in steps) { val a = Commands.parse(s); if (a == null || a.name in skip) bad.add(s) else run(a) }
        return if (bad.isEmpty()) t("हो गया।", "Done.") else t("ये नहीं हुआ: ", "These did not run: ") + bad.joinToString(", ")
    }

    fun callIn(who: String): String {
        pending = { s ->
            val u = Commands.clean(s); val y = Commands.yes(s)
            when {
                y == false || Regex("kaat|kat do|cut|reject|काट|कट").containsMatchIn(u) -> ring(false)
                y == true || Regex("utha|receive|उठा").containsMatchIn(u) -> ring(true)
                else -> null
            }
        }
        return t("$who का कॉल है, उठाऊं?", "$who is calling. Shall I answer?")
    }

    private fun spoken(at: java.time.LocalDateTime): String {
        val d = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), at.toLocalDate())
        val day = when (d) { 0L -> t("आज", "today"); 1L -> t("कल", "tomorrow"); 2L -> t("परसों", "the day after tomorrow")
            else -> at.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", if (hi) Locale("hi", "IN") else Locale.ENGLISH)) }
        val h = at.hour; val h12 = if (h % 12 == 0) 12 else h % 12
        val clock = if (at.minute == 0) "$h12" else "$h12:%02d".format(Locale.US, at.minute)
        val part = when (h) { in 4..11 -> "सुबह"; in 12..15 -> "दोपहर"; in 16..19 -> "शाम"; else -> "रात" }
        return t("$day $part $clock बजे", "$day at $clock ${if (h < 12) "AM" else "PM"}")
    }

    private fun remind(x: Act): String {
        val (at, what) = if (x.b.isNotBlank()) java.time.LocalDateTime.parse(x.b) to x.a else Remind.parse(x.a, java.time.LocalDateTime.now())
        if (at == null) { pending = { s -> if (Remind.parse(s, java.time.LocalDateTime.now()).first == null) null else remind(Act("remind", "$what $s")) }
            return t("कितने बजे याद दिलाऊं?", "What time should I remind you?") }
        if (what.isBlank()) { pending = { s -> remind(Act("remind", s, at.toString())) }; return t("क्या याद दिलाना है?", "What should I remind you about?") }
        if (!at.isAfter(java.time.LocalDateTime.now())) return t("वो समय निकल चुका है।", "That time has passed.")
        Reminders.add(c, at, what)
        return t("ठीक है, ${spoken(at)} याद दिलाया जाएगा: $what।", "Okay, reminder set for ${spoken(at)}: $what.")
    }

    private fun morning(): String {
        val d = Daily(c)
        val out = arrayListOf(t("गुड मॉर्निंग!", "Good morning!"), perform(Act("date")), perform(Act("time")))
        d.weather(hi)?.let { out.add(it) }
        val todo = d.today()
        out.add(if (todo.isEmpty()) t("आज के लिए कोई काम नहीं लिखा है।", "Nothing on your list today.") else t("आज के काम: ", "Today: ") + todo.joinToString(", ") + ".")
        val from = synchronized(MessageListener.senders) { MessageListener.senders.toList().also { MessageListener.senders.clear() } }
        if (from.isNotEmpty()) out.add(t("मैसेज आए हैं: ", "Messages from: ") + from.takeLast(5).joinToString(", ") + ".")
        return out.joinToString(" ")
    }

    /** Background thread par. SMS sabko, phir pehle number par call. */
    fun emergency(): String {
        val nums = Prefs(c).sosNumbers
        if (nums.isEmpty()) {
            go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "112", null)))
            return t("इमरजेंसी नंबर नहीं डाले गए हैं। 112 सामने है, कॉल दबाइए।", "No emergency numbers are saved. 112 is on screen, tap call.")
        }
        var sent = 0
        if (c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            val l = Daily(c).place(8)
            val where = if (l == null) "Location nahi mil payi." else {
                val mins = (System.currentTimeMillis() - l.time) / 60000
                "Meri location${if (mins > 5) " ($mins minute purani)" else ""}: https://maps.google.com/?q=%.5f,%.5f".format(Locale.US, l.latitude, l.longitude)
            }
            for (n in nums) try { sms(n, "Mujhe madad chahiye! $where"); sent++ } catch (e: Exception) { }
        }
        val can = c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        go(Intent(if (can) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", nums[0], null)))
        return if (sent > 0) t("$sent लोगों को मैसेज भेज दिया, कॉल लग रही है।", "Messaged $sent people, calling now.")
        else t("मैसेज नहीं जा पाया, कॉल लग रही है।", "The message could not be sent, calling now.")
    }

    fun clearPending() { pending = null }

    fun run(x: Act): String = try { perform(x) } catch (e: Exception) {
        t("ये काम नहीं हो पाया। ", "That did not work. ") + (e.message ?: "")
    }

    private fun perform(x: Act): String {
        if (!full && x.name in setOf("reply", "read_message", "busy", "read_mode")) return lite()
        when (x.name) {
            "call", "sms", "whatsapp" -> return contact(x)
            "alarm" -> {
                val (h, m) = x.a.split(":").map { it.toInt() }
                go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                val part = if (hi) (when (h) { in 4..11 -> "सुबह"; in 12..15 -> "दोपहर"; in 16..19 -> "शाम"; else -> "रात" }) else if (h < 12) "AM" else "PM"
                val h12 = if (h % 12 == 0) 12 else h % 12
                val clock = if (m == 0) "$h12" else "$h12:%02d".format(Locale.US, m)
                return t("$part $clock बजे का अलार्म लगा दिया।", "Alarm set for $clock $part.")
            }
            "timer" -> {
                val s = x.a.toInt()
                go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, s).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                return t("टाइमर शुरू।", "Timer started.")
            }
            "open_app" -> return openApp(x.a)
            "torch" -> {
                val cm = c.getSystemService(CameraManager::class.java)
                val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                    ?: return t("इस फोन में टॉर्च नहीं है।", "This phone has no torch.")
                cm.setTorchMode(id, x.a != "off")
                return if (x.a != "off") t("टॉर्च चालू।", "Torch on.") else t("टॉर्च बंद।", "Torch off.")
            }
            "volume" -> {
                val am = c.getSystemService(AudioManager::class.java)
                val d = when (x.a) { "down" -> AudioManager.ADJUST_LOWER; "mute" -> AudioManager.ADJUST_MUTE; else -> AudioManager.ADJUST_RAISE }
                repeat(if (x.a == "mute") 1 else 3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, AudioManager.FLAG_SHOW_UI) }
                return t("ठीक है।", "Okay.")
            }
            "media" -> {
                val k = when (x.a) {
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY
                }
                val am = c.getSystemService(AudioManager::class.java)
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
                return ""
            }
            "message_app" -> return messageApp(x)
            "talk" -> return when (x.a) {
                "hello" -> t("नमस्ते! बताइए, क्या करना है?", "Hello! What can I do for you?")
                "how" -> t("मैं बढ़िया हूं! बताइए, क्या करना है?", "I am great! What can I do for you?")
                "who" -> t("मैं पीयू हूं, आपकी असिस्टेंट।", "I am Piu, your assistant.")
                else -> t("खुशी हुई मदद करके।", "Happy to help.")
            }
            "morning" -> return morning()
            "weather" -> return Daily(c).weather(hi) ?: t("मौसम नहीं मिल पाया। लोकेशन और इंटरनेट चालू कीजिए।", "I could not get the weather. Turn on location and internet.")
            "remind" -> return remind(x)
            "reminders" -> {
                val l = Reminders.list(c).sortedBy { it.at }.take(5)
                return if (l.isEmpty()) t("कोई रिमाइंडर नहीं है।", "No reminders.") else l.joinToString(". ") {
                    spoken(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.at), java.time.ZoneId.systemDefault())) + ": " + it.text } + "."
            }
            "clear_reminders" -> {
                pending = { if (Commands.yes(it) == true) { Reminders.clear(c); t("सब हटा दिए।", "All removed.") } else t("ठीक है, रहने दिए।", "Okay, kept them.") }
                return t("सारे रिमाइंडर हटा दूं?", "Remove all reminders?")
            }
            "remember" -> { val p = Prefs(c); p.notes = p.notes + x.a; return t("याद रख लिया।", "I will remember that.") }
            "notes" -> return Prefs(c).notes.takeLast(8).joinToString(". ").ifEmpty { t("अभी कुछ याद नहीं रखवाया है।", "Nothing saved yet.") }
            "forget" -> {
                val p = Prefs(c); val w = x.a.split(" ")
                val hit = p.notes.filter { n -> w.all { " $n ".contains(" $it ") } }
                if (hit.isEmpty()) return t("ऐसा कुछ याद नहीं है।", "I have nothing like that.")
                p.notes = p.notes - hit.toSet(); return t("भुला दिया: ", "Forgotten: ") + hit.joinToString(", ")
            }
            "busy" -> {
                val p = Prefs(c); p.busy = x.a == "on"; MessageListener.freshBusy()
                return when {
                    x.a != "on" -> t("ठीक है, अब अपने आप जवाब नहीं जाएगा।", "Okay, automatic replies are off.")
                    p.busyNames.isBlank() -> t("बिजी मोड चालू। जवाब किसे जाए, उनके नाम ऐप में लिख दीजिए।", "Busy mode on. Add names in the app for automatic replies.")
                    else -> t("बिजी मोड चालू। इन्हें जवाब जाएगा: ", "Busy mode on. Replying to: ") + p.busyNames
                }
            }
            "read_mode" -> { Prefs(c).read = x.a == "on"; return t("ठीक है।", "Okay.") }
            "speed" -> { val p = Prefs(c); p.speed += if (x.a == "up") 2 else -2; return t("अब ऐसे बोलूं तो ठीक है।", "This is my new speed.") }
            "youtube" -> return play(x.a)
            "reply" -> return MessageListener.last?.let { reply(it, x.a) } ?: t("कोई नया मैसेज नहीं है।", "There is no recent message.")
            "read_message" -> return MessageListener.last?.let { announce(it) } ?: t("कोई नया मैसेज नहीं है।", "There is no recent message.")
            "answer_call", "reject_call" -> return ring(x.name == "answer_call")
            "tap" -> return touch { why(it.tap(x.a) { s -> latin.transliterate(s) }) }
            "type" -> return touch { why(it.type(x.a)) }
            "scroll" -> return touch { if (it.scroll(x.a == "up")) "" else why("missing") }
            "key" -> return touch { if (it.key(x.a)) "" else t("नहीं हो पाया।", "That did not work.") }
            "search" -> { view("https://www.google.com/search?q=" + Uri.encode(x.a)); return x.say.ifBlank { t("ये मिला।", "Here is what I found.") } }
            "navigate" -> { view("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(x.a)); return t("ये रहा रास्ता।", "Showing directions.") }
            "battery" -> {
                val p = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                return t("बैटरी $p प्रतिशत है।", "Battery is at $p percent.")
            }
            "time" -> { val s = SimpleDateFormat("h:mm", Locale.US).format(Date()); return t("अभी $s बजे हैं।", "It is $s.") }
            "date" -> return t("आज ", "Today is ") + SimpleDateFormat("EEEE, d MMMM yyyy", if (hi) Locale("hi", "IN") else Locale.ENGLISH).format(Date()) + t(" है।", ".")
            "event" -> {
                val at = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(x.b)!!.time
                go(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, x.a).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at))
                return t("कैलेंडर खोल दिया है, सेव दबा दीजिए।", "Calendar is open, tap save.")
            }
            "settings" -> {
                go(Intent(when (x.a) {
                    "wifi" -> Settings.Panel.ACTION_WIFI; "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS; "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS; else -> Settings.ACTION_SETTINGS
                }))
                return t("सेटिंग खोल दी है।", "Settings are open.")
            }
            else -> return x.say.ifBlank { t("समझ नहीं आया।", "I did not get that.") }
        }
    }

    private fun contact(x: Act): String {
        val digits = x.a.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && x.a.none { it.isLetter() }) return reach(x, x.a, digits)
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return t("पहले ऐप में कॉन्टैक्ट की अनुमति दीजिए।", "Allow contacts in the app first.")
        val book = LinkedHashMap<String, String>()
        val f = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        c.contentResolver.query(f, arrayOf("display_name", "data1"), null, null, "is_super_primary DESC")?.use { q ->
            while (q.moveToNext()) {
                val n = q.getString(0) ?: continue; val d = q.getString(1) ?: continue
                if (n !in book) book[n] = d
            }
        }
        // Hindi mein likhe naam bhi milein
        val byLatin = book.keys.groupBy { latin.transliterate(it) }
        val m = Match.best(latin.transliterate(x.a), byLatin.keys)
        return when {
            m.isEmpty() -> t("${x.a} नाम का कॉन्टैक्ट नहीं मिला।", "No contact named ${x.a}.")
            m.size == 1 -> { val n = byLatin.getValue(m[0])[0]; reach(x, n, book.getValue(n)) }
            else -> {
                val few = m.take(4)
                pending = { s -> Match.best(latin.transliterate(s), few).let { if (it.size == 1) contact(x.copy(a = it[0])) else null } }
                t("किसे? ", "Which one? ") + few.joinToString(t(" या ", " or ")) + "?"
            }
        }
    }

    private fun reach(x: Act, name: String, number: String): String {
        val tel = number.filter { it.isDigit() || it == '+' }
        when (x.name) {
            "call" -> {
                val can = c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                go(Intent(if (can) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", tel, null)))
                return t("$name को कॉल लग रही है।", "Calling $name.")
            }
            else -> {
                if (x.b.isBlank()) { pending = { reach(x.copy(b = it), name, number) }; return t("$name को क्या लिखूं?", "What should I say to $name?") }
                return confirm(t("$name को भेजूं: ${x.b}?", "Send to $name: ${x.b}?")) { if (x.name == "sms") sms(tel, x.b) else whatsapp(tel, x.b) }
            }
        }
    }

    private fun sms(tel: String, s: String): String {
        if (c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            @Suppress("DEPRECATION") val sm = SmsManager.getDefault()
            sm.sendMultipartTextMessage(tel, null, sm.divideMessage(s), null, null)
            return t("भेज दिया।", "Sent.")
        }
        go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", tel, null)).putExtra("sms_body", s))
        return t("मैसेज तैयार है, भेजें दबा दीजिए।", "The message is ready, tap send.")
    }

    private fun whatsapp(tel: String, s: String): String {
        var n = tel.removePrefix("+")
        if (n.length == 11 && n.startsWith("0")) n = n.drop(1)
        if (n.length == 10) n = "91$n"
        view("https://wa.me/$n?text=" + Uri.encode(s))
        val hand = t("मैसेज तैयार है, भेजें दबा दीजिए।", "The message is ready, tap send.")
        val ts = TouchService.me ?: return hand
        ts.sendIn("com.whatsapp") { ok -> later(if (ok) t("भेज दिया।", "Sent.") else hand) }
        return ""
    }

    private fun play(q: String): String {
        if (TouchService.me == null) try {
            // YouTube Music gaana khud chala deta hai, screen control ke bina
            go(Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage("com.google.android.apps.youtube.music")
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(android.app.SearchManager.QUERY, q))
            return ""
        } catch (e: Exception) { }
        val yt = "com.google.android.youtube"
        val app = Intent(Intent.ACTION_SEARCH).setPackage(yt).putExtra("query", q)
        try { go(app) } catch (e: Exception) {
            view("https://www.youtube.com/results?search_query=" + Uri.encode(q)); return t("यूट्यूब पर खोज दिया।", "Here it is on YouTube.")
        }
        val ts = TouchService.me ?: return t("यूट्यूब पर गाना सामने है, टैप कर दीजिए।", "The song is on YouTube, please tap it.")
        ts.playFirst { ok -> if (!ok) later(t("गाना सामने है, टैप कर दीजिए।", "The song is on screen, please tap it.")) }
        return ""
    }

    @Suppress("DEPRECATION")
    private fun ring(answer: Boolean): String {
        if (c.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED)
            return t("पहले ऐप में बटन 1 से कॉल की अनुमति दीजिए।", "Allow calls with button 1 first.")
        val tm = c.getSystemService(TelecomManager::class.java)
        if (answer) tm.acceptRingingCall() else tm.endCall()
        return ""
    }

    /** App ka naam aur package */
    private fun findApp(q: String): Pair<String, String>? {
        fun look(m: Map<String, String>) = Match.best(latin.transliterate(q), m.keys).minByOrNull { it.length }?.let { it to m.getValue(it) }
        val old = apps
        return old?.let { look(it) }?.takeIf { c.packageManager.getLaunchIntentForPackage(it.second) != null } ?: look(readApps(c))
    }

    private fun openApp(q: String): String {
        val (name, pkg) = findApp(q) ?: return t("$q ऐप नहीं मिला।", "I could not find $q.")
        go(c.packageManager.getLaunchIntentForPackage(pkg) ?: return t("$q नहीं खुला।", "$q did not open."))
        return t("$name खुल रहा है।", "Opening $name.")
    }

    private fun messageApp(x: Act): String {
        val (app, pkg) = findApp(x.app) ?: return t("${x.app} ऐप नहीं मिला।", "I could not find ${x.app}.")
        if (pkg.startsWith("com.whatsapp")) return contact(x.copy(name = "whatsapp"))
        val ts = touchOrNull() ?: return noTouch()
        if (ts.isMoney(pkg) || ts.isMoney(app)) return why("money")
        if (x.b.isBlank()) { pending = { messageApp(x.copy(b = it)) }; return t("${x.a} को क्या लिखूं?", "What should I say to ${x.a}?") }
        return confirm(t("$app पर ${x.a} को भेजूं: ${x.b}?", "Send to ${x.a} on $app: ${x.b}?")) {
            try {
                go(Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, x.b))
                ts.shareTo(pkg, latin.transliterate(x.a), { s -> latin.transliterate(s) }) { ok ->
                    later(if (ok) t("भेज दिया।", "Sent.") else t("नाम पक्का नहीं मिला। स्क्रीन पर चुनकर भेज दीजिए।", "I was not sure of the name. Please pick it on screen and send."))
                }
                ""
            } catch (e: android.content.ActivityNotFoundException) {
                openApp(x.app); t("$app सीधे मैसेज नहीं लेता, ऐप खोल दिया है।", "$app does not accept messages directly, so I opened it.")
            }
        }
    }

    private fun touchOrNull() = TouchService.me

    private fun view(u: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    private fun go(i: Intent) = c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
