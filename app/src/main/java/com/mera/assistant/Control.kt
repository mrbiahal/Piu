package com.mera.assistant

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Screen par ungli ka kaam: tap, scroll, likhna, home/back. Screen ka text kahin bheja nahi jata. */
class TouchService : AccessibilityService() {
    companion object {
        var me: TouchService? = null
        private val PLAY = Regex("play video|वीडियो चला", RegexOption.IGNORE_CASE)
        private val AD = Regex("sponsored|\\bad\\b|प्रायोजित|विज्ञापन", RegexOption.IGNORE_CASE)
        private val SEND = Regex("^(send|भेजें)$", RegexOption.IGNORE_CASE)
        // Paise wali apps mein Piu kabhi tap ya type nahi karegi
        private val MONEY = Regex("bank|upi|paisa|phonepe|paytm|bhim|wallet|cred|\\bpay\\b|mobikwik|nbu", RegexOption.IGNORE_CASE)
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { me = this; Thread { try { warmApps(applicationContext) } catch (e: Exception) { } }.start() }
    override fun onUnbind(i: Intent?): Boolean { me = null; return super.onUnbind(i) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun all(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || out.size > 3000) return
            out.add(n); for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root); return out
    }

    private fun press(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null) { if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK); n = n.parent }
        return false
    }

    /** App khulne tak baar baar dekho, mile to tap karo */
    private fun wait(pkg: String, delay: Long, tries: Int, done: (Boolean) -> Unit, find: (List<AccessibilityNodeInfo>) -> AccessibilityNodeInfo?) {
        main.postDelayed({
            val root = rootInActiveWindow
            val node = if (root?.packageName?.toString()?.startsWith(pkg) == true) find(all(root)) else null
            if (node != null && press(node)) done(true)
            else if (tries > 1) wait(pkg, 500, tries - 1, done, find)
            else done(false)
        }, delay)
    }

    fun playFirst(done: (Boolean) -> Unit) = wait("com.google.android.youtube", 2500, 16, done) { l ->
        l.firstOrNull { val d = it.contentDescription?.toString() ?: ""; PLAY.containsMatchIn(d) && !AD.containsMatchIn(d) }
    }

    fun isMoney(s: String) = MONEY.containsMatchIn(s)

    fun sendIn(pkg: String, done: (Boolean) -> Unit) = wait(pkg, 1200, 16, done) { l ->
        l.firstOrNull { it.viewIdResourceName?.endsWith(":id/send") == true }
            ?: l.firstOrNull { SEND.matches(it.contentDescription?.toString() ?: "") }
    }

    /** Kisi app ki share list mein naam dhoondho, chuno, Send dabao. Ek hi pakka naam mile tabhi. */
    fun shareTo(pkg: String, name: String, latin: (String) -> String, done: (Boolean) -> Unit) {
        val no = { ok: Boolean, next: () -> Unit -> if (ok) next() else done(false) }
        wait(pkg, 2000, 14, { a -> no(a) {
            main.postDelayed({
                val box = all(rootInActiveWindow).firstOrNull { it.isEditable }
                val b = Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name)
                if (box == null || !box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) done(false)
                else wait(pkg, 2500, 8, { p -> no(p) { sendIn(pkg, done) } }) { l ->
                    val m = l.filter { !it.isEditable && it.isVisibleToUser && it.text != null }.groupBy { latin(it.text.toString()) }
                    val hit = m.keys.filter { Match.score(latin(name), it) >= 0.9 }
                    if (hit.size == 1) m.getValue(hit[0])[0] else null
                }
            }, 900)
        } }) { l -> l.firstOrNull { it.isEditable } }
    }

    private fun money(): Boolean {
        val p = rootInActiveWindow?.packageName?.toString() ?: return false
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (e: Exception) { "" }
        return MONEY.containsMatchIn(p) || MONEY.containsMatchIn(label)
    }

    /** null = ho gaya, warna wajah */
    fun tap(label: String, latin: (String) -> String): String? {
        if (money()) return "money"
        val m = LinkedHashMap<String, AccessibilityNodeInfo>()
        for (n in all(rootInActiveWindow)) {
            val s = (n.text ?: n.contentDescription)?.toString() ?: continue
            if (s.length in 1..60 && n.isVisibleToUser) m.putIfAbsent(latin(s), n)
        }
        val best = Match.best(latin(label), m.keys).minByOrNull { it.length } ?: return "missing"
        return if (press(m.getValue(best))) null else "missing"
    }

    /** Screen ka text; paise wali app ya password dikhe to null */
    fun read(): String? {
        if (money()) return null
        val l = all(rootInActiveWindow).filter { it.isVisibleToUser }
        if (l.any { it.isPassword }) return null
        return l.mapNotNull { (it.text ?: it.contentDescription)?.toString()?.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(". ")
    }

    /** Screenshot JPEG, base64. Jo app mana kare (bank wagairah) uska null. */
    fun shot(done: (String?) -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 30 || money()) { done(null); return }
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    val s = try {
                        val hard = android.graphics.Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)!!
                        val soft = hard.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        val k = minOf(1f, 1280f / maxOf(soft.width, soft.height))
                        val small = android.graphics.Bitmap.createScaledBitmap(soft, (soft.width * k).toInt(), (soft.height * k).toInt(), true)
                        val o = java.io.ByteArrayOutputStream(); small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, o)
                        android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP)
                    } catch (e: Exception) { null } finally { r.hardwareBuffer.close() }
                    done(s)
                }
                override fun onFailure(code: Int) = done(null)
            })
        } catch (e: Exception) { done(null) }
    }

    fun type(s: String): String? {
        if (money()) return "money"
        val n = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "missing"
        if (n.isPassword) return "money"
        val b = Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s)
        return if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) null else "missing"
    }

    fun scroll(up: Boolean): Boolean {
        val n = all(rootInActiveWindow).firstOrNull { it.isScrollable } ?: return false
        return n.performAction(if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    fun key(k: String): Boolean = performGlobalAction(when (k) {
        "back" -> GLOBAL_ACTION_BACK
        "recents" -> GLOBAL_ACTION_RECENTS
        "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
        "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
        "lock" -> GLOBAL_ACTION_LOCK_SCREEN
        else -> GLOBAL_ACTION_HOME
    })
}

class Incoming(val key: String, val who: String, val text: String, private val action: Notification.Action) {
    fun reply(c: Context, s: String) {
        val inputs = action.remoteInputs
        val b = Bundle(); for (r in inputs) b.putCharSequence(r.resultKey, s)
        val i = Intent(); RemoteInput.addResultsToIntent(inputs, i, b)
        action.actionIntent.send(c, 0, i)
    }
}

/** Naye message pakadta hai. Message sirf bolkar sunaya jata hai, AI ko nahi bheja jata. */
class MessageListener : NotificationListenerService() {
    companion object { var last: Incoming? = null
        val senders = LinkedHashSet<String>()
        private val replied = HashSet<String>()
        fun freshBusy() = replied.clear()
        private var ringing = ""
    }

    private val latin by lazy { android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII") }

    /** Dialer ki "call aa raha hai" notification se naam */
    private fun ring(s: StatusBarNotification, n: Notification) {
        val am = getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_RINGTONE || ringing == s.key || !Prefs(this).read || Prefs(this).busy) return
        val who = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        ringing = s.key
        Handler(Looper.getMainLooper()).post { AssistantService.me?.ringing(who) }
    }

    override fun onNotificationRemoved(s: StatusBarNotification?) { if (s?.key == ringing) ringing = "" }

    override fun onNotificationPosted(s: StatusBarNotification?) {
        val n = s?.notification ?: return
        if (n.category == Notification.CATEGORY_CALL) {
            if (s.packageName == getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage) ring(s, n)
            return
        }
        if (s.packageName == packageName || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val x = n.extras
        if (x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) return
        val act = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: return
        val who = x.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        val old = last
        val m = Incoming(s.key, who, text, act)
        last = m
        if (old != null && old.key == m.key && old.text == m.text) return
        synchronized(senders) { senders.add(who) }
        val prefs = Prefs(this)
        if (prefs.busy) {
            val chosen = prefs.busyNames.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val w = latin.transliterate(who)
            if (w !in replied && chosen.any { Match.score(latin.transliterate(it), w) >= 0.945 }) {
                replied.add(w)
                try { m.reply(this, prefs.busyText) } catch (e: Exception) { replied.remove(w) }
            }
            return
        }
        if (Commands.secret(text) || !prefs.read) return
        val am = getSystemService(AudioManager::class.java)
        if (am.mode != AudioManager.MODE_NORMAL || am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        Handler(Looper.getMainLooper()).post { AssistantService.me?.incoming(m) }
    }
}
