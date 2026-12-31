# Piu

Android 10+ ke liye Hindi/English voice assistant. "Hello / Hey / Hi" + "Piu" ya "Diamond" bolkar jagayein.

## APK
Har push par **Actions** tab mein do APK banti hain. Hari build kholein, neeche **Artifacts** se download karein, zip kholein, install karein. APK sirf isi repo se lein.
- **Piu-Lite:** phone par seedhe install hoti hai. Screen control, message padhna/jawab, caller ka naam, busy jawab aur phone lock isme nahi hain.
- **Piu-Full:** sab kuch. India mein Play Protect ise browser ya file manager se install nahi hone deta, kyunki isme Accessibility aur notification access hai. Computer se: `adb install -r Piu-Full.apk` (Lite ke upar hi lag jati hai).

Computer par build: `bash get-model.sh`, phir folder Android Studio mein kholein.

## Setup
App mein 1 se 6 tak ke button dabayein, AI key daalein, Save karein, "Piu hamesha sune" chalu karein.
- Button 2, 5 ya 6 grey ho: phone Settings > Apps > Piu AI > teen dot > Allow restricted settings.
- Xiaomi, Vivo, Oppo, Realme: App info mein Autostart aur "Display pop-up windows while running in background" chalu karein.
- Gemini key: aistudio.google.com. Claude key: platform.claude.com. Key sirf phone mein rehti hai, is repo mein kabhi na daalein.

## Mic hamesha on rakhe bina
"Piu hamesha sune" off rakhein. Phone mein doosra icon **Diamond** hai, jo khulte hi sunna shuru karta hai:
- "Hey Google, open Diamond" bolein, ya Diamond icon par tap karein. "Hey Google" ke liye default assistant Google hi rehne dein (button 3 na karein).
- Ya button 3 se Piu ko default assistant banayein, phir home/power button daba kar rakhein. Tab "Hey Google" kaam nahi karega.
Mic ka hara nishaan koi app chhupa nahi sakti; bina nishaan ke sunna sirf phone ke apne assistant ko milta hai.

## Commands
- Kesariya gaana chalao | gaana roko | agla gaana | volume badhao
- Rahul ko call karo | call uthao | call kaat do
- Rahul ko WhatsApp karo ki main late hu | Rahul ko message karo ki ... | message padho | reply karo ki ...
- Instagram kholkar Rahul ko message karo ki ... (Telegram, Messenger jaisi apps mein bhi)
- lock my phone
- Good morning Piu (time, mausam, aaj ke kaam, naye message) | aaj mausam kaisa hai
- yaad rakhna gaadi ki chaabi almari mein hai | gaadi ki chaabi kahan hai | kya yaad hai | (shabd) bhool jao
- kal 5 baje dawai yaad dilana | 10 minute baad ... yaad dilana | reminder batao | saare reminder hatao
- gaadi mode | raat mode (app mein apne mode likh sakte hain)
- main busy hoon | ab free hoon | message sunana band
- madad karo | Piu kahan ho | screen padho | screen samjhao | dheere bolo | tez bolo
- alarm, timer, torch, kisi bhi app ko kholo, rasta batao, screenshot lo, home jao, peeche jao, neeche scroll karo, phone lock karo
- (button ka naam) par click karo | type (text) | koi bhi sawaal

## Phone chalate hue baat
Baat karte waqt sirf chhota gola dikhta hai: kheench kar kahin bhi rakhein, chhune par poora panel, daba kar rakhne par baat band. Panel mein "⌄" se wapas gola. Setting mein badal sakte hain.
Gaana chalte waqt wake word ke liye phone ka echo-canceller lagta hai. Bahut tez speaker par phir bhi chook ho sakti hai; tab home button se bulayein, gaana khud dheema hoga.

## Suraksha
- Message bhejne se pehle Piu padhkar poochti hai; "haan" par hi bhejti hai.
- OTP jaise message zor se nahi padhe jate. Aaye hue message AI ko nahi bheje jate.
- Bank/UPI apps aur password mein tap ya type nahi hota. Kuch bank apps Accessibility chalu hone par khulne se mana kar sakti hain; tab button 5 band kar dein.

- **Emergency:** "madad karo" ke 12 second baad app mein likhe numbers ko location SMS jata hai aur pehle number par call lagti hai. Rokne ke liye "nahi" bolein ya panel par tap karein. Network, SMS balance aur location par nirbhar hai, isliye ise 112 ka badal na samjhein. Jinke number daalein unhe pehle bata dein aur ek baar test karein.
- Busy jawab sirf app mein likhe naamon ko, har busy mode mein ek hi baar jata hai.
- "Yaad rakhna" wali baatein phone mein rehti hain, AI ko nahi jati. Password phir bhi na rakhwayein.
- "Screen samjhao" ya "iske baare mein batao" bolne par us screen ki tasveer aur text AI (Gemini/Claude) ko jata hai. "Screen padho" mein nahi jata.
- Mausam ke liye lagbhag 10 km tak ki mota-moti location open-meteo.com ko jati hai.

## Seemayein
- Phone ka lock nahi khol sakti. Wi-Fi/Bluetooth ki setting khulti hai.
- Restart ke baad notification par ek tap zaroori hai.
- Kaat do sirf ghanti bajte waqt chalta hai; call ke beech mic call ke paas hota hai.
