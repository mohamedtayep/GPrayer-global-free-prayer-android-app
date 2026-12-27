#!/usr/bin/env bash
# Walks the app on a real emulator and takes a numbered screenshot after every step.
# Nothing here talks to a store: it installs the debug APK, drives the UI with adb, and
# collects the shots and the full logcat for the report.
set -u
PKG=com.gprayer.app
OUT=ci-out
SHOTS=$OUT/shots
mkdir -p "$SHOTS"
: > "$OUT/logcat.txt"

adb wait-for-device
# wait for a booted system, not just a connected device
for i in $(seq 1 120); do
  booted=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$booted" = "1" ] && break
  sleep 2
done
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb logcat -c || true
adb logcat > "$OUT/logcat.txt" &
LOGPID=$!

n=0
shot() {
  n=$((n+1))
  local name
  name=$(printf "%02d-%s" "$n" "$1")
  sleep 1
  adb exec-out screencap -p > "$SHOTS/$name.png" 2>/dev/null || true
  echo "shot $name"
}

# tap the node whose text or content description contains the given string
tap_text() {
  local needle="$1"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  local coords
  coords=$(python3 - "$needle" <<'PY'
import re,sys
needle=sys.argv[1]
xml=open('/tmp/ui.xml',encoding='utf-8',errors='replace').read()
for m in re.finditer(r'<node[^>]*>',xml):
    tag=m.group(0)
    t=re.search(r'text="([^"]*)"',tag)
    d=re.search(r'content-desc="([^"]*)"',tag)
    val=((t.group(1) if t else '')+' '+(d.group(1) if d else ''))
    if needle in val:
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',tag)
        if b:
            x=(int(b.group(1))+int(b.group(3)))//2
            y=(int(b.group(2))+int(b.group(4)))//2
            print(x,y); break
PY
)
  [ -z "$coords" ] && return 1
  adb shell input tap $coords
  sleep 1
  return 0
}

tap_xy() { adb shell input tap "$1" "$2"; sleep 1; }

# ---- install and launch -------------------------------------------------------
adb install -r -g app/build/outputs/apk/debug/*.apk || adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm clear $PKG >/dev/null 2>&1 || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6
shot "welcome"

# ---- onboarding: advance with the tick at the foot of every step -----------------
for step in language place method adhan look; do
  tap_text "التالي" || tap_xy 540 2210
  shot "onboard-$step"
done
# the last step opens the app itself
sleep 4
shot "main"

# ---- the app's own screens -----------------------------------------------------
for pair in "quran:Mushaf" "settings:الإعدادات" "qibla:القبلة" "adhkar:الأذكار" "tasbih:التسبيح"; do
  name=${pair%%:*}; label=${pair#*:}
  tap_text "$label" && shot "open-$name"
done

# ---- text reader: drawer, reciter list, balloon, player -------------------------
tap_text "المصحف" && shot "reader-text"
tap_text "القارئ" && shot "reader-text-drawer"
tap_text "اختيار القارئ" && shot "reader-text-reciters"
adb shell input keyevent KEYCODE_BACK
tap_xy 540 1200 && shot "reader-text-balloon"
adb shell input keyevent KEYCODE_BACK

# ---- night mode round -----------------------------------------------------------
adb shell cmd uimode night yes
sleep 3
shot "night-main"
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 5
shot "night-reader"
adb shell cmd uimode night no
sleep 2

kill $LOGPID 2>/dev/null || true
echo "done: $n shots"
ls -l "$SHOTS" | tail -5

# ---- نسخ · سماع · علامة على إيميوليتر حقيقي -------------------------------------
ICON=$SHOTS/iconcheck.txt
: > "$ICON"
dump_ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
ui_texts() { grep -o 'text="[^"]*"' /tmp/ui.xml 2>/dev/null | sed 's/text="//;s/"$//' | grep -v '^$' | sort -u | tr '\n' '|'; }
marks() { adb shell run-as $PKG cat shared_prefs/mawaqiti_prefs.xml 2>/dev/null | tr -d '\r' | grep -o 'name="reading_marks"[^<]*' | head -c 400; }
bookmark() { adb shell run-as $PKG cat shared_prefs/mawaqiti_prefs.xml 2>/dev/null | tr -d '\r' | grep -oE 'name="(quran_bookmark_surah|quran_bookmark_ayah|continue_surah|continue_page)" value="[0-9]+"' | tr '\n' ' '; }

adb shell am force-stop $PKG
adb shell am start -n $PKG/.ui.QuranReaderActivity --ei surah 2 --ei ayah 255 >/dev/null 2>&1
sleep 6
shot "t255-open"
adb shell input tap 540 1000
sleep 3
shot "t255-balloon"
echo "== before ==" >> "$ICON"
echo "bookmark: $(bookmark)" >> "$ICON"
echo "marks: $(marks)" >> "$ICON"

echo "== copy ==" >> "$ICON"
if tap_text "نسخ"; then echo "tapped copy" >> "$ICON"; else echo "COPY ICON NOT FOUND" >> "$ICON"; fi
dump_ui
echo "ui-after-copy: $(ui_texts)" >> "$ICON"
adb shell dumpsys clipboard 2>/dev/null | tr -d '\r' | head -6 >> "$ICON"
shot "after-copy"

echo "== listen ==" >> "$ICON"
if tap_text "سماع"; then echo "tapped listen" >> "$ICON"; else echo "LISTEN ICON NOT FOUND" >> "$ICON"; fi
sleep 4
dump_ui
echo "ui-after-listen: $(ui_texts)" >> "$ICON"
shot "after-listen"

echo "== mark ==" >> "$ICON"
if tap_text "علامة"; then echo "tapped mark" >> "$ICON"; else echo "MARK ICON NOT FOUND" >> "$ICON"; fi
sleep 2
dump_ui
echo "ui-after-mark: $(ui_texts)" >> "$ICON"
echo "bookmark: $(bookmark)" >> "$ICON"
echo "marks: $(marks)" >> "$ICON"
shot "after-mark"
echo "== done ==" >> "$ICON"
