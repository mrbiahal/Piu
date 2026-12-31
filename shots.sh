set -x
A=com.mera.assistant
adb install -r Piu-Full.apk
for p in RECORD_AUDIO READ_CONTACTS CALL_PHONE SEND_SMS ANSWER_PHONE_CALLS READ_CALENDAR ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $A android.permission.$p; done
adb shell appops set $A SYSTEM_ALERT_WINDOW allow
adb shell settings put global hide_error_dialogs 1; adb logcat -c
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
adb shell settings put global animator_duration_scale 0; adb shell input keyevent 4; adb shell am start -W -n $A/.MainActivity; sleep 3
tap "प्लीज"; sleep 2; shot e1; sleep 10; shot e2; tap "YouTube"; sleep 2; shot e3; adb shell dumpsys activity activities | grep -E "topResumed" | head -1 | sed "s/^/LOG E TOP /" >> out.txt
adb logcat -d | grep -E "FATAL EXCEPTION|at com.mera|ActivityTaskManager: START.*youtube" | tail -12 | cut -c1-200 | sed "s/^/LOG E X /" >> out.txt; echo "LOG E PID $(adb shell pidof $A)" >> out.txt
adb logcat -d -v brief | grep -E "AndroidRuntime|FATAL|$A" | grep -vE "Finsky|PackageManager" | tail -60 | sed 's/^/LOG /' >> out.txt
true
