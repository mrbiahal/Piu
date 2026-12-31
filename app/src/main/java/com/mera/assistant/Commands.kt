package com.mera.assistant

/** Ek kaam: naam + do values. AI bhi isi roop mein jawab deta hai. */
data class Act(val name: String, val a: String = "", val b: String = "", val say: String = "", val app: String = "")

/** Offline commands. Jo yahan match na ho wo AI ke paas jata hai. */
object Commands {
    private const val DO = "(?:karo|kar do|kardo|karna|kar|lagao|laga do|lagana|milao|mila do|करो|कर दो|करना|लगाओ|लगा दो|लगाना|मिलाओ)"
    private const val CALL = "(?:call|phone|फोन|फ़ोन|कॉल)"
    private val OFF = Regex("(^| )(off|ऑफ|ऑफ़|band|bujha\\w*|बंद|बन्द|बुझा\\S*)( |$)")

    private val APPS = setOf("youtube", "whatsapp", "camera", "chrome", "instagram", "facebook", "यूट्यूब", "व्हाट्सएप", "कैमरा", "क्रोम", "इंस्टाग्राम", "फेसबुक")
    private val KEYS = listOf(
        Regex("^(?:go )?home(?: (?:screen|jao|par jao|chalo))*$|^होम(?: (?:स्क्रीन|जाओ|पर जाओ))*$") to "home",
        Regex("^(?:go )?back(?: (?:jao|karo))?$|^(?:peeche|piche) jao$|^(?:बैक|पीछे)(?: (?:जाओ|करो))?$") to "back",
        Regex("^(?:recent apps?|recents)(?: (?:dikhao|kholo))?$") to "recents",
        Regex("^(?:show )?notifications?(?: (?:dikhao|kholo))?$|^नोटिफिकेशन (?:दिखाओ|खोलो)$") to "notifications",
        Regex("^(?:take (?:a )?)?screen ?shot(?: (?:lo|le lo|lelo|lena))?$|^स्क्रीन ?शॉट(?: (?:लो|ले लो))?$") to "screenshot",
        Regex("^(?:please )?lock(?: (?:the|my|mera))? (?:phone|screen|mobile)(?: (?:please|karo|kar do))?$|^(?:mera |my )?(?:(?:phone|screen|mobile) )?(?:ko )?lock (?:karo|kar do|kar de|kardo)$|^(?:phone|screen) lock$|^(?:मेरा )?(?:(?:फोन|फ़ोन|स्क्रीन|मोबाइल) )?(?:को )?लॉक (?:करो|कर दो|कर दे)$|^लॉक (?:माय|माई) (?:फोन|फ़ोन)$") to "lock")

    /** true = haan, false = nahi, null = kuch aur */
    fun yes(raw: String): Boolean? {
        val t = clean(raw)
        if (t.split(" ").size > 4) return null
        if (has(t, "nahi", "nahin", "nai", "no", "mat", "cancel", "नहीं", "नही", "ना", "मत", "रहने")) return false
        if (has(t, "haan", "han", "ha", "yes", "ok", "okay", "ji", "theek", "send", "bhejo", "bhej", "हां", "हाँ", "हा", "जी", "ओके", "ठीक", "भेजो", "भेज")) return true
        return null
    }

    /** OTP jaise message zor se nahi padhne */
    fun secret(s: String) = Regex("\\b(?:otp|password|passcode|pin|cvv|verification|code)\\b|ओटीपी|पासवर्ड", RegexOption.IGNORE_CASE).containsMatchIn(s)

    private fun has(t: String, vararg w: String) = w.any { (" $t ").contains(" $it ") }

