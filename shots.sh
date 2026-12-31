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
adb shell input tap 160 $(( $(adb shell wm size | grep -oE '[0-9]+$') * 0 + 1 )) || true
adb shell settings put global window_animation_scale 1; adb shell settings put global animator_duration_scale 1
adb shell am start -n $A/.Diamond; sleep 1; shot listen1; sleep 1; shot listen2; sleep 5; shot listen3
adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity; sleep 3
adb shell settings put global animator_duration_scale 0; tap "Setting"; sleep 2; shot settings
adb shell input keyevent 4; sleep 1; tap "Good morning"; sleep 4; shot answer; sleep 2; adb shell settings put global animator_duration_scale 1
sleep 12; shot after
adb logcat -d -v brief | grep -E "AndroidRuntime|FATAL|$A" | grep -vE "Finsky|PackageManager" | tail -60 | sed 's/^/LOG /' >> out.txt
true
