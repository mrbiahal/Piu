package com.mera.assistant

import java.time.LocalDateTime

/** "kal 5 baje dawai yaad dilana" -> kab aur kya */
object Remind {
    val ASK = Regex("yaad (?:dilana|dila dena|dila do|dilao)|remind me|याद (?:दिलाना|दिला देना|दिला दो|दिलाओ)")
    private val TIME = Regex("\\d{1,2}(?:[:. ]\\d{2})? ?(?:baje|बजे|am\\b|pm\\b)|\\d{1,2}[:.]\\d{2}")
    private val PART = Regex("(?:^| )(?:subah|savere|morning|shaam|sham|dopahar|evening|raat|night|सुबह|सवेरे|शाम|दोपहर|रात)(?= |$)|\\d ?[ap]m\\b")
    private val SPAN = Regex("\\d+ ?(?:sec\\S*|min\\S*|hour\\S*|ghant\\S*|सेकंड|सेकेंड|मिनट|घंट\\S*)(?: (?:baad|later|mein|me|बाद|में))?")
    private val WORDS = Regex("(?:^| )(?:kal|parso|aaj|tomorrow|today|subah|savere|morning|shaam|sham|dopahar|evening|raat|night|sadhe|saadhe|sava|sawa|paune|कल|परसों|आज|सुबह|सवेरे|शाम|दोपहर|रात|साढ़े|सवा|पौने)(?= |$)")
    private val EDGE = Regex("^(?:ko|mujhe|ki|ke liye|to|at|for|in|me|mein|ka|को|मुझे|की|कि|के लिए|का|में) |(?:^| )(?:ko|mujhe|ki|ke liye|at|for|in|ka|baad|को|मुझे|की|कि|के लिए|का|बाद)$")

    private fun has(t: String, vararg w: String) = w.any { " $t ".contains(" $it ") }

    /** first = null jab time na bataya ho */
    fun parse(raw: String, now: LocalDateTime): Pair<LocalDateTime?, String> {
        val t = Commands.clean(raw)
        val span = SPAN.find(t); val time = TIME.find(t)
        var what = t.replace(ASK, " ")
        if (time != null) what = what.replace(time.value, " ") else if (span != null) what = what.replace(span.value, " ")
        what = what.replace(WORDS, " ").replace(Regex("\\s+"), " ").trim()
        while (EDGE.containsMatchIn(what)) what = what.replace(EDGE, "").trim()
        if (time == null) {
            val s = span?.let { Commands.duration(it.value) } ?: return null to what
            return now.plusSeconds(s.toLong()) to what
        }
        val rest = t.removeRange(time.range).replace(Regex("\\d"), "")
        val (h, m) = (Commands.clock("$rest ${time.value}") ?: return null to what).split(":").map { it.toInt() }
        val days = if (has(t, "kal", "tomorrow", "कल")) 1L else if (has(t, "parso", "परसों")) 2L else 0L
        val vague = !PART.containsMatchIn(t) && h in 1..11
        var at = now.toLocalDate().plusDays(days).atTime(h, m)
        // Subah/shaam na bataya ho: aaj ke liye agla aane wala time, kal ke liye 1-6 ko shaam mano
        if (vague && (if (days == 0L) !at.isAfter(now) else h <= 6)) at = at.plusHours(12)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at to what
    }
}

/** "gaadi mode = google maps kholo, gaana chalao" (har line mein ek) */
object Routine {
    const val DEFAULT = "gaadi mode = message sunana chalu, gaana chalao, google maps kholo\nraat mode = message sunana band, gaana roko, torch band karo"
    fun all(s: String): Map<String, List<String>> = s.lines().mapNotNull { l ->
        val p = l.split("=", limit = 2)
        if (p.size < 2 || p[0].isBlank()) null
        else Commands.clean(p[0]) to p[1].split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }.toMap()
    private val ON = Regex(" (?:chalu|on|shuru|start)?(?: ?(?:karo|kar do|karao))?$")
    /** latin: Hindi lipi ko angrezi aksharon mein badalna */
    fun find(said: String, s: String, latin: (String) -> String): List<String>? {
        val q = latin(Commands.clean(said)).replace(ON, "").trim()
        return all(s).entries.firstOrNull { q.isNotEmpty() && Match.score(q, it.key) >= 0.9 && Match.key(q).size == Match.key(it.key).size }?.value
    }
}

/** Yaad rakhi baatein. Sirf phone mein dhoondhi jati hain, AI ko nahi jati. */
object Recall {
    private val Q = Regex("(?:^| )(?:kahan|kaha|kab|kya|kaun|kitna|kitne|kitni|where|when|what|who|कहां|कहाँ|कब|क्या|कौन|कितना|कितने|कितनी)(?= |$)")
    private val STOP = "hai hain tha thi the ka ki ke ko mein me par pe se mera meri mere is my the are rakha rakhi rakhe kahan kaha kab kya kaun kitna kitne kitni where when what who है हैं था थी थे का की के को में पर से मेरा मेरी मेरे रखा रखी रखे कहां कहाँ कब क्या कौन कितना कितने कितनी".split(" ").toSet()
    private fun words(s: String) = Commands.clean(s).split(" ").filter { it.isNotEmpty() && it !in STOP }
    fun find(question: String, notes: List<String>): String? {
        if (!Q.containsMatchIn(Commands.clean(question))) return null
        val q = words(question); if (q.isEmpty()) return null
        return notes.map { n -> n to words(n).let { w -> q.count { it in w }.toDouble() / q.size } }
            .filter { it.second >= 0.99 }.lastOrNull()?.first
    }
}

/** Aate hue jawab ko vaakyon mein todta hai, taaki pehla vaakya bante hi bola ja sake */
class Splitter {
    val all = StringBuilder(); private var done = 0
    /** null = abhi pata nahi, true = phone ka kaam (JSON), false = seedha jawab */
    val action: Boolean? get() = all.trimStart().firstOrNull()?.let { it == '{' || it == '`' }
    fun add(s: String): List<String> {
        all.append(s); val out = ArrayList<String>()
        for (m in END.findAll(all, done).toList()) {
            val end = m.range.last + 1; val t = all.substring(done, end).trim()
            if (t.length >= 8) { out.add(t); done = end }
        }
        // Pehla tukda comma par hi bol do, intezaar kam lage
        if (done == 0 && all.length > 45) { val c = all.indexOf(", ", 22); if (c in 22..90) { out.add(all.substring(0, c + 1).trim()); done = c + 1 } }
        return out
    }
    fun end(): List<String> { val t = all.substring(done).trim(); done = all.length; return if (t.isEmpty()) emptyList() else listOf(t) }
    private companion object { val END = Regex("।|[.!?](?=\\s)|\\n+") }
}