    fun clean(s: String) = s.lowercase()
        .map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")
        .replace(Regex("(?<=[ap])\\.\\s?m\\.?"), "m")
        .replace(Regex("[,?!।\"]|\\.(?!\\d)"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private val POLITE = Regex("^(?:(?:please|plz|pls|kripya|zara|suno|achha|accha|ok|okay|hey|piu|diamond|प्लीज|प्लीज़|कृपया|जरा|ज़रा|सुनो|अच्छा|ओके|हे|पीयू|पिउ|पियू|डायमंड) )+")
    private val TAIL = Regex("(?: (?:please|plz|na|yaar|bhai|प्लीज|प्लीज़|ना|यार|भाई))+$")
    // Hindi mein sunte waqt phone English shabd bhi Devanagari mein likhta hai: "प्लीज कॉल राजू"
    private val ROMAN = ("कॉल=call काल=call फोन=phone फ़ोन=phone डायल=dial ओपन=open लॉन्च=launch प्ले=play टॉर्च=torch टार्च=torch फ्लैशलाइट=flashlight लाइट=light " +
        "ऑन=on ऑफ=off ऑफ़=off टर्न=turn स्विच=switch लॉक=lock अनलॉक=unlock माय=my माई=my मी=me द=the सेट=set अलार्म=alarm टाइमर=timer फॉर=for फ़ॉर=for टू=to " +
        "मैसेज=message मेसेज=message एसएमएस=sms व्हाट्सएप=whatsapp व्हाट्सप्प=whatsapp वॉट्सऐप=whatsapp व्हाट्सऐप=whatsapp यूट्यूब=youtube इंस्टाग्राम=instagram टेलीग्राम=telegram " +
        "फेसबुक=facebook कैमरा=camera क्रोम=chrome गूगल=google मैप्स=maps मैप=maps सेंड=send ए=a वॉल्यूम=volume अप=up डाउन=down म्यूट=mute नेक्स्ट=next प्रीवियस=previous पॉज=pause " +
        "सॉन्ग=song म्यूजिक=music गाना=gaana वीडियो=video स्क्रीनशॉट=screenshot टेक=take स्क्रीन=screen होम=home बैक=back गो=go स्टॉप=stop कैंसिल=cancel व्हाट=what इज=is इज़=is टाइम=time " +
        "डेट=date वेदर=weather रीड=read रिप्लाई=reply आंसर=answer रिजेक्ट=reject नेविगेट=navigate सर्च=search एएम=am पीएम=pm मिनट=minute मिनट्स=minutes मिनिट=minute सेकंड=second घंटे=ghante " +
        "रिमाइंड=remind स्क्रॉल=scroll टैप=tap को=ko पर=par पे=pe कि=ki की=ki करो=karo कर=kar करना=karna दो=do दे=de लगाओ=lagao लगा=laga भेजो=bhejo भेज=bhej खोलो=kholo खोल=khol " +
        "चलाओ=chalao चला=chala बजाओ=bajao बजा=baja जलाओ=jalao जला=jala बंद=band चालू=chalu और=aur का=ka बजे=baje सुबह=subah शाम=shaam रात=raat").split(" ").associate { it.substringBefore("=") to it.substringAfter("=") }
    private val SOFT = listOf("kijiye|kariye|kijiyega|karna hai|karna" to "karo", "कीजिए|कीजिये|करिए|करना है|करना" to "करो", "dijiye|dijiyega|dena" to "do", "दीजिए|दीजिये|देना" to "दो",
        "kholiye" to "kholo", "खोलिए|खोलिये" to "खोलो", "lagaiye" to "lagao", "लगाइए|लगाइये" to "लगाओ", "chalaiye" to "chalao", "चलाइए|चलाइये" to "चलाओ",
        "bajaiye" to "bajao", "बजाइए|बजाइये" to "बजाओ", "bhejiye" to "bhejo", "भेजिए|भेजिये" to "भेजो").map { Regex("(?<= )(?:${it.first})(?= |$)") to it.second }

    /** Teen koshish: jaisa bola; narm shabd hatakar; English shabdon ko angrezi lipi mein karke */
    fun parse(raw: String): Act? {
        val all = clean(raw); if (all.isEmpty()) return null
        val t = all.replace(POLITE, "").ifEmpty { all }
        one(t)?.let { return it }
        var s = t.replace(TAIL, ""); for ((a, b) in SOFT) s = s.replace(a, b)
        if (s != t) one(s)?.let { return it }
        val r = s.split(" ").joinToString(" ") { ROMAN[it] ?: it }
        return if (r != s) one(r) else null
    }

    private fun one(t: String): Act? {
        if (t in setOf("stop", "cancel", "chup", "ruko", "ruk jao", "bas", "rehne do", "बस", "चुप", "रुको", "रहने दो", "कैंसिल")) return Act("stop")

        if (Regex("^(?:(?:hey|he|hi|hello|helo|namaste|namaskar|हे|हाय|हेलो|हैलो|नमस्ते|नमस्कार|piu|diamond|पीयू|पिउ|पियू|डायमंड)(?: |$))+$").matches(t)) return Act("talk", "hello")
        if (Regex("^(?:(?:tum |aap |piu |तुम |आप )?(?:kaise|kaisi|kese|कैसे|कैसी) (?:ho|hai|hain|हो|है|हैं)|how are you|kya haal hai|क्या हाल है)$").matches(t)) return Act("talk", "how")
        if (Regex("^(?:(?:tum|aap|तुम|आप) (?:kaun|kon|कौन) (?:ho|hain|हो|हैं)|(?:tumhara|aapka|तुम्हारा|आपका) (?:naam|नाम) (?:kya|क्या) (?:hai|है)|who are you|what is your name)$").matches(t)) return Act("talk", "who")
        if (Regex("^(?:thank you|thanks|thank u|shukriya|dhanyavaad|dhanyawad|थैंक यू|थैंक्स|शुक्रिया|धन्यवाद)(?: .*)?$").matches(t)) return Act("talk", "thanks")

        if (Regex("^(?:(?:please |mujhe )?(?:madad|help) (?:karo|kijiye|me|chahiye)|help|bachao(?: mujhe)?|mujhe bachao|emergency|मदद करो|मुझे मदद चाहिए|बचाओ|मुझे बचाओ|इमरजेंसी)$").matches(t)) return Act("emergency")
        if (Regex("^(?:(?:tum |piu |diamond |phone |mera phone |तुम |फोन |मेरा फोन )?(?:kahan|kaha|कहां|कहाँ) (?:ho|hai|हो|है)(?: (?:tum|piu|diamond|तुम))?|where are you|find my phone)$").matches(t)) return Act("find_phone")
        if (Regex("^(?:good morning|गुड मॉर्निंग|suprabhat|सुप्रभात)(?: .*)?$").matches(t)) return Act("morning")
        if (Regex("^(?:aaj (?:ka |kaisa )?)?(?:mausam|weather|मौसम)(?: .*)?$|^आज (?:का |कैसा )?मौसम.*$|^(?:what is|what's|how is) the weather.*$").matches(t)) return Act("weather")
        if (Remind.ASK.containsMatchIn(t)) return Act("remind", t)
        if (Regex("^(?:(?:mere |saare |मेरे |सारे )?(?:reminders?|रिमाइंडर)) (?:batao|sunao|dikhao|बताओ|सुनाओ|दिखाओ)$").matches(t)) return Act("reminders")
        if (Regex("^(?:(?:mere |saare |sab |मेरे |सारे |सब )?(?:reminders?|रिमाइंडर)) (?:hatao|hata do|delete karo|cancel karo|हटाओ|हटा दो)$").matches(t)) return Act("clear_reminders")
        Regex("^(?:(?:ye|yeh|ये|यह) )?(?:yaad (?:rakhna|rakho|rakh lo)|remember|याद (?:रखना|रखो|रख लो)) (?:(?:ki|that|कि|की) )?(.+)$").find(t)?.let { return Act("remember", it.groupValues[1]) }
        if (Regex("^(?:(?:tumhe |tumhein |तुम्हें )?(?:kya kya|kya|क्या क्या|क्या) (?:yaad|याद) (?:hai|rakha hai|है|रखा है))$").matches(t)) return Act("notes")
        Regex("^(.+?) (?:bhool jao|bhul jao|भूल जाओ)$").find(t)?.let { return Act("forget", it.groupValues[1]) }
        if (Regex("^(?:main |mai |i am |i'm |मैं )?(?:busy|बिजी) (?:hoon|hun|hu|हूं|हूँ)$|^i(?: am|'m) busy$|^busy mode(?: on)?$").matches(t)) return Act("busy", "on")
        if (Regex("^(?:main |mai |मैं )?(?:ab |अब )?(?:free|फ्री) (?:hoon|hun|hu|हूं|हूँ)$|^i(?: am|'m) free$|^busy mode (?:off|band karo)$").matches(t)) return Act("busy", "off")
        if (Regex("^(?:message|मैसेज) (?:sunana|सुनाना) (?:chalu|on|चालू)(?: .*)?$").matches(t)) return Act("read_mode", "on")
        if (Regex("^(?:message|मैसेज) (?:sunana|सुनाना) (?:band|off|बंद)(?: .*)?$").matches(t)) return Act("read_mode", "off")
        if (Regex("^(?:thoda |थोड़ा )?(?:dheere|dhire|धीरे) (?:bolo|बोलो)$").matches(t)) return Act("speed", "down")
        if (Regex("^(?:thoda |थोड़ा )?(?:tez|jaldi|तेज|तेज़|जल्दी) (?:bolo|बोलो)$").matches(t)) return Act("speed", "up")
        if (Regex("^(?:screen|स्क्रीन) (?:padho|padh do|पढ़ो|पढ़ दो)$|^(?:screen|स्क्रीन) (?:par|pe|पर|पे) (?:kya|क्या) (?:likha |लिखा )?(?:hai|है)$|^read (?:the )?screen$").matches(t)) return Act("screen", "read")
        if (Regex("^(?:iske|is ke|इसके|इस के) (?:baare|bare|बारे) (?:mein|me|में) (?:batao|bata do|bataiye|samjhao|बताओ|बता दो|बताइए|समझाओ)$|^(?:ye|yeh|ये|यह) (?:kya|क्या) (?:hai|है)$|^what is this$|^tell me about this$").matches(t)) return Act("screen", "explain")
        if (Regex("^(?:(?:ye |is |ये |इस )?(?:screen|स्क्रीन)(?: par| पर)? (?:kya|क्या) (?:likha |लिखा )?(?:hai|है) (?:samjhao|समझाओ))$|^(?:(?:ye |is |ये |इस )?(?:screen|स्क्रीन)(?: ko| को)? (?:samjhao|samjha do|समझाओ|समझा दो))$|^explain (?:the |this )?screen$").matches(t)) return Act("screen", "explain")

        if (Regex("^(?:call|phone|कॉल|फोन|फ़ोन) (?:uthao|utha lo|receive karo|pick karo|उठाओ|उठा लो|रिसीव करो)$|^answer(?: the)? call$").matches(t)) return Act("answer_call")
        if (Regex("^(?:call|phone|कॉल|फोन|फ़ोन) (?:kaato|kato|kaat do|kat do|cut karo|cut kar do|reject karo|काटो|काट दो|कट करो|रिजेक्ट करो)$|^reject(?: the)? call$").matches(t)) return Act("reject_call")
        if (Regex("^(?:last |naya |aakhri |नया |आखिरी )?(?:message|msg|मैसेज) (?:padho|padh do|sunao|suna do|पढ़ो|पढ़ दो|सुनाओ|सुना दो)$|^read(?: my| the)?(?: last)? message$").matches(t)) return Act("read_message")
        Regex("^(?:reply|jawab|javab|रिप्लाई|जवाब) ?(?:karo|kar do|do|de do|bhejo|करो|कर दो|दो|दे दो|भेजो)? ?(?:(?:ki|that|कि|की) )?(.*)$").find(t)?.let { return Act("reply", it.groupValues[1]) }

        KEYS.firstOrNull { it.first.matches(t) }?.let { return Act("key", it.second) }
        if (Regex("^(?:scroll down|neeche(?: scroll)? (?:karo|jao)|(?:नीचे|स्क्रॉल)(?: स्क्रॉल)? (?:करो|जाओ))$").matches(t)) return Act("scroll", "down")
        if (Regex("^(?:scroll up|(?:upar|oopar)(?: scroll)? (?:karo|jao)|ऊपर(?: स्क्रॉल)? (?:करो|जाओ))$").matches(t)) return Act("scroll", "up")
        Regex("^(?:tap|click|press)(?: on)? (.+)$").find(t)?.let { return Act("tap", it.groupValues[1]) }
        Regex("^(.+?) (?:par|pe|ko|पर|पे|को) (?:tap|click|टैप|क्लिक)(?: (?:karo|kar do|करो|कर दो))?$|^(.+?) (?:dabao|daba do|दबाओ|दबा दो)$").find(t)?.let { return Act("tap", it.groupValues[1] + it.groupValues[2]) }
        Regex("^(?:type|likho|लिखो|टाइप)(?: (?:karo|करो))? (.+)$").find(t)?.let { return Act("type", it.groupValues[1]) }

        if (has(t, "torch", "flashlight", "flash light", "टॉर्च", "टार्च", "फ्लैशलाइट"))
            return Act("torch", if (OFF.containsMatchIn(t)) "off" else "on")

        if (has(t, "timer", "टाइमर")) duration(t)?.let { return Act("timer", it.toString()) }
        if (has(t, "alarm", "अलार्म", "jagana", "jaga dena", "जगाना", "जगा देना")) clock(t)?.let { return Act("alarm", it) }

        // "Instagram kholkar Rahul ko message karo ki hi"
        Regex("^((?:(?! ko | को ).)+?) (?:par|pe|पर|पे|khol ?kar|khol ?ke|kholo aur|open kar ?ke|open karo aur|खोलकर|खोल कर|खोलके|खोल के|खोलो और|ओपन करके|ओपन कर के) (.+?) (?:ko|को) (?:message|msg|मैसेज) ?(?:karo|kar do|bhejo|bhej do|करो|कर दो|भेजो|भेज दो)? ?(?:(?:ki|that|कि|की) )?(.*)$")
            .find(t)?.let {
                val (app, who, msg) = it.destructured
                return when (app) {
                    "whatsapp", "व्हाट्सएप", "व्हाट्सप्प", "वॉट्सऐप" -> Act("whatsapp", who, msg)
                    "sms", "messages", "message", "मैसेज" -> Act("sms", who, msg)
                    else -> Act("message_app", who, msg, app = app)
                }
            }

        Regex("^send (?:a )?(whatsapp|sms|message)(?: message)? to (.+?)(?: (?:saying|that|ki) (.+))?$").find(t)?.let {
            return Act(if (it.groupValues[1] == "whatsapp") "whatsapp" else "sms", it.groupValues[2], it.groupValues[3])
        }

        // Message, call se pehle: "Rahul ko message karo ki call kare"
        Regex("^(.+?) (?:ko|को) (?:(?:whatsapp|व्हाट्सएप|व्हाट्सप्प|वॉट्सऐप) ?(?:par|pe|पर|पे)? ?(?:message|msg|मैसेज)?) ?(?:karo|kar do|bhejo|bhej do|करो|कर दो|भेजो|भेज दो)? ?(?:(?:ki|that|कि|की) )?(.*)$")
            .find(t)?.let { return Act("whatsapp", it.groupValues[1], it.groupValues[2]) }
        Regex("^(.+?) (?:ko|को) (?:message|msg|sms|मैसेज|एसएमएस) ?(?:karo|kar do|bhejo|bhej do|करो|कर दो|भेजो|भेज दो)? ?(?:(?:ki|that|कि|की) )?(.*)$")
            .find(t)?.let { return Act("sms", it.groupValues[1], it.groupValues[2]) }

        Regex("^(.+?) (?:ko|को) $CALL(?: $DO)?$").find(t)?.let { return Act("call", it.groupValues[1]) }
        Regex("^(?:make a )?(?:call|dial|कॉल) (?:$DO )?(?:to )?(.+?)(?: (?:ko|को))?(?: $DO)?$").find(t)?.let { return Act("call", it.groupValues[1]) }
        Regex("^(?:phone|फोन|फ़ोन) (?:$DO )?(.+?) (?:ko|को)(?: $DO)?$").find(t)?.let { return Act("call", it.groupValues[1]) }
        Regex("^(\\S+(?: \\S+)?) $CALL(?: $DO)?$").find(t)?.let { return Act("call", it.groupValues[1]) }

        if (has(t, "battery", "बैटरी")) return Act("battery")
        if (has(t, "volume", "awaaz", "awaz", "वॉल्यूम", "आवाज", "आवाज़")) {
            if (has(t, "up", "badhao", "badha", "tez", "zyada", "बढ़ाओ", "बढ़ा", "तेज", "तेज़")) return Act("volume", "up")
            if (has(t, "down", "kam", "ghatao", "dheere", "कम", "घटाओ", "धीरे")) return Act("volume", "down")
            if (has(t, "mute") || OFF.containsMatchIn(t)) return Act("volume", "mute")
        }
        if (Regex("^(?:what(?: is|'s)? the time|what time is it|time kya hu?a.*|(?:abhi )?(?:kitne|kitna) (?:baje|baj|time).*|(?:अभी )?(?:कितने|कितना) (?:बजे|बज|टाइम).*|(?:टाइम|समय) क्या.*)$").matches(t)) return Act("time")
        if (Regex("^(?:aaj (?:kya |kaun si |konsi )?(?:date|tarikh).*|what(?: is|'s)? (?:the|today's) date.*|आज (?:क्या |कौन सी )?(?:तारीख|डेट).*)$").matches(t)) return Act("date")

        if (Regex("^(?:next|agla|अगला)(?: (?:song|gaana|gana|गाना|सॉन्ग))?.*").matches(t) && t.split(" ").size <= 4) return Act("media", "next")
        if (Regex("^(?:previous|pichla|पिछला)(?: (?:song|gaana|gana|गाना|सॉन्ग))?.*").matches(t) && t.split(" ").size <= 4) return Act("media", "previous")
        if (Regex("^(?:pause|(?:music|song|gaana|gana|गाना|म्यूजिक) (?:pause|roko|rok do|band karo|रोको|बंद करो))$").matches(t)) return Act("media", "pause")
        if (Regex("^(?:play|(?:music|gaana|gana|गाना|म्यूजिक) (?:play|chalao|bajao|चलाओ|बजाओ))$").matches(t)) return Act("media", "play")

        Regex("^((?:youtube|यूट्यूब) (?:par|pe|पर|पे|khol ?kar|khol ?ke|kholo aur|open kar ?ke|open karo aur|खोलकर|खोल कर|खोलके|खोल के|खोलो और|ओपन करके|ओपन कर के) )?(.+?)( (?:ka |wala |का |वाला )?(?:gaana|gana|song|video|गाना|सॉन्ग|वीडियो))? (?:(?:chalao|chala do|chala de|bajao|baja do|baja de|play karo|play kar do|play|चलाओ|चला दो|चला दे|बजाओ|बजा दो|बजा दे|प्ले करो|प्ले कर दो)|(lagao|laga do|laga de|dikhao|लगाओ|लगा दो|लगा दे|दिखाओ))$")
            .find(t)?.let {
                val (yt, q, song, weak) = it.destructured
                if (yt.isEmpty() && song.isEmpty() && q in APPS) return Act("open_app", q)
                if (weak.isEmpty() || yt.isNotEmpty() || song.isNotEmpty()) return Act("youtube", q)
            }
        Regex("^(?:gaana|gana|गाना) (?:chalao|bajao|play karo|चलाओ|बजाओ) (.+)$").find(t)?.let { return Act("youtube", it.groupValues[1]) }
        Regex("^play (.+?)(?: on youtube)?$").find(t)?.let { return Act("youtube", it.groupValues[1]) }
        Regex("^(.+?) (?:ka|का) (?:rasta|raasta|रास्ता)(?: .*)?$").find(t)?.let { return Act("navigate", it.groupValues[1]) }
        Regex("^navigate to (.+)$").find(t)?.let { return Act("navigate", it.groupValues[1]) }
        Regex("^(.+?) (?:search|google|सर्च|गूगल) (?:karo|kar do|करो|कर दो)$").find(t)?.let { return Act("search", it.groupValues[1]) }
        Regex("^(?:search|google) (?:for )?(?!.*(?:kholo|khol do|kholna|open karo|open kar do)$)(.+)$").find(t)?.let { return Act("search", it.groupValues[1]) }

        Regex("^(.+?) (?:kholo|khol do|kholna|open karo|open kar do|खोलो|खोल दो|ओपन करो)$").find(t)?.let { return Act("open_app", it.groupValues[1]) }
        Regex("^(?:open|launch) (.+)$").find(t)?.let { return Act("open_app", it.groupValues[1]) }
        return null
    }

    /** "HH:MM" 24 ghante mein, ya null */
    fun clock(t: String): String? {
        val m = Regex("(\\d{1,2})(?:[:.](\\d{2})| (\\d{2})(?= ?(?:am|pm|baje|बजे)))?").find(t) ?: return null
        var h = m.groupValues[1].toInt()
        var min = (m.groupValues[2] + m.groupValues[3]).ifEmpty { "0" }.toInt()
        if (h > 23 || min > 59) return null
        if (has(t, "sadhe", "saadhe", "साढ़े")) min = 30
        if (has(t, "sava", "sawa", "सवा")) min = 15
        if (has(t, "paune", "पौने")) { min = 45; h = (h + 23) % 24 }
        val am = Regex("(^| |\\d)am( |$)").containsMatchIn(t) || has(t, "subah", "savere", "morning", "सुबह", "सवेरे")
        val pm = Regex("(^| |\\d)pm( |$)").containsMatchIn(t) || has(t, "shaam", "sham", "dopahar", "evening", "शाम", "दोपहर")
        val night = has(t, "raat", "night", "रात")
        if (am && h == 12) h = 0
        else if (pm && h in 1..11) h += 12
        else if (night) { if (h == 12) h = 0 else if (h in 6..11) h += 12 }
        return "%02d:%02d".format(java.util.Locale.US, h, min)
    }

    /** Seconds, ya null */
    fun duration(t: String): Int? {
        var s = 0
        for (m in Regex("(\\d+) ?(\\S+)").findAll(t)) {
            val n = m.groupValues[1].toIntOrNull() ?: return null
            val u = m.groupValues[2]
            s += when {
                u.startsWith("sec") || u.startsWith("सेकंड") || u.startsWith("सेकेंड") -> n
                u.startsWith("min") || u.startsWith("मिनट") -> n * 60
                u.startsWith("hour") || u.startsWith("ghant") || u.startsWith("घंट") -> n * 3600
                else -> 0
            }
        }
        return if (s in 1..86400) s else null
    }
}

/** Naam milana: "Raahul" = "Rahul" */
object Match {
    fun key(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "").split(" ").filter { it.isNotEmpty() }.map { w ->
        w.replace("aa", "a").replace("ee", "i").replace("oo", "u").replace("ph", "f").replace("w", "v").replace("z", "j")
            .replace(Regex("(?<=[bcdgkpst])h"), "").replace(Regex("(.)\\1"), "$1")
            .let { if (it.length > 3) it.removeSuffix("a") else it }
    }

    private fun sim(a: String, b: String): Double {
        var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val c = IntArray(b.length + 1); c[0] = i
            for (j in 1..b.length) c[j] = minOf(c[j - 1] + 1, p[j] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            p = c
        }
        return 1.0 - p[b.length].toDouble() / maxOf(a.length, b.length, 1)
    }

    fun score(query: String, name: String): Double {
        val q = key(query); val n = key(name)
        if (q.isEmpty() || n.isEmpty()) return 0.0
        if (q == n || q.joinToString("") == n.joinToString("")) return 1.0
        return 0.95 * q.sumOf { x -> n.maxOf { sim(x, it) } } / q.size
    }

    /** Ek pakka match ho to ek, warna paas ke saare naam */
    fun best(query: String, names: Collection<String>): List<String> {
        val s = names.distinct().map { it to score(query, it) }.filter { it.second >= 0.72 }.sortedByDescending { it.second }
        val top = s.firstOrNull()?.second ?: return emptyList()
        return s.filter { it.second >= top - 0.03 }.map { it.first }
    }
}

/** Jagane wale shabd, comma se alag: "hello piu, hey diamond" */
object Wake {
    const val DEFAULT = "hello piu, hey piu, hi piu, hello diamond, hey diamond, hi diamond"
    // "piu" English model ke shabdkosh mein shayad na ho, isliye milti-julti awaazein bhi suni jati hain
    private val sounds = mapOf("piu" to listOf("piu", "piyu", "pew", "p u", "pee you", "few"))

    fun clean(s: String) = s.lowercase().split(",").map { it.replace(Regex("[^a-z ]"), "").replace(Regex(" +"), " ").trim() }
        .filter { it.isNotEmpty() }.distinct().joinToString(", ")

    fun expand(s: String): List<String> = clean(s).split(", ").filter { it.isNotEmpty() }.flatMap { p ->
        p.split(" ").fold(listOf("")) { acc, w -> acc.flatMap { a -> (sounds[w] ?: listOf(w)).map { "$a $it".trim() } } }
    }.distinct()

    val morning = listOf("good morning", "good morning diamond") + expand("good morning piu")
    fun hit(heard: String, phrases: List<String>) = phrases.any { " $heard ".contains(" $it ") }
}
