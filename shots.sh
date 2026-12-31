set -x
A=com.mera.assistant
adb install -r Piu-Full.apk
for p in RECORD_AUDIO READ_CONTACTS CALL_PHONE SEND_SMS ANSWER_PHONE_CALLS READ_CALENDAR ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $A android.permission.$p; done
adb shell appops set $A SYSTEM_ALERT_WINDOW allow
adb logcat -c
shot() { adb exec-out screencap -p > $1.png; python3 -c "from PIL import Image;i=Image.open('$1.png').convert('RGB');i.thumbnail((420,900));i.save('$1.jpg',quality=62)"; echo "IMG $1 $(base64 -w0 $1.jpg)" >> out.txt; }
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > u.xml; python3 - "$1" <<'P'
import re,sys,subprocess
s=open('u.xml').read()
for n in re.findall(r'<node [^>]*>',s):
    if 'text="%s'%sys.argv[1] in n or 'content-desc="%s'%sys.argv[1] in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()));subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)]);print('tapped',sys.argv[1]);break
else: print('NOT FOUND',sys.argv[1])
P
}
adb shell am start -W -n $A/.MainActivity; sleep 4; shot home
adb shell settings put global animator_duration_scale 0; tap "Good morning"; adb shell settings put global animator_duration_scale 1
for n in 1 2 3 4 5 6 7 8; do sleep 1; adb exec-out screencap -p > a$n.png; done
for n in 3 5 8; do cp a$n.png t.png; python3 -c "from PIL import Image;i=Image.open('t.png').convert('RGB');i.thumbnail((420,900));i.save('t.jpg',quality=62)"; echo "IMG answer$n $(base64 -w0 t.jpg)" >> out.txt; done
sleep 10; tap "Setting"; sleep 1; shot settings; adb shell input keyevent 3; sleep 2; adb shell input swipe 500 1800 500 500 300; sleep 3; shot drawer; adb shell am start -n $A/.Diamond; sleep 2; shot xlisten
adb logcat -d -v brief | grep -E "AndroidRuntime|FATAL|$A" | grep -vE "Finsky|PackageManager" | tail -60 | sed 's/^/LOG /' >> out.txt
true
