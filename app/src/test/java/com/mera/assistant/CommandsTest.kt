package com.mera.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandsTest {
    private fun ok(s: String, name: String?, a: String = "", b: String = "") {
        val r = Commands.parse(s)
        assertEquals(s, name, r?.name)
        if (name != null) { assertEquals(s, a, r!!.a); assertEquals(s, b, r.b) }
    }

    @Test fun commands() {
        ok("Torch jalao", "torch", "on"); ok("टॉर्च बंद करो", "torch", "off"); ok("Turn off the flashlight", "torch", "off")
        ok("Rahul ko call karo", "call", "rahul"); ok("Call Mummy", "call", "mummy"); ok("मम्मी को फोन लगाओ", "call", "मम्मी")
        ok("Rahul ko message karo ki main late hu", "sms", "rahul", "main late hu")
        ok("Rahul ko WhatsApp karo ki mujhe call kare", "whatsapp", "rahul", "mujhe call kare")
        ok("Rahul ko WhatsApp par message bhejo", "whatsapp", "rahul")
        ok("राहुल को व्हाट्सएप पर मैसेज भेजो कि मैं आ रहा हूं", "whatsapp", "राहुल", "मैं आ रहा हूं")
        ok("Subah 6 baje ka alarm lagao", "alarm", "06:00"); ok("Set alarm for 7:30 p.m.", "alarm", "19:30")
        ok("सुबह ५:३० बजे का अलार्म लगाओ", "alarm", "05:30"); ok("raat 12 baje alarm", "alarm", "00:00")
        ok("shaam sadhe 5 baje ka alarm", "alarm", "17:30"); ok("subah paune 7 baje alarm", "alarm", "06:45")
        ok("6 30 baje subah alarm", "alarm", "06:30"); ok("Set alarm for 7pm", "alarm", "19:00")
        ok("10 minute ka timer lagao", "timer", "600"); ok("1 hour 5 minute timer", "timer", "3900")
        ok("YouTube kholo", "open_app", "youtube"); ok("Open Google Maps", "open_app", "google maps"); ok("कैमरा खोलो", "open_app", "कैमरा")
        ok("YouTube par Arijit Singh chalao", "youtube", "arijit singh"); ok("Volume badhao", "volume", "up"); ok("awaaz kam karo", "volume", "down")
        ok("Kitne baje hain?", "time"); ok("अभी कितने बजे हैं", "time"); ok("battery kitni hai", "battery")
        ok("Railway station ka rasta batao", "navigate", "railway station"); ok("gaana roko", "media", "pause"); ok("chup", "stop")
        ok("agla gaana", "media", "next")
        ok("Tum Hi Ho gaana chalao", "youtube", "tum hi ho"); ok("Kesariya chala de", "youtube", "kesariya"); ok("केसरिया गाना बजाओ", "youtube", "केसरिया")
        ok("YouTube open karke Kesariya gaana chalao", "youtube", "kesariya"); ok("Arijit Singh ka gaana lagao", "youtube", "arijit singh")
        ok("gaana chalao", "media", "play"); ok("youtube chalao", "open_app", "youtube"); ok("play Shape of You", "youtube", "shape of you")
        ok("Call uthao", "answer_call"); ok("कॉल काट दो", "reject_call"); ok("message padho", "read_message")
        ok("reply karo ki main aa raha hu", "reply", "main aa raha hu"); ok("reply karo", "reply"); ok("जवाब दो कि ठीक है", "reply", "ठीक है")
        ok("home jao", "key", "home"); ok("peeche jao", "key", "back"); ok("screenshot lo", "key", "screenshot"); ok("neeche jao", "scroll", "down")
        ok("Subscribe par click karo", "tap", "subscribe"); ok("send dabao", "tap", "send"); ok("type hello bhai", "type", "hello bhai")
        for (s in listOf("Lock my phone", "phone lock karo", "mera phone lock kar do", "फोन लॉक करो", "लॉक माय फोन")) ok(s, "key", "lock")
        ok("Instagram kholkar Rahul ko message karo ki hi bhai", "message_app", "rahul", "hi bhai")
        ok("Telegram par Priya ko message bhejo ki kal milte hain", "message_app", "priya", "kal milte hain")
        ok("WhatsApp kholo aur Rahul ko message karo ki main late hu", "whatsapp", "rahul", "main late hu")
        ok("इंस्टाग्राम पर राहुल को मैसेज करो कि हेलो", "message_app", "राहुल", "हेलो")
        assertEquals("instagram", Commands.parse("Instagram kholkar Rahul ko message karo ki hi")!!.app)
        // Ye AI ke paas jane chahiye
        ok("Bharat ki rajdhani kya hai", null); ok("train ka time kya hai", null); ok("alarm lagao", null); ok("kya haal hai", "talk", "how"); ok("हे हेलो", "talk", "hello"); ok("Hello Piu", "talk", "hello"); ok("thank you", "talk", "thanks"); ok("hello ka matlab kya hai", null)
    }

    @Test fun replies() {
        for (s in listOf("haan", "Haan bhej do", "हां", "yes")) assertEquals(s, true, Commands.yes(s))
        for (s in listOf("nahi", "mat bhejo", "नहीं", "no")) assertEquals(s, false, Commands.yes(s))
        for (s in listOf("main thodi der mein aa raha hu", "kal milte hai")) assertEquals(s, null, Commands.yes(s))
        assertEquals(true, Commands.secret("Your OTP is 123456")); assertEquals(false, Commands.secret("Kahan ho bhai"))
    }

    @Test fun wake() {
        val p = Wake.expand(Wake.DEFAULT)
        for (s in listOf("hello pew", "hey p u", "hi piu", "hello diamond", "[unk] hey diamond")) assertEquals(s, true, Wake.hit(s, p))
        for (s in listOf("hello", "diamond", "[unk]", "", "hey")) assertEquals(s, false, Wake.hit(s, p))
        assertEquals("hello piu, ok diamond", Wake.clean(" Hello  Piu!, OK Diamond,,"))
    }

    @Test fun extras() {
        ok("Madad karo", "emergency"); ok("बचाओ", "emergency"); ok("Piu kahan ho", "find_phone"); ok("तुम कहां हो", "find_phone")
        ok("Rahul ki madad karo", null); ok("gaadi ki chaabi kahan hai", null)
        ok("Good morning Piu", "morning"); ok("Aaj mausam kaisa hai", "weather"); ok("main busy hoon", "busy", "on"); ok("ab free hoon", "busy", "off")
        ok("Yaad rakhna gaadi ki chaabi almari mein hai", "remember", "gaadi ki chaabi almari mein hai"); ok("reminder batao", "reminders")
        ok("screen par kya likha hai", "screen", "read"); ok("screen samjhao", "screen", "explain"); ok("dheere bolo", "speed", "down")
        ok("message sunana band", "read_mode", "off"); ok("google maps kholo", "open_app", "google maps")
        val now = java.time.LocalDateTime.of(2026, 12, 31, 14, 0)
        fun r(s: String, d: Int, h: Int, m: Int, w: String) { assertEquals(s, "remind", Commands.parse(s)?.name)
            assertEquals(s, now.toLocalDate().plusDays(d.toLong()).atTime(h, m) to w, Remind.parse(s, now)) }
        r("Kal 5 baje dawai yaad dilana", 1, 17, 0, "dawai"); r("5 baje meeting yaad dilana", 0, 17, 0, "meeting")
        r("mujhe 10 minute baad paani peene ki yaad dilana", 0, 14, 10, "paani peene"); r("kal subah 6:30 baje walk yaad dila dena", 1, 6, 30, "walk")
        r("1 baje 2 goli yaad dilana", 1, 13, 0, "2 goli"); r("कल शाम 7 बजे दवाई याद दिलाना", 1, 19, 0, "दवाई"); r("aaj raat 9 baje doodh lana yaad dilana", 0, 21, 0, "doodh lana")
        assertEquals(null to "dawai", Remind.parse("dawai yaad dilana", now))
        val n = listOf("gaadi ki chaabi almari mein hai", "wifi ka naam sharma hai")
        assertEquals(n[0], Recall.find("gaadi ki chaabi kahan hai", n)); assertEquals(null, Recall.find("bharat ki rajdhani kya hai", n))
        val id = { s: String -> s }
        assertEquals(3, Routine.find("Gaadi mode chalu karo", Routine.DEFAULT, id)?.size); assertEquals(3, Routine.find("gadi mode", Routine.DEFAULT, id)?.size)
        assertEquals(null, Routine.find("mode", Routine.DEFAULT, id)); assertEquals(null, Routine.find("gaadi", Routine.DEFAULT, id))
        for (l in Routine.all(Routine.DEFAULT).values) for (s in l) assertEquals(s, true, Commands.parse(s) != null)
    }

    @Test fun streaming() {
        val s = Splitter(); assertEquals(null, s.action)
        assertEquals(emptyList<String>(), s.add("Bharat ki rajdhani")); assertEquals(false, s.action)
        assertEquals(listOf("Bharat ki rajdhani Nayi Dilli hai."), s.add(" Nayi Dilli hai. Yahan 3.")); assertEquals(emptyList<String>(), s.add("5 crore log"))
        assertEquals(listOf("Yahan 3.5 crore log hain"), s.add(" hain") + s.end()); assertEquals(emptyList<String>(), s.end())
        val h = Splitter(); assertEquals(listOf("पहला वाक्य यह है।", "दूसरा वाक्य यह है।"), h.add("पहला वाक्य यह है। दूसरा वाक्य यह है।"))
        val q = Splitter(); assertEquals(listOf("Arre waah, aaj to aap bade khush lag rahe ho,"), q.add("Arre waah, aaj to aap bade khush lag rahe ho, batao kya hua"))
        assertEquals(listOf("batao kya hua"), q.end())
        val j = Splitter(); j.add(" {\"action\""); assertEquals(true, j.action)
        ok("iske baare mein batao", "screen", "explain"); ok("screen par kya likha hai samjhao", "screen", "explain"); ok("ये क्या है", "screen", "explain")
    }

    @Test fun hindiScriptEnglish() {
        for (s in listOf("प्लीज कॉल राजू", "कॉल राजू", "राजू को कॉल", "राजू को कॉल लगाओ ना", "राजू को कॉल कीजिए", "राजू को फोन करना है", "राजू कॉल करो", "कॉल करो राजू को", "पीयू राजू को कॉल करो")) ok(s, "call", "राजू")
        ok("please call Raju", "call", "raju"); ok("please Raju ko call karo", "call", "raju"); ok("call Raju Bhaiya", "call", "raju bhaiya")
        ok("ओपन यूट्यूब", "open_app", "youtube"); ok("व्हाट्सएप खोलिए", "open_app", "व्हाट्सएप"); ok("प्ले केसरिया", "youtube", "केसरिया"); ok("गाना बजाओ केसरिया", "youtube", "केसरिया")
        ok("टर्न ऑन द टॉर्च", "torch", "on"); ok("टॉर्च ऑफ करो", "torch", "off"); ok("प्लीज लॉक माय फोन", "key", "lock"); ok("टेक ए स्क्रीनशॉट", "key", "screenshot")
        ok("सेट अलार्म फॉर 7 एएम", "alarm", "07:00"); ok("व्हाट इज द टाइम", "time"); ok("सेंड व्हाट्सएप मैसेज टू राजू", "whatsapp", "राजू"); ok("send message to Raju saying hello", "sms", "raju", "hello")
        ok("call uthao", "answer_call"); ok("कॉल कट करो", "reject_call"); ok("प्लीज", null); ok("phone kahan hai", "find_phone")
        ok("phone ki battery kitni hai", "battery"); ok("phone lock karo", "key", "lock"); ok("Hello Piu", "talk", "hello")
    }

    @Test fun names() {
        val n = listOf("Rahul Sharma", "Rahul Verma", "Mummy", "Papa", "Papa Office", "Priya", "Pooja")
        assertEquals(listOf("Rahul Sharma", "Rahul Verma"), Match.best("rahul", n))
        assertEquals(listOf("Rahul Verma"), Match.best("rahula verma", n))
        assertEquals(listOf("Papa"), Match.best("papa", n))
        assertEquals(listOf("Pooja"), Match.best("puja", n))
        assertEquals(emptyList<String>(), Match.best("suresh", n))
    }
}
